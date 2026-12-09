package com.bidready.ai.report;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.report.domain.ReportType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 12 end-to-end integration test covering:
 * 1. 3-Pane Workspace snapshot endpoint + comments, clarifications & bidder response
 * 2. Human override & strict officer-only final decision RBAC guard
 * 3. Live PostgreSQL Dashboard analytics endpoint
 * 4. OpenPDF generation & PDFBox content verification for all 4 report types
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceDashboardReportIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void workspaceOverridesLiveDashboardAndFourOpenPdfReportsWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");

        Organization bidderOrg = organizationRepository.save(
                new Organization("M12 Bidder " + suffix, OrganizationType.BIDDER_ORG, "M12-" + suffix));
        String bidderEmail = "m12-" + suffix + "@test.local";
        userRepository.save(new User(bidderOrg, bidderEmail, "M12 Bidder User", passwordEncoder.encode("Pass@12345"),
                Set.of(roleRepository.findByName(RoleName.BIDDER).orElseThrow())));
        String bidderToken = login(bidderEmail, "Pass@12345");

        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationId\":\"%s\",\"legalName\":\"M12 Infra Solutions\",\"bidderType\":\"MSE_MICRO\"}".formatted(bidderOrg.getId())))
                .andExpect(status().isCreated()).andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderReferenceNo\":\"TND-M12-%s\",\"title\":\"M12 Workspace Tender\",\"procurementCategory\":\"SERVICES\"}".formatted(suffix)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode tData = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data");
        String tenderId = tData.path("id").asString();
        String versionId = tData.path("versions").get(0).path("id").asString();

        MvcResult r1 = mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"REQ-GST-01","title":"GST Certificate","description":"Valid GSTIN",
                                  "originalClause":"Clause 2.1 Valid GST registration required","category":"STATUTORY",
                                  "criticality":"CRITICAL_MANDATORY","ruleCode":"RULE_GST_REGISTRATION","requiredDocType":"GST_CERT"
                                }
                                """))
                .andExpect(status().isCreated()).andReturn();
        String reqGstId = objectMapper.readTree(r1.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"REQ-ISO-01","title":"ISO 9001","description":"Quality cert",
                                  "originalClause":"Clause 4.5 ISO 9001:2015 required","category":"TECHNICAL",
                                  "criticality":"MANDATORY","ruleCode":"RULE_DOCUMENT_PRESENCE","requiredDocType":"ISO_CERT"
                                }
                                """))
                .andExpect(status().isCreated());

        // Upload & extract GST PDF; omit ISO so Gap Closure + Overrides have real work
        String gstDocId = uploadPdf(bidderToken, "GST_CERT", "GST Cert",
                "GSTIN: 23AABCM1234D1Z5 Legal Name: M12 Infra Solutions");

        MvcResult cRes = mockMvc.perform(post("/api/verification-cases")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderId\":\"%s\",\"bidderId\":\"%s\",\"caseMode\":\"OFFICIAL\"}".formatted(tenderId, bidderId)))
                .andExpect(status().isCreated()).andReturn();
        String caseId = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("id").asString();
        String caseCode = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("caseCode").asString();

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + gstDocId + "\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/run")
                        .header("Authorization", "Bearer " + officerToken)).andExpect(status().isOk());

        // 1. Comment + Clarification + Bidder Response
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/comments")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requirementId\":\"" + reqGstId + "\",\"commentText\":\"GSTIN verified in PDF page 1.\"}"))
                .andExpect(status().isCreated());

        MvcResult clarRes = mockMvc.perform(post("/api/verification-cases/" + caseId + "/clarifications")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Missing ISO 9001\",\"message\":\"Please clarify ISO renewal date.\"}"))
                .andExpect(status().isCreated()).andReturn();
        String clarId = objectMapper.readTree(clarRes.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/clarifications/" + clarId + "/respond")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bidderResponse\":\"Renewal under process; provisional certificate attached shortly.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("BIDDER_RESPONDED"));

        // 2. Bidder cannot make final case decision (403 Forbidden), Officer can override & finalize
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/decision")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decisionStatus\":\"APPROVED_ELIGIBLE\",\"reason\":\"Self approval attempt\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/requirements/" + reqGstId + "/override")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newStatus\":\"VERIFIED_COMPLIANT\",\"reason\":\"GST certificate physically validated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newStatus").value("VERIFIED_COMPLIANT"));

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/decision")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decisionStatus\":\"CONDITIONALLY_ELIGIBLE\",\"reason\":\"Approved subject to ISO submission\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newStatus").value("CONDITIONALLY_ELIGIBLE"));

        // Verify full 3-pane workspace payload
        mockMvc.perform(get("/api/verification-cases/" + caseId + "/workspace")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requirements[0]").exists())
                .andExpect(jsonPath("$.data.comments[0]").exists())
                .andExpect(jsonPath("$.data.clarifications[0]").exists())
                .andExpect(jsonPath("$.data.humanDecisions[0]").exists());

        // 3. Live Dashboard Analytics check
        mockMvc.perform(get("/api/dashboard/analytics")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeCases").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.totalTenders").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // 4. Generate & download all 4 OpenPDF Reports and parse with PDFBox
        for (ReportType rt : new ReportType[]{
                ReportType.BIDDER_COMPLIANCE, ReportType.PROCUREMENT_OFFICER,
                ReportType.AUDIT_REPORT, ReportType.GAP_CLOSURE}) {
            MvcResult genRes = mockMvc.perform(post("/api/reports/" + caseId + "/generate")
                            .param("type", rt.name())
                            .header("Authorization", "Bearer " + officerToken))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.reportType").value(rt.name()))
                    .andReturn();
            String reportId = objectMapper.readTree(genRes.getResponse().getContentAsString()).path("data").path("id").asString();
            String sha = objectMapper.readTree(genRes.getResponse().getContentAsString()).path("data").path("sha256Hash").asString();
            assertEquals(64, sha.length());

            MvcResult dlRes = mockMvc.perform(get("/api/reports/" + reportId + "/download")
                            .header("Authorization", "Bearer " + officerToken))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Report-Sha256", sha))
                    .andReturn();
            byte[] pdfBytes = dlRes.getResponse().getContentAsByteArray();
            assertTrue(pdfBytes.length > 500, "Generated PDF should be non-empty for " + rt);

            try (PDDocument parsed = Loader.loadPDF(pdfBytes)) {
                String text = new PDFTextStripper().getText(parsed);
                assertTrue(text.contains("BidReady AI"), "Missing title banner for " + rt);
                assertTrue(text.contains(caseCode), "Missing case code in PDF for " + rt);
                assertFalse(text.isBlank());
            }
        }

        mockMvc.perform(get("/api/reports/" + caseId)
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4));
    }

    private String uploadPdf(String token, String docType, String title, String line) throws Exception {
        byte[] pdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(45, 720);
                cs.showText(line);
                cs.endText();
            }
            doc.save(baos);
            pdf = baos.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile("file", docType.toLowerCase() + ".pdf", "application/pdf", pdf);
        MvcResult res = mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .param("documentType", docType)
                        .param("title", title)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()).andReturn();
        String docId = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asString();
        mockMvc.perform(post("/api/documents/" + docId + "/extract")
                        .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(post("/api/documents/" + docId + "/extract-fields")
                        .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        return docId;
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }
}
