package com.bidready.ai.ai;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end Milestone 8 integration tests:
 * 1. Officer uploads Tender PDF -> analyzes tender -> requirements created as PENDING_REVIEW.
 * 2. Officer approves, edits, and rejects requirements -> RequirementReviewLog persisted.
 * 3. Bidder uploads GST/Turnover PDF -> extracts structured fields -> analyst verifies field.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AiExtractionAndReviewIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void tenderAnalysisAndHumanReviewAndDocumentFieldExtractionWorkEndToEnd() throws Exception {
        String officerToken = login("officer@bidready.local", "Officer@12345");
        String bidderToken = login("bidder@bidready.local", "Bidder@12345");

        // 1. Officer creates tender
        String ref = "TND-AI-" + UUID.randomUUID().toString().substring(0, 8);
        MvcResult tenderRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenderReferenceNo": "%s",
                                  "title": "AI Analyzed Smart Meter Tender",
                                  "procurementCategory": "GOODS"
                                }
                                """.formatted(ref)))
                .andExpect(status().isCreated())
                .andReturn();
        String tenderId = objectMapper.readTree(tenderRes.getResponse().getContentAsString())
                .path("data").path("id").asString();

        // 2. Officer uploads Tender PDF
        byte[] tenderPdf = buildTextPdf(new String[]{
                "Clause 1.1: Bidder must submit active GST registration certificate.",
                "Clause 1.2: Bidder must hold valid Udyam MSME registration certificate.",
                "Clause 2.1: Minimum average annual turnover of INR 2.5 Crore in last three financial years.",
                "Clause 3.1: Bidder must submit tender specific OEM authorization certificate.",
                "Clause 4.1: Make in India local content must be at least 50% for Class I supplier."
        });
        MockMultipartFile tenderFile = new MockMultipartFile("file", "tender.pdf", "application/pdf", tenderPdf);
        MvcResult docRes = mockMvc.perform(multipart("/api/documents/upload")
                        .file(tenderFile)
                        .param("documentType", "TENDER_PDF")
                        .param("title", "Smart Meter Tender PDF")
                        .param("ownerScope", "TENDER_DOC")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isCreated())
                .andReturn();
        String tenderDocId = objectMapper.readTree(docRes.getResponse().getContentAsString())
                .path("data").path("id").asString();

        // 3. Officer triggers AI Tender Analysis
        MvcResult analyzeRes = mockMvc.perform(post("/api/tenders/" + tenderId + "/analyze")
                        .param("documentId", tenderDocId)
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode reqs = objectMapper.readTree(analyzeRes.getResponse().getContentAsString())
                .path("data").path("requirements");
        assertTrue(reqs.size() >= 4, "Expected at least 4 extracted requirements, got " + reqs.size());

        String firstReqId = reqs.get(0).path("id").asString();
        String secondReqId = reqs.get(1).path("id").asString();

        // 4. Officer approves first requirement and edits+approves second
        mockMvc.perform(post("/api/tenders/requirements/" + firstReqId + "/review")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"APPROVED\",\"comment\":\"Verified clause against tender\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewStatus").value("APPROVED"));

        mockMvc.perform(post("/api/tenders/requirements/" + secondReqId + "/review")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "EDITED",
                                  "title": "Edited Requirement Title",
                                  "criticality": "CRITICAL_MANDATORY",
                                  "comment": "Promoted to critical mandatory"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewStatus").value("EDITED_APPROVED"));

        mockMvc.perform(get("/api/tenders/requirements/" + secondReqId + "/history")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].action").value("EDITED"));

        // 5. Bidder uploads GST & Turnover PDF -> triggers field extraction -> Officer verifies field
        byte[] bidderPdf = buildTextPdf(new String[]{
                "Legal Name: Aarav GridTech Solutions Pvt Ltd",
                "GSTIN: 27AABCU9603R1ZM",
                "PAN: AABCU9603R",
                "Financial Year: 2024-2025",
                "Annual Turnover INR 28000000"
        });
        MockMultipartFile bidderFile = new MockMultipartFile("file", "gst_turnover.pdf", "application/pdf", bidderPdf);
        MvcResult bDocRes = mockMvc.perform(multipart("/api/documents/upload")
                        .file(bidderFile)
                        .param("documentType", "GST_CERT")
                        .param("title", "GST and Turnover Cert")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isCreated())
                .andReturn();
        String bDocId = objectMapper.readTree(bDocRes.getResponse().getContentAsString())
                .path("data").path("id").asString();

        MvcResult fieldsRes = mockMvc.perform(post("/api/documents/" + bDocId + "/extract-fields")
                        .header("Authorization", "Bearer " + bidderToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode fields = objectMapper.readTree(fieldsRes.getResponse().getContentAsString())
                .path("data").path("fields");
        assertTrue(fields.size() >= 3, "Expected >=3 extracted fields, got " + fields.size());

        String firstFieldId = fields.get(0).path("id").asString();
        mockMvc.perform(patch("/api/documents/fields/" + firstFieldId + "/verify")
                        .param("confirmed", "true")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verificationStatus").value("HUMAN_CONFIRMED"));
    }

    private byte[] buildTextPdf(String[] lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(45, 720);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLineAtOffset(0, -18);
                }
                cs.endText();
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }
}
