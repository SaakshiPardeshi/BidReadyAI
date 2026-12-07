package com.bidready.ai.verification.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.audit.service.EvidenceLineageService;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.bidder.domain.BidderProfile;
import com.bidready.ai.bidder.repository.BidderFinancialRepository;
import com.bidready.ai.bidder.repository.BidderProfileRepository;
import com.bidready.ai.bidder.repository.BidderRegistrationRepository;
import com.bidready.ai.bidder.repository.BidderRepository;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.compliance.engine.ConfidenceBreakdownCalculator;
import com.bidready.ai.compliance.engine.DeterministicComplianceEngine;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.repository.VerificationResultRepository;
import com.bidready.ai.compliance.scoring.WeightedComplianceScoringService;
import com.bidready.ai.dashboard.service.RoiMetricsService;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import com.bidready.ai.document.repository.ExtractedDocumentFieldRepository;
import com.bidready.ai.risk.domain.RiskLevel;
import com.bidready.ai.risk.service.RiskAndGapService;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderStatus;
import com.bidready.ai.tender.domain.TenderVersion;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.tender.repository.TenderVersionRepository;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.CaseMode;
import com.bidready.ai.verification.domain.CaseStatus;
import com.bidready.ai.verification.domain.ReuseCheckStatus;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CaseDocumentRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import com.bidready.ai.verification.web.VerificationDtos.CaseDocumentDto;
import com.bidready.ai.verification.web.VerificationDtos.CaseSummaryDto;
import com.bidready.ai.verification.web.VerificationDtos.ComplianceDashboardDto;
import com.bidready.ai.verification.web.VerificationDtos.CreateCaseRequest;
import com.bidready.ai.verification.web.VerificationDtos.LinkDocumentRequest;
import com.bidready.ai.verification.web.VerificationDtos.VerificationResultDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates verification case lifecycle, cross-tender vault document reuse freshness checks,
 * deterministic compliance rule execution, and weighted compliance scoring.
 */
@Service
public class VerificationCaseService {

    private final VerificationCaseRepository caseRepository;
    private final CaseDocumentRepository caseDocumentRepository;
    private final VerificationResultRepository resultRepository;
    private final TenderVersionRepository tenderVersionRepository;
    private final TenderRequirementRepository requirementRepository;
    private final BidderRepository bidderRepository;
    private final BidderProfileRepository profileRepository;
    private final BidderRegistrationRepository registrationRepository;
    private final BidderFinancialRepository financialRepository;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository documentVersionRepository;
    private final ExtractedDocumentFieldRepository fieldRepository;
    private final UserRepository userRepository;
    private final DeterministicComplianceEngine complianceEngine;
    private final ConfidenceBreakdownCalculator confidenceCalculator;
    private final WeightedComplianceScoringService scoringService;
    private final CrossDocumentCheckService crossDocService;
    private final RiskAndGapService riskAndGapService;
    private final EvidenceLineageService lineageService;
    private final AuditEventService auditEventService;
    private final RoiMetricsService roiMetricsService;
    private final AccessGuardService accessGuard;

