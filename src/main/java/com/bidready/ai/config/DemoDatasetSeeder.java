package com.bidready.ai.config;

import com.bidready.ai.ai.service.AiDocumentExtractorService;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.auth.security.DatabaseUserDetailsService;
import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.bidder.repository.BidderRepository;
import com.bidready.ai.bidder.service.BidderDigitalTwinService;
import com.bidready.ai.bidder.web.BidderDtos.AddFinancialYearRequest;
import com.bidready.ai.bidder.web.BidderDtos.AddRegistrationRequest;
import com.bidready.ai.bidder.web.BidderDtos.CreateBidderRequest;
import com.bidready.ai.bidder.web.BidderDtos.UpdateDigitalTwinRequest;
import com.bidready.ai.config.RichSpecimenPdfBuilder.PageSection;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.report.domain.ReportType;
import com.bidready.ai.report.service.ReportService;
import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.repository.TenderRepository;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.AddManualRequirementRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateTenderRequest;
import com.bidready.ai.verification.domain.CaseMode;
import com.bidready.ai.verification.service.VerificationCaseService;
import com.bidready.ai.verification.service.VerificationWorkspaceService;
import com.bidready.ai.verification.web.VerificationDtos.CreateCaseRequest;
import com.bidready.ai.verification.web.VerificationDtos.LinkDocumentRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.AddCommentRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Seeds a cohesive, realistic procurement portfolio (3 PSU tenders, bidder Digital Twin with valid
 * Mod-36 GSTIN 27AABCA4821M1ZN, styled multi-section OpenPDF compliance certificates, verification case,
 * officer review, and OpenPDF compliance report) when 'dev' or 'demo' profile is active.
 */
@Component
@Order(2)
@Profile({"dev", "demo"})
public class DemoDatasetSeeder implements ApplicationRunner {

    public static final String DEMO_TENDER_REF = "PSU-SMART-GRID-2026-01";
    private static final Logger log = LoggerFactory.getLogger(DemoDatasetSeeder.class);

    private final UserRepository userRepository;
    private final DatabaseUserDetailsService userDetailsService;
    private final TenderRepository tenderRepository;
    private final BidderRepository bidderRepository;
    private final TenderService tenderService;
    private final BidderDigitalTwinService bidderService;
    private final DocumentService documentService;
    private final DocumentProcessingService processingService;
    private final AiDocumentExtractorService aiExtractorService;
    private final VerificationCaseService caseService;
    private final VerificationWorkspaceService workspaceService;
    private final ReportService reportService;

