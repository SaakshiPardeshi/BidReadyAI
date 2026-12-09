package com.bidready.ai.evaluation;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.RoleRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.processing.PdfAndImageTextExtractor;
import com.bidready.ai.integration.adapters.SimulatedRegistryAdapter;
import com.bidready.ai.integration.domain.IntegrationConfig;
import com.bidready.ai.integration.domain.IntegrationMode;
import com.bidready.ai.integration.service.ResilientIntegrationExecutor;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationRequest;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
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

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Complete 20-Scenario End-to-End Verification & Evaluation Suite (Milestone 15)
 * verifying accuracy, OCR behavior, cross-document discrepancy detection,
 * resilience labels, RBAC isolation, and real MEASURED_ASSISTED ROI tracking.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TwentyScenarioBenchmarkTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PdfAndImageTextExtractor pdfExtractor;

    private record SetupContext(String officerToken, String bidderToken, String bidderId, String orgId) {}

    @Test
    void scenario01_correctDocuments() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, "45000000.00", "2024-2025", null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-DOC-01", "GST Cert", "RULE_DOC_PRESENCE", "STATUTORY", "CRITICAL_MANDATORY", "GST_CERT", null, null);
        String docId = uploadPdf(ctx.bidderToken(), "GST_CERT", "GST Valid", null, null, "GSTIN: 27AABCM1234D1Z5 Legal Name: Valid Corp");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), docId);
        assertEquals("VERIFIED_COMPLIANT", dash.path("results").get(0).path("status").asString());
        assertEquals("READY_FOR_DECISION", dash.path("caseSummary").path("status").asString());
    }

    @Test
    void scenario02_missingDocument() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-BIS-01", "BIS License", "RULE_DOC_PRESENCE", "TECHNICAL", "CRITICAL_MANDATORY", "BIS_CERT", null, null);
        JsonNode dash = evaluateCase(ctx, tender.tenderId());
        assertEquals("MISSING_EVIDENCE", dash.path("results").get(0).path("status").asString());
        assertTrue(dash.path("caseSummary").path("hasCriticalBlocker").asBoolean());
    }

    @Test
    void scenario03_expiredCertificate() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-ISO-01", "ISO Expiry", "RULE_EXPIRY_FRESHNESS", "TECHNICAL", "CRITICAL_MANDATORY", "ISO_CERT", null, null);
        String expiredDoc = uploadPdf(ctx.bidderToken(), "ISO_CERT", "Expired ISO", LocalDate.now().minusDays(30).toString(), null, "ISO 9001 expired");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), expiredDoc);
        assertEquals("VERIFIED_NON_COMPLIANT", dash.path("results").get(0).path("status").asString());
        assertEquals("EXPIRED", dash.path("linkedDocuments").get(0).path("reuseCheckStatus").asString());
    }

    @Test
    void scenario04_wrongPan() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-PAN-01", "PAN Card", "RULE_STATUTORY_ID_FORMAT", "STATUTORY", "CRITICAL_MANDATORY", "PAN_CARD", null, null);
        String panDoc = uploadPdf(ctx.bidderToken(), "PAN_CARD", "PAN Doc 1", null, null, "Permanent Account Number PAN: AABCA1234F");
        String gstDoc = uploadPdf(ctx.bidderToken(), "GST_CERT", "GST Diff PAN", null, null, "GSTIN: 27ZZZCZ9999K1Z5");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), panDoc, gstDoc);
        String caseId = dash.path("caseSummary").path("id").asString();
        MvcResult cross = mockMvc.perform(get("/api/compliance/" + caseId + "/cross-checks")
                        .header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk()).andReturn();
        String json = cross.getResponse().getContentAsString();
        assertTrue(json.contains("MATERIAL_INCONSISTENCY") && json.contains("PAN_VS_GSTIN"));
    }

    @Test
    void scenario05_wrongGstin() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-GST-01", "GST Check", "RULE_DOC_PRESENCE", "STATUTORY", "MANDATORY", "GST_CERT", null, null);
        String d1 = uploadPdf(ctx.bidderToken(), "GST_CERT", "GST 1", null, null, "GSTIN: 27AABCM1234D1Z5 Legal Name: Beta Solutions");
        String d2 = uploadPdf(ctx.bidderToken(), "TURNOVER_CERT", "CA Cert", null, null, "GSTIN: 29AABCM9999K1Z8 Legal Name: Beta Solutions Turnover: 3.0 Cr");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), d1, d2);
        String caseId = dash.path("caseSummary").path("id").asString();
        MvcResult cross = mockMvc.perform(get("/api/compliance/" + caseId + "/cross-checks")
                        .header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(cross.getResponse().getContentAsString().contains("MATERIAL_INCONSISTENCY"));
    }

    @Test
    void scenario06_nameMismatch() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-NM-01", "Identity Check", "RULE_DOC_PRESENCE", "STATUTORY", "MANDATORY", "GST_CERT", null, null);
        String d1 = uploadPdf(ctx.bidderToken(), "GST_CERT", "GST Name", null, null, "GSTIN: 27AABCM1234D1Z5 Legal Name: Precision Grid Pvt. Ltd.");
        String d2 = uploadPdf(ctx.bidderToken(), "UDYAM_CERT", "Udyam Name", null, null, "UDYAM-MH-01-0042891 Company Name: Unrelated Ocean Logistics Pvt. Ltd.");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), d1, d2);
        String caseId = dash.path("caseSummary").path("id").asString();
        MvcResult cross = mockMvc.perform(get("/api/compliance/" + caseId + "/cross-checks")
                        .header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk()).andReturn();
        String json = cross.getResponse().getContentAsString();
        assertTrue(json.contains("COMPANY_NAME") && json.contains("MATERIAL_INCONSISTENCY"));
    }

    @Test
    void scenario07_turnoverBelowThreshold() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, "12000000.00", "2024-2025", null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-FIN-01", "Min 2.5 Cr Turnover", "RULE_TURNOVER_THRESHOLD", "FINANCIAL", "CRITICAL_MANDATORY", "TURNOVER_CERT", "25000000.00", "INR");
        String doc = uploadPdf(ctx.bidderToken(), "TURNOVER_CERT", "Turnover Low", null, "2024-2025", "Annual Turnover: INR 12000000");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), doc);
        assertEquals("VERIFIED_NON_COMPLIANT", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario08_turnoverAboveThreshold() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, "45000000.00", "2024-2025", null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-FIN-02", "Min 2.5 Cr Turnover", "RULE_TURNOVER_THRESHOLD", "FINANCIAL", "CRITICAL_MANDATORY", "TURNOVER_CERT", "25000000.00", "INR");
        String doc = uploadPdf(ctx.bidderToken(), "TURNOVER_CERT", "Turnover High", null, "2024-2025", "Average Annual Turnover: INR 45000000");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), doc);
        assertEquals("VERIFIED_COMPLIANT", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario09_wrongFinancialYear() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        uploadPdf(ctx.bidderToken(), "TURNOVER_CERT", "Stale FY 2019", null, "2019-2020", "Turnover FY 2019-2020 INR 30000000");
        MvcResult freshRes = mockMvc.perform(get("/api/documents/freshness")
                        .param("referenceDate", "2026-11-27")
                        .header("Authorization", "Bearer " + ctx.bidderToken()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(freshRes.getResponse().getContentAsString().contains("OUTDATED_FY"));
    }

    @Test
    void scenario10_experienceDeficiency() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", 1, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-EXP-01", "3 Years Experience", "RULE_EXPERIENCE_WORK_ORDER", "EXPERIENCE", "MANDATORY", "WORK_ORDER", "3", "YEARS");
        String woDoc = uploadPdf(ctx.bidderToken(), "WORK_ORDER", "1 Year WO", null, null, "Completed smart meter installation project");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), woDoc);
        assertEquals("VERIFIED_NON_COMPLIANT", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario11_oemAuthorizationMissing() throws Exception {
        var ctx = setupBidder("AUTHORIZED_RESELLER", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-OEM-01", "OEM Auth Required", "RULE_OEM_AUTHORIZATION", "OEM_AUTHORIZATION", "CRITICAL_MANDATORY", "OEM_AUTH", null, null);
        JsonNode dash = evaluateCase(ctx, tender.tenderId());
        assertEquals("MISSING_EVIDENCE", dash.path("results").get(0).path("status").asString());
        assertTrue(dash.path("caseSummary").path("hasCriticalBlocker").asBoolean());
    }

    @Test
    void scenario12_localContentDeficiency() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, "30.00");
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-MII-01", "MII Class I 50%", "RULE_MII_LOCAL_CONTENT", "LOCAL_CONTENT", "MANDATORY", "MII_DECLARATION", "50", "PERCENT");
        String miiDoc = uploadPdf(ctx.bidderToken(), "MII_DECLARATION", "MII 30%", null, null, "Make in India declaration");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), miiDoc);
        assertEquals("VERIFIED_NON_COMPLIANT", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario13_poorOcr() throws Exception {
        BufferedImage blank = new BufferedImage(300, 120, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blank.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 300, 120);
        g.dispose();
        byte[] blankPdf = imageToPdf(blank);
        var extracted = pdfExtractor.extract(blankPdf, "application/pdf");
        assertTrue(extracted.averageConfidence() < 0.65, "Blank/poor OCR should reflect low confidence");
    }

    @Test
    void scenario14_scannedPdf() throws Exception {
        BufferedImage img = new BufferedImage(1100, 260, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1100, 260);
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 34));
        g.drawString("GSTIN 27AABCU9603R1ZM VERIFIED", 40, 130);
        g.dispose();

        var extracted = pdfExtractor.extract(imageToPdf(img), "application/pdf");
        assertEquals(ExtractionMethod.TESS4J_OCR, extracted.overallMethod());
        assertTrue(extracted.combinedFormattedText().toUpperCase().contains("GSTIN"));
    }

    @Test
    void scenario15_corruptedPdf() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-COR-01", "Corrupt Check", "RULE_DOC_PRESENCE", "STATUTORY", "MANDATORY", "GST_CERT", null, null);

        MockMultipartFile corrupt = new MockMultipartFile("file", "corrupt.pdf", "application/pdf", "%PDF-1.4\ncorrupt-payload".getBytes(StandardCharsets.UTF_8));
        MvcResult up = mockMvc.perform(multipart("/api/documents/upload")
                        .file(corrupt).param("documentType", "GST_CERT").param("title", "Corrupt PDF")
                        .header("Authorization", "Bearer " + ctx.bidderToken()))
                .andExpect(status().isCreated()).andReturn();
        String docId = objectMapper.readTree(up.getResponse().getContentAsString()).path("data").path("id").asString();

        mockMvc.perform(post("/api/documents/" + docId + "/extract")
                        .header("Authorization", "Bearer " + ctx.bidderToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.processingStatus").value("CORRUPTED_OR_UNREADABLE"));

        JsonNode dash = evaluateCase(ctx, tender.tenderId(), docId);
        assertEquals("UNVERIFIABLE", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario16_ambiguousDocument() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-AMB-01", "Unconfirmed Expiry", "RULE_EXPIRY_FRESHNESS", "TECHNICAL", "MANDATORY", "ISO_CERT", null, null);
        String ambigDoc = uploadPdf(ctx.bidderToken(), "ISO_CERT", "ISO No Date", null, null, "Certificate of registration without explicit expiry date");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), ambigDoc);
        assertEquals("NEEDS_MANUAL_REVIEW", dash.path("results").get(0).path("status").asString());
    }

    @Test
    void scenario17_conflictingDocuments() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-CNF-01", "Turnover Consistency", "RULE_DOC_PRESENCE", "FINANCIAL", "MANDATORY", "TURNOVER_CERT", null, null);
        String doc1 = uploadPdf(ctx.bidderToken(), "TURNOVER_CERT", "Turnover A", null, null, "Average Annual Turnover: INR 28000000");
        String doc2 = uploadPdf(ctx.bidderToken(), "FINANCIAL_STATEMENT", "Balance Sheet B", null, null, "Average Annual Turnover: INR 62000000");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), doc1, doc2);
        String caseId = dash.path("caseSummary").path("id").asString();
        assertEquals("REVIEW_REQUIRED", dash.path("caseSummary").path("status").asString());
        MvcResult cross = mockMvc.perform(get("/api/compliance/" + caseId + "/cross-checks")
                        .header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(cross.getResponse().getContentAsString().contains("INCONSISTENCY"));
    }

    @Test
    void scenario18_externalSourceUnavailable() {
        ResilientIntegrationExecutor executor = new ResilientIntegrationExecutor();
        var adapter = new SimulatedRegistryAdapter("MCA21", "MCA21 Registry", id -> !id.isBlank());
        IntegrationConfig liveWithoutUrl = new IntegrationConfig("MCA21", "MCA21", IntegrationMode.LIVE_CONFIGURED, 500, 1, 30);
        var outcome = executor.execute(adapter, liveWithoutUrl, new AdapterVerificationRequest(null, "U72900MH2020PTC", "Demo", Map.of()));
        assertFalse(outcome.verified());
        assertEquals(VerificationLabel.UNAVAILABLE, outcome.verificationLabel());
        assertEquals(503, outcome.httpStatus());
    }

    @Test
    void scenario19_integrationTimeout() {
        ResilientIntegrationExecutor executor = new ResilientIntegrationExecutor();
        var adapter = new SimulatedRegistryAdapter("GSTN", "GSTN Registry", id -> true);
        IntegrationConfig tightTimeout = new IntegrationConfig("GSTN", "GSTN", IntegrationMode.DEMO_SIMULATED, 30, 1, 30);
        var outcome = executor.execute(adapter, tightTimeout, new AdapterVerificationRequest(null, "SIM_TIMEOUT", "Demo", Map.of()));
        assertFalse(outcome.verified());
        assertEquals(VerificationLabel.UNAVAILABLE, outcome.verificationLabel());
        assertEquals(504, outcome.httpStatus());
        assertEquals(2, outcome.attemptsUsed());
    }

    @Test
    void scenario20_unauthorizedAccessAndRoiTracking() throws Exception {
        var ctx = setupBidder("LARGE_ENTERPRISE", null, null, null, null);
        var tender = createTenderWithReq(ctx.officerToken(), "REQ-SEC-01", "GST", "RULE_DOC_PRESENCE", "STATUTORY", "MANDATORY", "GST_CERT", null, null);
        String gstDoc = uploadPdf(ctx.bidderToken(), "GST_CERT", "GST", null, null, "GSTIN: 27AABCM1234D1Z5");
        JsonNode dash = evaluateCase(ctx, tender.tenderId(), gstDoc);
        String caseId = dash.path("caseSummary").path("id").asString();

        // Bidder unauthorized actions blocked with 403 Forbidden
        mockMvc.perform(get("/api/audit/verify-integrity").header("Authorization", "Bearer " + ctx.bidderToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/integrations/GEM").header("Authorization", "Bearer " + ctx.bidderToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/verification-cases/" + caseId + "/decision").header("Authorization", "Bearer " + ctx.bidderToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decisionStatus\":\"APPROVED_ELIGIBLE\",\"reason\":\"Self approve\"}"))
                .andExpect(status().isForbidden());

        // Real MEASURED_ASSISTED ROI endpoint returns recorded evaluation metrics
        mockMvc.perform(get("/api/dashboard/roi").header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalMeasuredRuns").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.totalRequirementsChecked").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    }

    private SetupContext setupBidder(String bidderType, Integer yearsInOp, String turnoverInr, String fy, String localContentPct) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String officerToken = login("officer@bidready.local", "Officer@12345");
        Organization org = organizationRepository.save(new Organization("S-" + suffix, OrganizationType.BIDDER_ORG, "S-" + suffix));
        String email = "s-" + suffix + "@test.local";
        userRepository.save(new User(org, email, "User " + suffix, passwordEncoder.encode("Pass@12345"),
                Set.of(roleRepository.findByName(RoleName.BIDDER).orElseThrow())));
        String bidderToken = login(email, "Pass@12345");

        MvcResult bRes = mockMvc.perform(post("/api/bidders")
                        .header("Authorization", "Bearer " + bidderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationId\":\"%s\",\"legalName\":\"Scenario Entity %s\",\"bidderType\":\"%s\"}".formatted(org.getId(), suffix, bidderType)))
                .andExpect(status().isCreated()).andReturn();
        String bidderId = objectMapper.readTree(bRes.getResponse().getContentAsString()).path("data").path("bidderId").asString();

        if (yearsInOp != null || localContentPct != null) {
            String pan = randomPan();
            StringBuilder body = new StringBuilder("{\"pan\":\"").append(pan).append("\"");
            if (yearsInOp != null) body.append(",\"yearsInOperation\":").append(yearsInOp);
            if (localContentPct != null) body.append(",\"isMiiLocalVendor\":true,\"localContentPct\":").append(localContentPct);
            body.append("}");
            mockMvc.perform(put("/api/bidders/" + bidderId)
                            .header("Authorization", "Bearer " + bidderToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                    .andExpect(status().isOk());
        }
        if (turnoverInr != null && fy != null) {
            mockMvc.perform(post("/api/bidders/" + bidderId + "/financials")
                            .header("Authorization", "Bearer " + bidderToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"financialYear\":\"%s\",\"annualTurnoverInr\":%s,\"audited\":true,\"caCertified\":true}".formatted(fy, turnoverInr)))
                    .andExpect(status().isCreated());
        }
        return new SetupContext(officerToken, bidderToken, bidderId, org.getId().toString());
    }

    private record TenderSetup(String tenderId, String versionId) {}

    private TenderSetup createTenderWithReq(String token, String code, String title, String rule, String cat,
                                            String crit, String docType, String threshold, String unit) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult tRes = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderReferenceNo\":\"TND-S-%s\",\"title\":\"Scenario %s\",\"procurementCategory\":\"GOODS\"}".formatted(suffix, code)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode tData = objectMapper.readTree(tRes.getResponse().getContentAsString()).path("data");
        String tenderId = tData.path("id").asString();
        String versionId = tData.path("versions").get(0).path("id").asString();
        String extra = threshold != null ? ",\"thresholdNumeric\":" + threshold + ",\"thresholdUnit\":\"" + unit + "\"" : "";
        mockMvc.perform(post("/api/tenders/versions/" + versionId + "/requirements")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requirementCode":"%s","title":"%s","description":"Scenario desc",
                                  "originalClause":"Clause for %s","category":"%s","criticality":"%s",
                                  "ruleCode":"%s","requiredDocType":"%s"%s
                                }
                                """.formatted(code, title, code, cat, crit, rule, docType, extra)))
                .andExpect(status().isCreated());
        return new TenderSetup(tenderId, versionId);
    }

    private JsonNode evaluateCase(SetupContext ctx, String tenderId, String... docIds) throws Exception {
        MvcResult cRes = mockMvc.perform(post("/api/verification-cases")
                        .header("Authorization", "Bearer " + ctx.officerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenderId\":\"%s\",\"bidderId\":\"%s\",\"caseMode\":\"OFFICIAL\"}".formatted(tenderId, ctx.bidderId())))
                .andExpect(status().isCreated()).andReturn();
        String caseId = objectMapper.readTree(cRes.getResponse().getContentAsString()).path("data").path("id").asString();
        if (docIds != null) {
            for (String d : docIds) {
                if (d != null) {
                    mockMvc.perform(post("/api/verification-cases/" + caseId + "/documents")
                                    .header("Authorization", "Bearer " + ctx.officerToken())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"documentId\":\"" + d + "\"}")).andExpect(status().isOk());
                }
            }
        }
        MvcResult runRes = mockMvc.perform(post("/api/verification-cases/" + caseId + "/run")
                        .header("Authorization", "Bearer " + ctx.officerToken()))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(runRes.getResponse().getContentAsString()).path("data");
    }

    private String uploadPdf(String token, String docType, String title, String expiryDate, String fy, String line) throws Exception {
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
        var req = multipart("/api/documents/upload").file(file)
                .param("documentType", docType).param("title", title)
                .header("Authorization", "Bearer " + token);
        if (expiryDate != null) req.param("expiryDate", expiryDate);
        if (fy != null) req.param("financialYear", fy);
        MvcResult res = mockMvc.perform(req).andExpect(status().isCreated()).andReturn();
        String docId = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asString();
        mockMvc.perform(post("/api/documents/" + docId + "/extract").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(post("/api/documents/" + docId + "/extract-fields").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        return docId;
    }

    private byte[] imageToPdf(BufferedImage img) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject pdImg = LosslessFactory.createFromImage(doc, img);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(pdImg, 20, 420, 520, 140);
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private String randomPan() {
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append((char) ('A' + r.nextInt(26)));
        for (int i = 0; i < 4; i++) sb.append(r.nextInt(10));
        sb.append((char) ('A' + r.nextInt(26)));
        return sb.toString();
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }
}