    public VerificationCaseService(
            VerificationCaseRepository caseRepository,
            CaseDocumentRepository caseDocumentRepository,
            VerificationResultRepository resultRepository,
            TenderVersionRepository tenderVersionRepository,
            TenderRequirementRepository requirementRepository,
            BidderRepository bidderRepository,
            BidderProfileRepository profileRepository,
            BidderRegistrationRepository registrationRepository,
            BidderFinancialRepository financialRepository,
            DocumentRepository documentRepository,
            DocumentVersionRepository documentVersionRepository,
            ExtractedDocumentFieldRepository fieldRepository,
            UserRepository userRepository,
            DeterministicComplianceEngine complianceEngine,
            ConfidenceBreakdownCalculator confidenceCalculator,
            WeightedComplianceScoringService scoringService,
            CrossDocumentCheckService crossDocService,
            RiskAndGapService riskAndGapService,
            EvidenceLineageService lineageService,
            AuditEventService auditEventService,
            RoiMetricsService roiMetricsService,
            AccessGuardService accessGuard) {
        this.caseRepository = caseRepository;
        this.caseDocumentRepository = caseDocumentRepository;
        this.resultRepository = resultRepository;
        this.tenderVersionRepository = tenderVersionRepository;
        this.requirementRepository = requirementRepository;
        this.bidderRepository = bidderRepository;
        this.profileRepository = profileRepository;
        this.registrationRepository = registrationRepository;
        this.financialRepository = financialRepository;
        this.documentRepository = documentRepository;
        this.documentVersionRepository = documentVersionRepository;
        this.fieldRepository = fieldRepository;
        this.userRepository = userRepository;
        this.complianceEngine = complianceEngine;
        this.confidenceCalculator = confidenceCalculator;
        this.scoringService = scoringService;
        this.crossDocService = crossDocService;
        this.riskAndGapService = riskAndGapService;
        this.lineageService = lineageService;
        this.auditEventService = auditEventService;
        this.roiMetricsService = roiMetricsService;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public Page<CaseSummaryDto> listCases(Pageable pageable) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        UUID bidderOrgScope = accessGuard.isPrivilegedEvaluatorOrAdmin(principal)
                ? null
                : principal.getOrganizationId();
        return caseRepository.findVisibleCases(bidderOrgScope, pageable).map(this::toSummary);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public CaseSummaryDto createCase(CreateCaseRequest req) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        TenderVersion activeVersion = tenderVersionRepository.findByTenderIdAndActiveTrue(req.tenderId())
                .orElseThrow(() -> new ResourceNotFoundException("Active tender version not found for tender: " + req.tenderId()));

        CaseMode mode = req.caseMode();
        if (principal.hasRole(RoleName.BIDDER)) {
            mode = CaseMode.SIMULATION;
            if (activeVersion.getTender().getStatus() != TenderStatus.PUBLISHED
                    && activeVersion.getTender().getStatus() != TenderStatus.CLOSED) {
                throw new AccessDeniedException("Bidders can only simulate readiness on published tenders.");
            }
        }

        Bidder bidder;
        if (req.bidderId() != null) {
            bidder = bidderRepository.findWithOrgById(req.bidderId())
                    .orElseThrow(() -> new ResourceNotFoundException("Bidder not found: " + req.bidderId()));
            accessGuard.assertCanAccessOrganization(bidder.getOrganization().getId());
        } else {
            bidder = bidderRepository.findByOrganizationId(principal.getOrganizationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Specify bidderId or initialize your organization's Digital Twin first."));
        }

        User creator = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        String caseCode = (mode == CaseMode.SIMULATION ? "SIM-" : "CASE-")
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        VerificationCase saved = caseRepository.save(new VerificationCase(caseCode, activeVersion, bidder, mode, creator));
        auditEventService.record("CASE_CREATED", "VerificationCase", saved.getId(), saved.getId(),
                null, Map.of("caseCode", caseCode, "mode", mode.name()),
                "Created verification case for tender " + activeVersion.getTender().getTenderReferenceNo(),
                null, null);
        return toSummary(caseRepository.findWithGraphById(saved.getId()).orElseThrow());
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public CaseDocumentDto linkDocument(UUID caseId, LinkDocumentRequest req) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        Document doc = documentRepository.findWithOrgById(req.documentId())
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + req.documentId()));
        if (!doc.getOrganization().getId().equals(vCase.getBidder().getOrganization().getId())) {
            throw new BusinessConflictException("Document does not belong to the case's bidder organization.");
        }

        int verNum = req.versionNumber() != null ? req.versionNumber() : doc.getCurrentVersion();
        DocumentVersion dv = documentVersionRepository.findByDocumentIdAndVersionNumber(doc.getId(), verNum)
                .orElseThrow(() -> new ResourceNotFoundException("Document version v" + verNum + " not found."));

