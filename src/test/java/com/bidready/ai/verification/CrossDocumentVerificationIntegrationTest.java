package com.bidready.ai.verification;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.Role;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end Milestone 10 integration test:
 * Conflicting PAN vs GSTIN, formatting-diff company name, and conflicting turnover across
 * two extracted PDF documents -> MATERIAL_INCONSISTENCY & FORMATTING_DIFFERENCE -> Officer resolves.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CrossDocumentVerificationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void detectsCrossDocumentDiscrepanciesAndSupportsAnalystResolution() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");

        Organization bidderOrg = organizationRepository.save(
                new Organization("XDoc Bidder " + suffix, OrganizationType.BIDDER_ORG, "XD-" + suffix));
        Role bidderRole = roleRepository.findByName(RoleName.BIDDER).orElseThrow();
        String bidderEmail = "xdoc-" + suffix + "@test.local";
        userRepository.save(new User(bidderOrg, bidderEmail, "XDoc User", passwordEncoder.encode("Pass@12345"), Set.of(bidderRole)));
        String bidderToken = login(bidderEmail, "Pass@12345");

        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"organizationId":"%s","legalName":"Vanguard Sensors Pvt. Ltd.","bidderType":"MSE_SMALL"}
                                """.formatted(bidderOrg.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        var rnd = java.util.concurrent.ThreadLocalRandom.current();
        StringBuilder panLetters = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            panLetters.append((char) ('A' + rnd.nextInt(26)));
        }
        String pan = panLetters.toString() + String.format("%04d", rnd.nextInt(10000)) + (char) ('A' + rnd.nextInt(26));
        mockMvc.perform(put("/api/bidders/" + bidderId)
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pan":"%s","gstin":"27%s1ZM"}
                                """.formatted(pan, pan)))
                .andExpect(status().isOk());

        // Tender
        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenderReferenceNo":"TND-XDOC-%s","title":"Cross-Doc Test Tender","procurementCategory":"GOODS"}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andReturn();
        String tenderId = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data").path("id").asString();

        // Doc 1: GST Cert with "Vanguard Sensors Private Limited", PAN matching Digital Twin, Turnover 3.0 Cr
        String doc1Id = uploadAndExtractFields(bidderToken, "GST_CERT", "GST Cert", new String[]{
                "Legal Name: Vanguard Sensors Private Limited",
                "GSTIN: 27" + pan + "1ZM",
                "PAN: " + pan,
                "Annual Turnover INR 30000000"
        });
        // Doc 2: Turnover Cert with DIFFERENT PAN embedded in GSTIN & conflicting Turnover 1.9 Cr
        String doc2Id = uploadAndExtractFields(bidderToken, "TURNOVER_CERT", "CA Turnover Cert", new String[]{
                "Company Name: Vanguard Sensors Pvt. Ltd.",
                "GSTIN: 29ZZZZZ9999Z1Z5",
                "Annual Turnover INR 19000000"
        });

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
                        .content("{\"documentId\":\"" + doc1Id + "\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"" + doc2Id + "\"}")).andExpect(status().isOk());

        MvcResult runRes = mockMvc.perform(post("/api/verification-cases/" + caseId + "/cross-checks/run")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode checks = objectMapper.readTree(runRes.getResponse().getContentAsString()).path("data");
        boolean sawMaterial = false;
        boolean sawFormatting = false;
        String materialCheckId = null;
        for (JsonNode c : checks) {
            String status = c.path("matchStatus").asString();
            if ("MATERIAL_INCONSISTENCY".equals(status)) {
                sawMaterial = true;
                materialCheckId = c.path("id").asString();
            }
            if ("FORMATTING_DIFFERENCE".equals(status)) {
                sawFormatting = true;
            }
        }
        assertTrue(sawMaterial, "Expected at least one MATERIAL_INCONSISTENCY (GSTIN/Turnover mismatch)");
        assertTrue(sawFormatting, "Expected FORMATTING_DIFFERENCE (Pvt. Ltd. vs Private Limited)");

        // Officer resolves the material check with explanation note
        mockMvc.perform(patch("/api/verification-cases/cross-checks/" + materialCheckId + "/resolve")
                        .param("resolved", "true")
                        .param("note", "Requested clarification from bidder")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resolvedByHuman").value(true));

        mockMvc.perform(get("/api/compliance/" + caseId + "/cross-checks")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk());
    }

    private String uploadAndExtractFields(String token, String docType, String title, String[] lines) throws Exception {
        byte[] pdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(45, 720);
                for (String l : lines) {
                    cs.showText(l);
                    cs.newLineAtOffset(0, -18);
                }
                cs.endText();
            }
            doc.save(baos);
            pdf = baos.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile("file", docType.toLowerCase() + ".pdf", "application/pdf", pdf);
        MvcResult upRes = mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .param("documentType", docType)
                        .param("title", title)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        String docId = objectMapper.readTree(upRes.getResponse().getContentAsString()).path("data").path("id").asString();
        mockMvc.perform(post("/api/documents/" + docId + "/extract-fields")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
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
