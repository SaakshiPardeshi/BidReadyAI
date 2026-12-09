package com.bidready.ai.risk;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.document.service.DocumentFreshnessService;
import com.bidready.ai.risk.domain.GapClosureStatus;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 11 integration tests covering:
 * 1. 10-category Risk Assessments, Recommendations & Gap Closure items + status updates
 * 2. Tender Change Impact Analyzer (v1 vs v2 corrigendum diff)
 * 3. Document Freshness Intelligence (EXPIRED, EXPIRING_SOON_30D, UNCONFIRMED_VALIDITY)
 * 4. Grounded RAG Officer Copilot (grounded citation answer vs INSUFFICIENT_EVIDENCE)
 */
@SpringBootTest
@AutoConfigureMockMvc
class RiskGapImpactCopilotTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void riskGapFreshnessTenderDiffAndGroundedCopilotWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");

        Organization bidderOrg = organizationRepository.save(
                new Organization("M11 Bidder " + suffix, OrganizationType.BIDDER_ORG, "M11-" + suffix));
        String bidderEmail = "m11-" + suffix + "@test.local";
        userRepository.save(new User(bidderOrg, bidderEmail, "M11 User", passwordEncoder.encode("Pass@12345"),
                Set.of(roleRepository.findByName(RoleName.BIDDER).orElseThrow())));
        String bidderToken = login(bidderEmail, "Pass@12345");

        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"organizationId":"%s","legalName":"M11 Systems Pvt Ltd","bidderType":"MSE_SMALL"}
                                """.formatted(bidderOrg.getId())))
                .andExpect(status().isCreated()).andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        // Create tender v1 + requirement REQ-FIN-01 (2.5 Cr)
        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenderReferenceNo":"TND-M11-%s","title":"M11 Change Impact Tender","procurementCategory":"GOODS","mseExemptionAllowed":true}
                                """.formatted(suffix)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode tData = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data");
        String tenderId = tData.path("id").asString();
        String v1Id = tData.path("versions").get(0).path("id").asString();

        addReq(officerToken, v1Id, "REQ-FIN-01", "Turnover", "RULE_TURNOVER_THRESHOLD", "FINANCIAL", "CRITICAL_MANDATORY", "TURNOVER_CERT", "25000000.00");
        addReq(officerToken, v1Id, "REQ-OEM-01", "OEM Auth", "RULE_OEM_AUTHORIZATION", "OEM_AUTHORIZATION", "MANDATORY", "OEM_AUTH", null);

        // Issue v2 corrigendum changing MSE exemption + raising turnover threshold to 3.2 Cr + adding BIS req
        MvcResult v2Res = mockMvc.perform(post("/api/tenders/" + tenderId + "/versions")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"mseExemptionAllowed":false,"changeSummary":"Corrigendum raising turnover to 3.2 Cr and requiring BIS cert"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        String v2Id = objectMapper.readTree(v2Res.getResponse().getContentAsString()).path("data").path("id").asString();
        addReq(officerToken, v2Id, "REQ-FIN-01", "Turnover", "RULE_TURNOVER_THRESHOLD", "FINANCIAL", "CRITICAL_MANDATORY", "TURNOVER_CERT", "32000000.00");
        addReq(officerToken, v2Id, "REQ-BIS-01", "BIS License", "RULE_EXPIRY_FRESHNESS", "TECHNICAL", "MANDATORY", "BIS_CERT", null);

        // 1. Verify Tender Change Impact Diff (v1 -> v2)
        mockMvc.perform(get("/api/tenders/" + tenderId + "/diff")
                        .param("fromVersion", "1")
                        .param("toVersion", "2")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reEvaluationRecommended").value(true))
                .andExpect(jsonPath("$.data.addedRequirements[0].requirementCode").value("REQ-BIS-01"))
                .andExpect(jsonPath("$.data.removedRequirements[0].requirementCode").value("REQ-OEM-01"))
                .andExpect(jsonPath("$.data.modifiedRequirements[0].requirementCode").value("REQ-FIN-01"));

        // 2. Bidder uploads expired cert + expiring-in-15-days cert + BIS without expiry -> Freshness alerts
        String expDate = LocalDate.now().minusDays(10).toString();
        String soonDate = LocalDate.now().plusDays(15).toString();
        String gstDocId = uploadPdf(bidderToken, "GST_CERT", "GST Cert", expDate, "GSTIN 27AABCU9603R1ZM M11 Systems Pvt Ltd");
        uploadPdf(bidderToken, "ISO_CERT", "ISO 9001", soonDate, "ISO 9001 Certificate valid");
        uploadPdf(bidderToken, "BIS_CERT", "BIS License", null, "BIS License No 12345");

        MvcResult freshRes = mockMvc.perform(get("/api/documents/freshness")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isOk()).andReturn();
        String freshJson = freshRes.getResponse().getContentAsString();
        assertTrue(freshJson.contains("EXPIRED"));
        assertTrue(freshJson.contains("EXPIRING_SOON_30D"));
        assertTrue(freshJson.contains("UNCONFIRMED_VALIDITY"));

        // 3. Create case on active v2, link GST doc, run compliance -> Risks & Gaps generated
        MvcResult cRes = mockMvc.perform(post("/api/verification-cases")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenderId":"%s","bidderId":"%s","caseMode":"OFFICIAL"}
                                """.formatted(tenderId, bidderId)))
                .andExpect(status().isCreated()).andReturn();
        String caseId = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + gstDocId + "\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/run")
                        .header("Authorization", "Bearer " + officerToken)).andExpect(status().isOk());

        MvcResult risksRes = mockMvc.perform(get("/api/compliance/" + caseId + "/risks")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode bundle = objectMapper.readTree(risksRes.getResponse().getContentAsString()).path("data");
        assertTrue(bundle.path("risks").size() >= 2, "Expected risks for missing Turnover and BIS");
        assertTrue(bundle.path("gapClosureItems").size() >= 2, "Expected gap closure items");
        String gapId = bundle.path("gapClosureItems").get(0).path("id").asString();

        mockMvc.perform(patch("/api/compliance/gaps/" + gapId + "/status")
                        .param("status", GapClosureStatus.IN_PROGRESS.name())
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.progressStatus").value("IN_PROGRESS"));

        // 4. Grounded Copilot: answers with citations for turnover/BIS, returns insufficientEvidence=true for unrelated query
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/copilot/ask")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the turnover requirement and GSTIN?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.data.citations[0]").exists());

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/copilot/ask")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the nuclear reactor cooling capacity?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.insufficientEvidence").value(true));
    }

    private void addReq(String token, String versionId, String code, String title,
                        String ruleCode, String cat, String crit, String docType, String threshold) throws Exception {
        String thresholdJson = threshold != null ? ",\"thresholdNumeric\":" + threshold + ",\"thresholdUnit\":\"INR\"" : "";
        mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"%s","title":"%s","description":"Desc %s","originalClause":"Clause %s",
                                  "category":"%s","criticality":"%s","ruleCode":"%s","requiredDocType":"%s"%s
                                }
                                """.formatted(code, title, title, title, cat, crit, ruleCode, docType, thresholdJson)))
                .andExpect(status().isCreated());
    }

    private String uploadPdf(String token, String docType, String title, String expiryDate, String line) throws Exception {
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
        var req = multipart("/api/documents/upload")
                .file(file)
                .param("documentType", docType)
                .param("title", title)
                .header("Authorization", "Bearer " + token);
        if (expiryDate != null) {
            req.param("expiryDate", expiryDate);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().isCreated()).andReturn();
        String docId = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asString();
        mockMvc.perform(post("/api/documents/" + docId + "/extract")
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