    public DemoDatasetSeeder(
            UserRepository userRepository,
            DatabaseUserDetailsService userDetailsService,
            TenderRepository tenderRepository,
            BidderRepository bidderRepository,
            TenderService tenderService,
            BidderDigitalTwinService bidderService,
            DocumentService documentService,
            DocumentProcessingService processingService,
            AiDocumentExtractorService aiExtractorService,
            VerificationCaseService caseService,
            VerificationWorkspaceService workspaceService,
            ReportService reportService) {
        this.userRepository = userRepository;
        this.userDetailsService = userDetailsService;
        this.tenderRepository = tenderRepository;
        this.bidderRepository = bidderRepository;
        this.tenderService = tenderService;
        this.bidderService = bidderService;
        this.documentService = documentService;
        this.processingService = processingService;
        this.aiExtractorService = aiExtractorService;
        this.caseService = caseService;
        this.workspaceService = workspaceService;
        this.reportService = reportService;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (tenderRepository.existsByTenderReferenceNoIgnoreCase(DEMO_TENDER_REF)) {
            return;
        }
        User officer = userRepository.findByEmailIgnoreCase("officer@bidready.local").orElse(null);
        User bidderUser = userRepository.findByEmailIgnoreCase("bidder@bidready.local").orElse(null);
        if (officer == null || bidderUser == null) {
            return;
        }

        try {
            authenticate(officer);
            var tender = tenderService.createTender(new CreateTenderRequest(
                    DEMO_TENDER_REF,
                    "Supply & AMI Integration of 50,000 Three-Phase Smart Energy Meters",
                    "Procurement Directorate — National Smart Energy Grid Corporation",
                    ProcurementCategory.GOODS,
                    new BigDecimal("185000000.00"),
                    Instant.now().plus(30, ChronoUnit.DAYS),
                    true, true, true));
            UUID vId = tender.versions().getFirst().id();

            addReq(vId, "REQ-GST-01", "Active GST Registration", "RULE_STATUTORY_ID_FORMAT",
                    RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY, "GST_CERT", null, null,
                    "Bidder must possess an active GSTIN registered in India matching corporate PAN.");
            addReq(vId, "REQ-PAN-01", "Valid Corporate PAN", "RULE_STATUTORY_ID_FORMAT",
                    RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY, "PAN_CARD", null, null,
                    "Bidder must submit valid Income Tax Permanent Account Number (Company Category 'C').");
            addReq(vId, "REQ-UDY-01", "Udyam MSME Registration", "RULE_DOC_PRESENCE",
                    RequirementCategory.STATUTORY, RequirementCriticality.MANDATORY, "UDYAM_CERT", null, null,
                    "MSE bidders claiming EMD/prior-turnover relaxation under GFR 2017 Rules 170 & 173 must furnish Udyam certificate.");
            addReq(vId, "REQ-FIN-01", "Minimum Average Annual Turnover INR 2.50 Cr", "RULE_TURNOVER_THRESHOLD",
                    RequirementCategory.FINANCIAL, RequirementCriticality.CRITICAL_MANDATORY, "TURNOVER_CERT",
                    new BigDecimal("25000000.00"), "INR",
                    "CA-certified minimum average annual turnover of INR 2.50 Crore over FY 2023-24 and FY 2024-25.");
            addReq(vId, "REQ-EXP-01", "Minimum 3 Years Smart Metering Experience", "RULE_EXPERIENCE_WORK_ORDER",
                    RequirementCategory.EXPERIENCE, RequirementCriticality.MANDATORY, "WORK_ORDER",
                    new BigDecimal("3"), "YEARS",
                    "At least 3 years of prior experience executing AMI smart metering / SCADA distribution contracts.");
            addReq(vId, "REQ-OEM-01", "Tender-Specific OEM Authorization (MAF)", "RULE_OEM_AUTHORIZATION",
                    RequirementCategory.OEM_AUTHORIZATION, RequirementCriticality.CRITICAL_MANDATORY, "OEM_AUTH", null, null,
                    "Tender-specific Manufacturer Authorization Form (MAF) guaranteeing 5-year comprehensive warranty support.");
            addReq(vId, "REQ-ISO-01", "Valid ISO 9001:2015 Quality Certificate", "RULE_EXPIRY_FRESHNESS",
                    RequirementCategory.TECHNICAL, RequirementCriticality.MANDATORY, "ISO_CERT", null, null,
                    "Valid ISO 9001:2015 Quality Management System certification active as on bid submission deadline.");
            addReq(vId, "REQ-MII-01", "Make in India Class-I (>= 50% Local Content)", "RULE_MII_LOCAL_CONTENT",
                    RequirementCategory.LOCAL_CONTENT, RequirementCriticality.MANDATORY, "MII_DECLARATION",
                    new BigDecimal("50.00"), "PERCENT",
                    "Class-I Local Supplier declaration with >= 50% domestic value addition under DPIIT PPP-MII Order.");
            tenderService.publishTender(tender.id());

            // Additional realistic tenders for an authentic procurement portfolio
            seedSecondaryTenders();

            // Bidder Digital Twin & Styled Vault Uploads (with mathematically valid Mod-36 GSTIN)
            authenticate(bidderUser);
            UUID orgId = bidderUser.getOrganization().getId();
            UUID bidderId = bidderRepository.findByOrganizationId(orgId)
                    .map(b -> b.getId())
                    .orElseGet(() -> bidderService.createBidder(new CreateBidderRequest(
                            orgId, "Aarav GridTech Solutions Pvt. Ltd.", "Aarav GridTech", BidderType.MSE_SMALL))
                            .bidderId());

            String pan = "AABCA4821M";
            String gstin = "27AABCA4821M1ZN";
            bidderService.updateDigitalTwin(bidderId, new UpdateDigitalTwinRequest(
                    pan, gstin, "UDYAM-MH-01-0042891", "U31900MH2020PTC341209", null,
                    "Plot 18, MIDC Bhosari, Pune, Maharashtra 411026", "MH",
                    true, false, true, new BigDecimal("62.50"), 5, false));
            bidderService.addRegistration(bidderId, new AddRegistrationRequest(
                    "UDYAM", "UDYAM-MH-01-0042891", "Ministry of MSME", LocalDate.now().minusYears(2), null));
            bidderService.addFinancialYear(bidderId, new AddFinancialYearRequest(
                    "2024-2025", new BigDecimal("36500000.00"), new BigDecimal("14200000.00"), true, true));
            bidderService.addFinancialYear(bidderId, new AddFinancialYearRequest(
                    "2023-2024", new BigDecimal("31500000.00"), new BigDecimal("11800000.00"), true, true));

            UUID gstDoc = uploadStyledDoc("GST_CERT", "GST Registration Certificate — Form GST REG-06",
                    "gst_reg06_aarav.pdf", null, "2024-2025", buildGstSection(gstin, pan));
            UUID panDoc = uploadStyledDoc("PAN_CARD", "Corporate PAN Verification Record",
                    "pan_corporate_aarav.pdf", null, null, buildPanSection(pan));
            UUID udyamDoc = uploadStyledDoc("UDYAM_CERT", "Udyam MSME Registration Certificate",
                    "udyam_msme_aarav.pdf", null, null, buildUdyamSection(gstin, pan));
            UUID turnDoc = uploadStyledDoc("TURNOVER_CERT", "CA Audited Annual Turnover Certificate (FY23-25)",
                    "ca_turnover_fy24_25.pdf", null, "2024-2025", buildTurnoverSection(pan, gstin));
            LocalDate isoExpiry = LocalDate.now().minusDays(45);
            UUID isoExpiredDoc = uploadStyledDoc("ISO_CERT", "ISO 9001:2015 QMS Certificate (Renewal Due)",
                    "iso_9001_2015_aarav.pdf", isoExpiry, null, buildIsoSection(isoExpiry, pan, gstin));
            UUID miiDoc = uploadStyledDoc("MII_DECLARATION", "Make in India Class-I Local Content Self-Certification",
                    "mii_class1_declaration.pdf", null, null, buildMiiSection(pan, gstin));

            authenticate(officer);
            var createdCase = caseService.createCase(new CreateCaseRequest(tender.id(), bidderId, CaseMode.OFFICIAL));
            for (UUID d : List.of(gstDoc, panDoc, udyamDoc, turnDoc, isoExpiredDoc, miiDoc)) {
                caseService.linkDocument(createdCase.id(), new LinkDocumentRequest(d, null, false));
            }
            caseService.runComplianceEvaluation(createdCase.id());
            workspaceService.addComment(createdCase.id(), new AddCommentRequest(null,
                    "Initial technical scrutiny complete: GSTIN Mod-36 checksum, MSE turnover relaxation (GFR 173), and Class-I MII (62.5%) passed. Pending renewed ISO 9001 certificate and tender-specific OEM MAF."));
            reportService.generatePdfReport(createdCase.id(), ReportType.BIDDER_COMPLIANCE);

            log.info("Seeded realistic procurement portfolio {} and verification case {}", DEMO_TENDER_REF, createdCase.caseCode());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void seedSecondaryTenders() {
        var t2 = tenderService.createTender(new CreateTenderRequest(
                "NSEG-SUB-2026-04",
                "33/11kV GIS Substation Automation & SCADA Telemetry Upgrade",
                "Grid Automation Division — National Smart Energy Grid Corporation",
                ProcurementCategory.TURNKEY_IT,
                new BigDecimal("125000000.00"),
                Instant.now().plus(45, ChronoUnit.DAYS),
                true, true, true));
        UUID v2 = t2.versions().getFirst().id();
        addReq(v2, "REQ-GST-01", "Active GSTIN Registration", "RULE_STATUTORY_ID_FORMAT",
                RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY, "GST_CERT", null, null,
                "Valid 15-digit GSTIN registered in India.");
        addReq(v2, "REQ-FIN-01", "Minimum Average Turnover INR 3.00 Cr", "RULE_TURNOVER_THRESHOLD",
                RequirementCategory.FINANCIAL, RequirementCriticality.CRITICAL_MANDATORY, "TURNOVER_CERT",
                new BigDecimal("30000000.00"), "INR",
                "CA-certified turnover >= INR 3.00 Crore across last 3 financial years.");
        addReq(v2, "REQ-MII-01", "DPIIT Class-I Local Content (>= 50%)", "RULE_MII_LOCAL_CONTENT",
                RequirementCategory.LOCAL_CONTENT, RequirementCriticality.MANDATORY, "MII_DECLARATION",
                new BigDecimal("50.00"), "PERCENT",
                "Minimum 50% domestic local content per DPIIT PPP-MII Order.");
        tenderService.publishTender(t2.id());

        var t3 = tenderService.createTender(new CreateTenderRequest(
                "NSEG-CABLE-2026-07",
                "Annual Rate Contract for 11kV XLPE Armoured Underground Power Cables",
                "Distribution Materials Wing — National Smart Energy Grid Corporation",
                ProcurementCategory.GOODS,
                new BigDecimal("94000000.00"),
                Instant.now().plus(60, ChronoUnit.DAYS),
                true, false, true));
        UUID v3 = t3.versions().getFirst().id();
        addReq(v3, "REQ-BIS-01", "Valid BIS IS-7098 License", "RULE_EXPIRY_FRESHNESS",
                RequirementCategory.TECHNICAL, RequirementCriticality.CRITICAL_MANDATORY, "BIS_CERT", null, null,
                "Active Bureau of Indian Standards IS-7098 license valid on opening date.");
        addReq(v3, "REQ-DECL-01", "Non-Blacklisting Affidavit", "RULE_DOC_PRESENCE",
                RequirementCategory.DECLARATION, RequirementCriticality.CRITICAL_MANDATORY, "NON_BLACKLISTING_DECL", null, null,
                "Signed self-declaration confirming non-debarment across Central/State PSUs.");
    }

    private void addReq(UUID vId, String code, String title, String ruleCode,
                        RequirementCategory cat, RequirementCriticality crit, String docType,
                        BigDecimal threshold, String unit, String clauseText) {
        tenderService.addManualRequirement(vId, new AddManualRequirementRequest(
                code, title, clauseText, clauseText, "Clause-" + code, 1, cat, crit, ruleCode, threshold, unit, docType));
    }

    private UUID uploadStyledDoc(String docType, String title, String filename, LocalDate expiry, String fy,
                               List<PageSection> sections) {
        byte[] pdf = RichSpecimenPdfBuilder.buildPdf(sections);
        var uploaded = documentService.uploadNewDocument(docType, title, OwnerScope.BIDDER_VAULT,
                filename, pdf, LocalDate.now().minusMonths(6), expiry, fy);
        processingService.extractForDocument(uploaded.id(), 1);
        aiExtractorService.extractFields(uploaded.id(), 1);
        return uploaded.id();
    }

    private List<PageSection> buildGstSection(String gstin, String pan) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("GSTIN", gstin);
        meta.put("Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("Trade Name", "Aarav GridTech");
        meta.put("PAN", pan);
        meta.put("Constitution of Business", "Private Limited Company (CIN: U31900MH2020PTC341209)");
        meta.put("Registered Address", "Plot 18, MIDC Bhosari, Pune, Maharashtra 411026");
        meta.put("Registration Status", "Active Regular Taxpayer (State Code 27 - Maharashtra)");
        return List.of(new PageSection(
                "GOODS AND SERVICES TAX — REGISTRATION EXTRACT (FORM GST REG-06)",
                "Taxpayer Compliance Summary | Financial Year: 2024-2025",
                meta,
                "Principal Place of Business & HSN Classification",
                List.of("Registered for manufacture, supply, and commissioning of electronic smart energy meters and AMI communication gateways."),
                List.of("HSN / SAC", "Description of Goods / Services", "Jurisdiction"),
                List.of(
                        List.of("90283010", "Smart Electricity Supply Meters (Three-Phase AMI)", "Pune Commissionerate — Division IV"),
                        List.of("998719", "SCADA & Head-End System Integration Services", "State Tax Maharashtra (Zone 27)")
                ),
                "Authorized Digital Record — Extracted for BidReady AI Procurement Verification"
        ));
    }

    private List<PageSection> buildPanSection(String pan) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("Permanent Account Number (PAN)", pan);
        meta.put("Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("Assessee Category", "Company (4th Character 'C' Corporate Entity)");
        meta.put("Date of Incorporation", "2020-06-18");
        meta.put("Jurisdiction Ward", "Circle 1(1), Pune Income Tax Office");
        return List.of(new PageSection(
                "CORPORATE INCOME TAX PERMANENT ACCOUNT RECORD",
                "Statutory Taxpayer Identity Summary",
                meta,
                "Tax Compliance Declaration",
                List.of("Income Tax Department PAN: " + pan + " | Company Name: Aarav GridTech Solutions Pvt. Ltd."),
                List.of("Assessment Year", "ITR Form", "Filing Status"),
                List.of(
                        List.of("AY 2025-26", "ITR-6", "Filed within statutory due date"),
                        List.of("AY 2024-25", "ITR-6", "Filed & Verified")
                ),
                "Verified Corporate Tax Identity Record — Aarav GridTech Solutions Pvt. Ltd."
        ));
    }

    private List<PageSection> buildUdyamSection(String gstin, String pan) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("Udyam Registration Number", "UDYAM-MH-01-0042891");
        meta.put("Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("Enterprise Type", "Small Enterprise (Manufacturing & ICT Services)");
        meta.put("PAN / GSTIN", pan + " / " + gstin);
        meta.put("Registered Address", "Plot 18, MIDC Bhosari, Pune, Maharashtra 411026");
        return List.of(new PageSection(
                "MSME UDYAM REGISTRATION CERTIFICATE",
                "Micro, Small & Medium Enterprises Classification Profile",
                meta,
                "Major Activity & NIC Classification",
                List.of("Eligible for MSE bid security (EMD) waiver and prior-turnover relaxation under GFR 2017 Rules 170 & 173 where permitted by NIT."),
                List.of("NIC 5-Digit Code", "Activity Description", "Unit Location"),
                List.of(
                        List.of("26513", "Manufacture of electronic smart metering & telemetry assemblies", "Pune, Maharashtra (MH)"),
                        List.of("62020", "AMI software integration & utility field support", "Pune, Maharashtra (MH)")
                ),
                "Udyam Registration Reference: UDYAM-MH-01-0042891"
        ));
    }

    private List<PageSection> buildTurnoverSection(String pan, String gstin) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("UDIN Reference", "26109482ACCR884120");
        meta.put("Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("PAN / GSTIN", pan + " / " + gstin);
        meta.put("Financial Year", "2024-2025");
        meta.put("Average Annual Turnover", "INR 34000000 (INR 3.40 Crore)");
        return List.of(new PageSection(
                "CHARTERED ACCOUNTANT AUDITED ANNUAL TURNOVER CERTIFICATE",
                "Statutory Financial Standing Certificate | FY 2023-24 & FY 2024-25",
                meta,
                "Year-Wise Audited Revenue & Net Worth Statement",
                List.of("We certify that the following annual turnover and net worth figures are derived from audited financial statements of Aarav GridTech Solutions Pvt. Ltd."),
                List.of("Financial Year", "Audited Turnover (INR)", "Net Worth (INR)", "Audit Status"),
                List.of(
                        List.of("2024-2025", "INR 36,500,000.00", "INR 14,200,000.00", "Audited & CA Certified"),
                        List.of("2023-2024", "INR 31,500,000.00", "INR 11,800,000.00", "Audited & CA Certified"),
                        List.of("2-Year Average", "INR 34,000,000.00", "INR 13,000,000.00", "Verified")
                ),
                "For Kulkarni & Associates, Chartered Accountants | Membership No. 109482 | UDIN: 26109482ACCR884120"
        ));
    }

    private List<PageSection> buildIsoSection(LocalDate expiry, String pan, String gstin) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("Certificate Number", "ISO9001-IND-2023-44109");
        meta.put("Certified Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("PAN / GSTIN", pan + " / " + gstin);
        meta.put("Expiry Date", expiry.toString());
        meta.put("Standard", "ISO 9001:2015 Quality Management System");
        return List.of(new PageSection(
                "ISO 9001:2015 QUALITY MANAGEMENT SYSTEM CERTIFICATE",
                "Management System Accreditation Certificate",
                meta,
                "Certified Scope of Operations",
                List.of("Design, Manufacturing Integration, Calibration, and Field Deployment of Three-Phase Smart Energy Meters & AMI Gateways."),
                List.of("Audit Cycle", "Original Issue", "Validity End Date", "Status"),
                List.of(
                        List.of("3-Year Cycle", expiry.minusYears(3).toString(), expiry.toString(), "EXPIRED — Renewal Certificate Required")
                ),
                "Issued by Accredited Certification Body — Surveillance Audit Record"
        ));
    }

    private List<PageSection> buildMiiSection(String pan, String gstin) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("Legal Name", "Aarav GridTech Solutions Pvt. Ltd.");
        meta.put("PAN / GSTIN", pan + " / " + gstin);
        meta.put("Supplier Classification", "Class-I Local Supplier (DPIIT PPP-MII Order)");
        meta.put("Declared Local Content", "Local Content: 62.5%");
        meta.put("Manufacturing Location", "MIDC Bhosari Industrial Estate, Pune, Maharashtra");
        return List.of(new PageSection(
                "MAKE IN INDIA — CLASS-I LOCAL CONTENT SELF-CERTIFICATION",
                "In Compliance with DPIIT Order No. P-45021/2/2017-PP (BE-II)",
                meta,
                "Domestic Value Addition Breakdown",
                List.of("We declare that the quoted Three-Phase Smart Energy Meters incorporate 62.5% Indian local content, qualifying as Class-I Local Supplier (>= 50%)."),
                List.of("Cost Component", "Origin", "Share (%)"),
                List.of(
                        List.of("PCB Assembly, Polycarbonate Enclosure & CT/PT Coils", "India (Pune)", "38.5%"),
                        List.of("DLMS Firmware, Head-End Integration & Testing", "India (Pune)", "24.0%"),
                        List.of("Imported RF/Metering IC Chipsets", "Imported", "37.5%")
                ),
                "Signed by Managing Director — Aarav GridTech Solutions Pvt. Ltd."
        ));
    }

    private void authenticate(User user) {
        BidReadyUserPrincipal principal = (BidReadyUserPrincipal) userDetailsService.loadUserByUsername(user.getEmail());
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
