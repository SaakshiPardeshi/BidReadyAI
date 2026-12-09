package com.bidready.ai.compliance;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.compliance.rules.IndianStatutoryValidator;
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

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end Milestone 9 integration test:
 * Tender requirements + Bidder Digital Twin + Vault Docs (valid + expired + missing)
 * -> Reuse freshness check -> Deterministic Compliance Engine -> Weighted Score + Critical Blocker.
 */
@SpringBootTest
@AutoConfigureMockMvc
class VerificationCaseFlowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void runsDeterministicComplianceScoringDetectsExpiredAndMissingEvidenceAndEnforcesIsolation() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");
        String otherBidderToken = login("bidder@bidready.local", "Bidder@12345");

        // Create dedicated bidder org & user
        Organization bidderOrg = organizationRepository.save(
                new Organization("Comp Bidder " + suffix, OrganizationType.BIDDER_ORG, "CB-" + suffix));
        Role bidderRole = roleRepository.findByName(RoleName.BIDDER).orElseThrow();
        String bidderEmail = "comp-" + suffix + "@test.local";
        userRepository.save(new User(bidderOrg, bidderEmail, "Comp User", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));
        String bidderToken = login(bidderEmail, "Pass@12345");

        // Bidder initializes Digital Twin + PAN/GSTIN + FY Turnover 3 Cr
        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"organizationId":"%s","legalName":"Comp Tech Pvt Ltd","bidderType":"MSE_SMALL"}
                                """.formatted(bidderOrg.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        var rnd = java.util.concurrent.ThreadLocalRandom.current();
        StringBuilder panLetters = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            panLetters.append((char) ('A' + rnd.nextInt(26)));
        }
        panLetters.append('C');
        panLetters.append((char) ('A' + rnd.nextInt(26)));
        String pan = panLetters.toString() + String.format("%04d", rnd.nextInt(10000)) + (char) ('A' + rnd.nextInt(26));
        String gstBase = "27" + pan + "1Z";
        String gstin = gstBase + IndianStatutoryValidator.computeGstinMod36CheckDigit(gstBase);
        mockMvc.perform(put("/api/bidders/" + bidderId)
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pan":"%s","gstin":"%s","isMse":true,"localContentPct":60.00,"yearsInOperation":5}
                                """.formatted(pan, gstin)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/bidders/" + bidderId + "/financials")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"financialYear":"2024-2025","annualTurnoverInr":30000000.00,"audited":true,"caCertified":true}
                                """))
                .andExpect(status().isCreated());

        // Officer creates Published Tender with 3 requirements:
        // 1. Valid GSTIN (STATUTORY_ID_FORMAT -> PASS)
        // 2. Expired ISO Cert (EXPIRY_FRESHNESS -> FAIL + CRITICAL BLOCKER)
        // 3. Missing OEM Auth (OEM_AUTHORIZATION -> MISSING_EVIDENCE)
        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenderReferenceNo":"TND-COMP-%s","title":"Compliance Engine Test Tender","procurementCategory":"GOODS","submissionDeadline":"2026-12-31T00:00:00Z"}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode tData = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data");
        String tenderId = tData.path("id").asString();
        String v1Id = tData.path("versions").get(0).path("id").asString();

        addReq(officerToken, v1Id, "REQ-GST", "GST Format", "RULE_STATUTORY_ID_FORMAT", "STATUTORY", "MANDATORY", "GST_CERT");
        addReq(officerToken, v1Id, "REQ-ISO", "Valid ISO Cert", "RULE_EXPIRY_FRESHNESS", "TECHNICAL", "CRITICAL_MANDATORY", "ISO_CERT");
        addReq(officerToken, v1Id, "REQ-OEM", "OEM Authorization", "RULE_OEM_AUTHORIZATION", "OEM_AUTHORIZATION", "MANDATORY", "OEM_AUTH");

        mockMvc.perform(post("/api/tenders/" + tenderId + "/publish")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk());

        // Bidder uploads valid GST PDF and expired ISO PDF (expiryDate = 2025-01-01)
        String gstDocId = uploadDoc(bidderToken, "GST_CERT", "GST Cert", null);
        String expiredIsoDocId = uploadDoc(bidderToken, "ISO_CERT", "Expired ISO", "2025-01-01");

        // Officer creates VerificationCase & links both docs
        MvcResult cRes = mockMvc.perform(post("/api/verification-cases")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenderId":"%s","bidderId":"%s","caseMode":"OFFICIAL"}
                                """.formatted(tenderId, bidderId)))
                .andExpect(status().isCreated())
                .andReturn();
        String caseId = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + gstDocId + "\",\"reusedFromVault\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reuseCheckStatus").value("VALID_FOR_TENDER"));

        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + expiredIsoDocId + "\",\"reusedFromVault\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reuseCheckStatus").value("EXPIRED"));

        // Run compliance rules
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/run")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.caseSummary.hasCriticalBlocker").value(true))
                .andExpect(jsonPath("$.data.caseSummary.overallRiskLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.data.statusCounts.VERIFIED_COMPLIANT").value(1))
                .andExpect(jsonPath("$.data.statusCounts.VERIFIED_NON_COMPLIANT").value(1))
                .andExpect(jsonPath("$.data.statusCounts.MISSING_EVIDENCE").value(1));

        // Unrelated bidder gets 403 Forbidden
        mockMvc.perform(get("/api/compliance/" + caseId + "/dashboard")
                        .header("Authorization", "Bearer " + otherBidderToken))
                .andExpect(status().isForbidden());
    }

    private void addReq(String token, String versionId, String code, String title,
                        String ruleCode, String cat, String crit, String docType) throws Exception {
        mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"%s","title":"%s","description":"%s","originalClause":"Clause for %s",
                                  "category":"%s","criticality":"%s","ruleCode":"%s","requiredDocType":"%s"
                                }
                                """.formatted(code, title, title, title, cat, crit, ruleCode, docType)))
                .andExpect(status().isCreated());
    }

    private String uploadDoc(String token, String docType, String title, String expiryDate) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", docType.toLowerCase() + ".pdf", "application/pdf",
                "%PDF-1.7\nMock PDF content\n".getBytes(StandardCharsets.UTF_8));
        var req = multipart("/api/documents/upload")
                .file(file)
                .param("documentType", docType)
                .param("title", title)
                .header("Authorization", "Bearer " + token);
        if (expiryDate != null) {
            req.param("expiryDate", expiryDate);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asString();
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