        ReuseCheckStatus reuseStatus = evaluateReuseFreshness(vCase.getTenderVersion(), doc, dv, req.reusedFromVault());
        CaseDocument linked = caseDocumentRepository.save(
                new CaseDocument(vCase, dv, req.reusedFromVault(), reuseStatus));

        if (vCase.getStatus() == CaseStatus.DRAFT) {
            vCase.setStatus(CaseStatus.DOCUMENTS_COLLECTED);
            caseRepository.save(vCase);
        }
        auditEventService.record("CASE_DOCUMENT_LINKED", "DocumentVersion", dv.getId(), caseId,
                null, Map.of("documentType", doc.getDocumentType(), "version", dv.getVersionNumber(), "reuseCheckStatus", reuseStatus.name()),
                "Linked vault document v" + dv.getVersionNumber() + " to case", null, doc.getId());
        return toCaseDocumentDto(linked);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public ComplianceDashboardDto runComplianceEvaluation(UUID caseId) {
        long startNs = System.nanoTime();
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        TenderVersion tv = vCase.getTenderVersion();
        List<TenderRequirement> allReqs = requirementRepository.findByTenderVersionIdOrderByRequirementCodeAsc(tv.getId());
        List<TenderRequirement> activeReqs = allReqs.stream()
                .filter(r -> r.getReviewStatus() != RequirementReviewStatus.REJECTED)
                .toList();
        if (activeReqs.isEmpty()) {
            throw new BusinessConflictException("Tender version has no active requirements to evaluate.");
        }

        Bidder bidder = vCase.getBidder();
        BidderProfile profile = profileRepository.findByBidderId(bidder.getId()).orElse(null);
        var registrations = profile != null
                ? registrationRepository.findByBidderProfileIdOrderByExpiryDateAsc(profile.getId())
                : List.<com.bidready.ai.bidder.domain.BidderRegistration>of();
        var financials = profile != null
                ? financialRepository.findByBidderProfileIdOrderByFinancialYearDesc(profile.getId())
                : List.<com.bidready.ai.bidder.domain.BidderFinancial>of();

        List<CaseDocument> linkedDocs = caseDocumentRepository.findByVerificationCaseId(caseId);
        Map<UUID, List<ExtractedDocumentField>> fieldsMap = new HashMap<>();
        for (CaseDocument cd : linkedDocs) {
            UUID dvId = cd.getDocumentVersion().getId();
            fieldsMap.put(dvId, fieldRepository.findByDocumentVersionIdOrderByFieldKeyAsc(dvId));
        }

        LocalDate evalDate = tv.getSubmissionDeadline() != null
                ? tv.getSubmissionDeadline().atZone(ZoneOffset.UTC).toLocalDate()
                : LocalDate.now();

        // Clear prior un-overridden automated evaluation snapshot cleanly
        lineageService.resetCaseLineage(caseId);
        resultRepository.deleteByVerificationCaseId(caseId);
        resultRepository.flush();

        List<VerificationResult> persistedResults = new ArrayList<>();
        boolean anyNeedsReview = false;
        for (TenderRequirement req : activeReqs) {
            RuleEvaluationContext ctx = new RuleEvaluationContext(
                    tv, req, bidder, profile, registrations, financials, linkedDocs, fieldsMap, evalDate);
            var outcome = complianceEngine.evaluateRequirement(ctx);
            List<CaseDocument> matchedDocs = ctx.matchingDocuments(req.getRequiredDocType());
            Map<String, Object> confidence = confidenceCalculator.calculate(req, matchedDocs, outcome);
            boolean requiresReview = outcome.requiresHumanReview()
                    || Boolean.TRUE.equals(confidence.get("reviewRecommended"));
            if (requiresReview) {
                anyNeedsReview = true;
            }
            int priority = computePriorityScore(req, outcome.status());

            VerificationResult saved = resultRepository.save(new VerificationResult(
                    vCase,
                    req,
                    outcome.ruleCode(),
                    outcome.ruleVersion(),
                    outcome.status(),
                    outcome.verificationLabel(),
                    outcome.explanation(),
                    outcome.calculationDetails(),
                    outcome.evidenceRefs(),
                    confidence,
                    requiresReview,
                    priority
            ));
            persistedResults.add(saved);
            lineageService.recordForResult(vCase, saved, matchedDocs, fieldsMap);
        }

        var crossChecks = crossDocService.runChecksForCase(caseId);
        boolean anyMaterialMismatch = crossChecks.stream().anyMatch(c ->
                c.matchStatus() == com.bidready.ai.verification.domain.CrossDocMatchStatus.MATERIAL_INCONSISTENCY);

        var scoreSummary = scoringService.computeScore(persistedResults);
        vCase.setOverallScore(scoreSummary.overallScore());
        vCase.setScoreBreakdown(scoreSummary.scoreBreakdown());
        vCase.setHasCriticalBlocker(scoreSummary.hasCriticalBlocker());
        RiskLevel preliminaryRisk = derivePreliminaryRiskLevel(scoreSummary.hasCriticalBlocker(), persistedResults);
        if (anyMaterialMismatch && (preliminaryRisk == RiskLevel.LOW || preliminaryRisk == RiskLevel.MODERATE)) {
            preliminaryRisk = RiskLevel.HIGH;
        }
        vCase.setOverallRiskLevel(preliminaryRisk);
        vCase.setStatus(scoreSummary.hasCriticalBlocker() || anyNeedsReview || anyMaterialMismatch
                ? CaseStatus.REVIEW_REQUIRED
                : CaseStatus.READY_FOR_DECISION);
        vCase.setLastEvaluatedAt(Instant.now());
        caseRepository.save(vCase);

        riskAndGapService.generateForCase(caseId);

        long elapsedSeconds = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000_000L);
        int discrepancies = (int) crossChecks.stream()
                .filter(c -> c.matchStatus() == com.bidready.ai.verification.domain.CrossDocMatchStatus.MATERIAL_INCONSISTENCY
                        || c.matchStatus() == com.bidready.ai.verification.domain.CrossDocMatchStatus.MINOR_INCONSISTENCY)
                .count();
        int manualInterventions = (int) persistedResults.stream()
                .filter(VerificationResult::isRequiresHumanReview)
                .count();
        roiMetricsService.recordMeasuredEvaluation(
                vCase, elapsedSeconds, linkedDocs.size(), persistedResults.size(),
                crossChecks.size(), discrepancies, manualInterventions);

