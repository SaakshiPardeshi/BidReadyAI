package com.bidready.ai.audit;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 13 integration tests:
 * 1. End-to-end Evidence Lineage traceability (clause -> rule -> document SHA-256 -> field -> label)
 * 2. Hash-chained Audit Trail persistence across login, tender, upload, case, compliance & override
 * 3. Cryptographic integrity verifier passing when untampered and detecting SQL payload tampering
 * 4. Strict RBAC on /api/audit/verify-integrity (403 for BIDDER, 200 for OFFICER/AUDITOR)
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditAndLineageIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void hashChainAuditTamperDetectionAndEvidenceLineageWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");

        Organization bidderOrg = organizationRepository.save(
                new Organization("M13 Bidder " + suffix, OrganizationType.BIDDER_ORG, "M13-" + suffix));
        String bidderEmail = "m13-" + suffix + "@test.local";
        userRepository.save(new User(bidderOrg, bidderEmail, "M13 Bidder", passwordEncoder.encode("Pass@12345"),
                Set.of(roleRepository.findByName(RoleName.BIDDER).orElseThrow())));
        String bidderToken = login(bidderEmail, "Pass@12345");

        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationId\":\"%s\",\"legalName\":\"M13 Precision Works\",\"bidderType\":\"MSE_MICRO\"}".formatted(bidderOrg.getId())))
                .andExpect(status().isCreated()).andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderReferenceNo\":\"TND-M13-%s\",\"title\":\"M13 Audit Tender\",\"procurementCategory\":\"GOODS\"}".formatted(suffix)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode tData = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data");
        String tenderId = tData.path("id").asString();
        String versionId = tData.path("versions").get(0).path("id").asString();

        MvcResult reqRes = mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"REQ-GST-01","title":"GST Certificate","description":"Valid GSTIN",
                                  "originalClause":"Clause 1.1 Mandatory GST certificate","clauseReference":"Cl. 1.1",
                                  "category":"STATUTORY","criticality":"CRITICAL_MANDATORY",
                                  "ruleCode":"RULE_GST_REGISTRATION","requiredDocType":"GST_CERT"
                                }
                                """))
                .andExpect(status().isCreated()).andReturn();
        String reqId = objectMapper.readTree(reqRes.getResponse().getContentAsString()).path("data").path("id").asString();

        String gstDocId = uploadPdf(bidderToken, "GST_CERT", "GST Cert M13",
                "GSTIN: 27AABCM9999K1Z1 Trade Name: M13 Precision Works");

        MvcResult cRes = mockMvc.perform(post("/api/verification-cases")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderId\":\"%s\",\"bidderId\":\"%s\",\"caseMode\":\"OFFICIAL\"}".formatted(tenderId, bidderId)))
                .andExpect(status().isCreated()).andReturn();
        String caseId = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + gstDocId + "\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/run")
                        .header("Authorization", "Bearer " + officerToken)).andExpect(status().isOk());

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/requirements/" + reqId + "/override")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newStatus\":\"VERIFIED_COMPLIANT\",\"reason\":\"GST verified for M13 audit test\"}"))
                .andExpect(status().isOk());

        // 1. Verify Evidence Lineage Explorer endpoint returns clause -> rule -> doc SHA-256 -> field -> label
        MvcResult linRes = mockMvc.perform(get("/api/audit/" + caseId + "/lineage")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].requirementCode").value("REQ-GST-01"))
                .andExpect(jsonPath("$.data[0].documentType").value("GST_CERT"))
                .andReturn();
        JsonNode linArr = objectMapper.readTree(linRes.getResponse().getContentAsString()).path("data");
        assertTrue(linArr.size() >= 1);
        assertEquals(64, linArr.get(0).path("documentSha256").asString().length());

        // 2. Verify Case Audit Trail contains chained lifecycle actions
        MvcResult caseAuditRes = mockMvc.perform(get("/api/audit/" + caseId)
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode auditEvents = objectMapper.readTree(caseAuditRes.getResponse().getContentAsString()).path("data");
        assertTrue(auditEvents.size() >= 4, "Expected CASE_CREATED, CASE_DOCUMENT_LINKED, COMPLIANCE_EVALUATION_RUN, REQUIREMENT_OVERRIDDEN");

        // 3. Bidder cannot access integrity verification endpoint; Officer succeeds and chain is intact
        mockMvc.perform(get("/api/audit/verify-integrity")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/audit/verify-integrity")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true));

        // 4. Tamper detection proof: modify latest audit event payload directly in SQL, verify failure, then restore
        UUID targetEventId = UUID.fromString(auditEvents.get(0).path("id").asString());
        String originalReason = jdbcTemplate.queryForObject(
                "SELECT reason FROM audit_events WHERE id = ?", String.class, targetEventId);
        try {
            jdbcTemplate.update("UPDATE audit_events SET reason = 'UNAUTHORIZED_TAMPERING' WHERE id = ?", targetEventId);

            MvcResult tamperedRes = mockMvc.perform(get("/api/audit/verify-integrity")
                            .header("Authorization", "Bearer " + officerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.valid").value(false))
                    .andReturn();
            String msg = objectMapper.readTree(tamperedRes.getResponse().getContentAsString())
                    .path("data").path("message").asString();
            assertTrue(msg.contains("Hash mismatch"), "Expected hash mismatch detection message, got: " + msg);
        } finally {
            jdbcTemplate.update("UPDATE audit_events SET reason = ? WHERE id = ?", originalReason, targetEventId);
        }

        // Confirm chain integrity returns valid=true again after restoring untouched payload
        mockMvc.perform(get("/api/audit/verify-integrity")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true));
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