        auditEventService.record("COMPLIANCE_EVALUATION_RUN", "VerificationCase", caseId, caseId,
                null, Map.of("overallScore", scoreSummary.overallScore().toString(),
                        "hasCriticalBlocker", scoreSummary.hasCriticalBlocker(),
                        "status", vCase.getStatus().name()),
                "Deterministic compliance rules, cross-checks, risk & lineage evaluated",
                "1.0.0", null);

        return getDashboard(caseId);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public ComplianceDashboardDto getDashboard(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        List<VerificationResult> results = resultRepository.findByVerificationCaseIdOrderByPriorityScoreDesc(caseId);
        Map<ComplianceStatus, Long> statusCounts = new EnumMap<>(ComplianceStatus.class);
        for (ComplianceStatus s : ComplianceStatus.values()) {
            statusCounts.put(s, 0L);
        }
        for (VerificationResult r : results) {
            statusCounts.merge(r.getStatus(), 1L, Long::sum);
        }

        List<CaseDocumentDto> docs = caseDocumentRepository.findByVerificationCaseId(caseId).stream()
                .map(this::toCaseDocumentDto)
                .toList();

        return new ComplianceDashboardDto(
                toSummary(vCase),
                vCase.getScoreBreakdown(),
                statusCounts,
                docs,
                results.stream().map(this::toResultDto).toList()
        );
    }

    private ReuseCheckStatus evaluateReuseFreshness(
            TenderVersion tv, Document doc, DocumentVersion dv, boolean reusedFromVault) {
        LocalDate deadline = tv.getSubmissionDeadline() != null
                ? tv.getSubmissionDeadline().atZone(ZoneOffset.UTC).toLocalDate()
                : LocalDate.now();
        if (dv.getExpiryDate() != null && dv.getExpiryDate().isBefore(deadline)) {
            return ReuseCheckStatus.EXPIRED;
        }
        if (reusedFromVault && ("OEM_AUTH".equalsIgnoreCase(doc.getDocumentType())
                || "MII_DECLARATION".equalsIgnoreCase(doc.getDocumentType())
                || "NON_BLACKLISTING_DECL".equalsIgnoreCase(doc.getDocumentType()))) {
            return ReuseCheckStatus.SCOPE_MISMATCH;
        }
        return ReuseCheckStatus.VALID_FOR_TENDER;
    }

    private int computePriorityScore(TenderRequirement req, ComplianceStatus status) {
        int base = switch (req.getCriticality()) {
            case CRITICAL_MANDATORY -> 60;
            case MANDATORY -> 40;
            case OPTIONAL_SCORED -> 20;
        };
        int statusBoost = switch (status) {
            case VERIFIED_NON_COMPLIANT, MISSING_EVIDENCE -> 35;
            case NEEDS_MANUAL_REVIEW, UNVERIFIABLE -> 25;
            case PARTIALLY_COMPLIANT -> 15;
            default -> 0;
        };
        return Math.min(100, base + statusBoost);
    }

    private RiskLevel derivePreliminaryRiskLevel(boolean hasCriticalBlocker, List<VerificationResult> results) {
        if (hasCriticalBlocker) {
            return RiskLevel.CRITICAL;
        }
        boolean anyMissingOrNonCompliant = results.stream().anyMatch(r ->
                r.getStatus() == ComplianceStatus.MISSING_EVIDENCE
                        || r.getStatus() == ComplianceStatus.VERIFIED_NON_COMPLIANT);
        if (anyMissingOrNonCompliant) {
            return RiskLevel.HIGH;
        }
        boolean anyManual = results.stream().anyMatch(VerificationResult::isRequiresHumanReview);
        return anyManual ? RiskLevel.MODERATE : RiskLevel.LOW;
    }

    private CaseSummaryDto toSummary(VerificationCase c) {
        return new CaseSummaryDto(
                c.getId(),
                c.getCaseCode(),
                c.getTenderVersion().getTender().getId(),
                c.getTenderVersion().getTender().getTenderReferenceNo(),
                c.getTenderVersion().getTender().getTitle(),
                c.getTenderVersion().getVersionNumber(),
                c.getBidder().getId(),
                c.getBidder().getLegalName(),
                c.getCaseMode(),
                c.getStatus(),
                c.getOverallScore(),
                c.isHasCriticalBlocker(),
                c.getOverallRiskLevel(),
                c.getLastEvaluatedAt(),
                c.getCreatedAt()
        );
    }

    private CaseDocumentDto toCaseDocumentDto(CaseDocument cd) {
        DocumentVersion dv = cd.getDocumentVersion();
        return new CaseDocumentDto(
                dv.getDocument().getId(),
                dv.getId(),
                dv.getDocument().getDocumentType(),
                dv.getDocument().getTitle(),
                dv.getVersionNumber(),
                cd.isReusedFromVault(),
                cd.getReuseCheckStatus(),
                cd.getLinkedAt()
        );
    }

    private VerificationResultDto toResultDto(VerificationResult r) {
        TenderRequirement req = r.getRequirement();
        return new VerificationResultDto(
                r.getId(),
                req.getId(),
                req.getRequirementCode(),
                req.getTitle(),
                req.getCategory(),
                req.getCriticality(),
                r.getRuleCode(),
                r.getRuleVersion(),
                r.getStatus(),
                r.getVerificationLabel(),
                r.getExplanation(),
                r.getCalculationDetails(),
                r.getEvidenceRefs(),
                r.getConfidenceBreakdown(),
                r.isRequiresHumanReview(),
                r.isOverridden(),
                r.getPriorityScore(),
                r.getEvaluatedAt()
        );
    }
}
