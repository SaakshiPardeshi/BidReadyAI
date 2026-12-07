package com.bidready.ai.risk.service;

import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.compliance.repository.VerificationResultRepository;
import com.bidready.ai.risk.domain.ActionPriority;
import com.bidready.ai.risk.domain.GapClosureItem;
import com.bidready.ai.risk.domain.GapClosureStatus;
import com.bidready.ai.risk.domain.Recommendation;
import com.bidready.ai.risk.domain.RecommendationStatus;
import com.bidready.ai.risk.domain.RiskAssessment;
import com.bidready.ai.risk.domain.RiskCategory;
import com.bidready.ai.risk.domain.RiskLevel;
import com.bidready.ai.risk.domain.RiskReviewStatus;
import com.bidready.ai.risk.repository.GapClosureItemRepository;
import com.bidready.ai.risk.repository.RecommendationRepository;
import com.bidready.ai.risk.repository.RiskAssessmentRepository;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CrossDocMatchStatus;
import com.bidready.ai.verification.domain.CrossDocumentCheck;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CrossDocumentCheckRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Generates transparent 10-category Risk Assessments, actionable Recommendations,
 * and guided Compliance Gap Closure items from evaluation results and cross-checks.
 */
@Service
public class RiskAndGapService {

    private static final Map<String, String> ISSUING_AUTHORITY_GUIDE = Map.ofEntries(
            Map.entry("GST_CERT", "GST Common Portal (gst.gov.in)"),
            Map.entry("PAN_CARD", "Income Tax e-Filing / NSDL / UTIITSL"),
            Map.entry("UDYAM_CERT", "Ministry of MSME Udyam Portal (udyamregistration.gov.in)"),
            Map.entry("TURNOVER_CERT", "Practicing Chartered Accountant (with UDIN)"),
            Map.entry("FINANCIAL_STATEMENT", "Audited Balance Sheet & P&L / Statutory Auditor"),
            Map.entry("WORK_ORDER", "Previous Client / Procuring Entity Work Order & Completion Certificate"),
            Map.entry("OEM_AUTH", "Original Equipment Manufacturer (Tender-Specific MAF)"),
            Map.entry("MII_DECLARATION", "Authorized Signatory Self-Certification / Statutory Auditor (Class-I/II MII)"),
            Map.entry("ISO_CERT", "Accredited ISO Certification Body"),
            Map.entry("BIS_CERT", "Bureau of Indian Standards (bis.gov.in)"),
            Map.entry("NON_BLACKLISTING_DECL", "Bidder Authorized Signatory on Company Letterhead / Stamp Paper")
    );

    private final VerificationCaseRepository caseRepository;
    private final VerificationResultRepository resultRepository;
    private final CrossDocumentCheckRepository crossDocRepository;
    private final RiskAssessmentRepository riskRepository;
    private final RecommendationRepository recommendationRepository;
    private final GapClosureItemRepository gapRepository;
    private final AccessGuardService accessGuard;

    public RiskAndGapService(
            VerificationCaseRepository caseRepository,
            VerificationResultRepository resultRepository,
            CrossDocumentCheckRepository crossDocRepository,
            RiskAssessmentRepository riskRepository,
            RecommendationRepository recommendationRepository,
            GapClosureItemRepository gapRepository,
            AccessGuardService accessGuard) {
        this.caseRepository = caseRepository;
        this.resultRepository = resultRepository;
        this.crossDocRepository = crossDocRepository;
        this.riskRepository = riskRepository;
        this.recommendationRepository = recommendationRepository;
        this.gapRepository = gapRepository;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public RiskAndGapBundle generateForCase(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        riskRepository.deleteByVerificationCaseId(caseId);
        recommendationRepository.deleteByVerificationCaseId(caseId);
        gapRepository.deleteByVerificationCaseId(caseId);
        riskRepository.flush();

        List<VerificationResult> results = resultRepository.findByVerificationCaseIdOrderByPriorityScoreDesc(caseId);
        List<CrossDocumentCheck> crossChecks = crossDocRepository.findByVerificationCaseIdOrderByCheckedAtDesc(caseId);

        Instant deadline = vCase.getTenderVersion().getSubmissionDeadline();
        LocalDate dueDate = deadline != null ? deadline.atZone(ZoneOffset.UTC).toLocalDate() : LocalDate.now().plusDays(7);

        List<RiskAssessment> risks = new ArrayList<>();
        List<Recommendation> recommendations = new ArrayList<>();
        List<GapClosureItem> gaps = new ArrayList<>();

        for (VerificationResult res : results) {
            TenderRequirement req = res.getRequirement();
            if (res.getStatus() == ComplianceStatus.VERIFIED_COMPLIANT || res.getStatus() == ComplianceStatus.NOT_APPLICABLE) {
                continue;
            }

            RiskCategory riskCat = mapRiskCategory(req.getCategory(), res);
            RiskLevel severity = deriveSeverity(req.getCriticality(), res.getStatus());
            int points = pointsFor(severity);
            ActionPriority priority = mapPriority(severity);
            String whereToObtain = ISSUING_AUTHORITY_GUIDE.getOrDefault(
                    req.getRequiredDocType() != null ? req.getRequiredDocType().toUpperCase() : "",
                    "Relevant Issuing Authority / Bidder Compliance Team");

            String actionText = buildActionText(req, res.getStatus());

            risks.add(riskRepository.save(new RiskAssessment(
                    vCase, req, null, riskCat, severity, points,
                    res.getExplanation(),
                    req.getCriticality() == RequirementCriticality.CRITICAL_MANDATORY
                            ? "Potential bid disqualification if unresolved before evaluation."
                            : "May reduce technical/compliance score or delay evaluation.",
                    actionText)));

            recommendations.add(recommendationRepository.save(new Recommendation(
                    vCase, req,
                    req.getRequirementCode() + " (" + res.getStatus() + "): " + req.getTitle(),
                    actionText,
                    priority,
                    res.getExplanation(),
                    res.getStatus() == ComplianceStatus.MISSING_EVIDENCE ? "BIDDER" : "PROCUREMENT_OFFICER",
                    dueDate)));

            if (res.getStatus() == ComplianceStatus.MISSING_EVIDENCE
                    || res.getStatus() == ComplianceStatus.VERIFIED_NON_COMPLIANT
                    || res.getStatus() == ComplianceStatus.PARTIALLY_COMPLIANT
                    || res.getStatus() == ComplianceStatus.UNVERIFIABLE) {
                gaps.add(gapRepository.save(new GapClosureItem(
                        vCase, req,
                        req.getTitle() + " (" + (req.getRequiredDocType() != null ? req.getRequiredDocType() : req.getRequirementCode()) + ")",
                        req.getClauseReference(),
                        req.getDescription(),
                        actionText,
                        whereToObtain,
                        priority,
                        deadline)));
            }
        }

        for (CrossDocumentCheck check : crossChecks) {
            if (check.getMatchStatus() == CrossDocMatchStatus.MATERIAL_INCONSISTENCY
                    || check.getMatchStatus() == CrossDocMatchStatus.MINOR_INCONSISTENCY) {
                RiskLevel sev = check.getMatchStatus() == CrossDocMatchStatus.MATERIAL_INCONSISTENCY
                        ? RiskLevel.HIGH : RiskLevel.MODERATE;
                RiskCategory cat = check.getFieldName().contains("PAN") || check.getFieldName().contains("COMPANY")
                        ? RiskCategory.IDENTITY : RiskCategory.CROSS_DOCUMENT_INCONSISTENCY;
                risks.add(riskRepository.save(new RiskAssessment(
                        vCase, null, check.getLeftDocVersion(), cat, sev, pointsFor(sev),
                        check.getExplanation(),
                        "Conflicting entity or financial figures can trigger clarification or rejection.",
                        "Reconcile conflicting sources or request clarification from bidder.")));
                recommendations.add(recommendationRepository.save(new Recommendation(
                        vCase, null,
                        "Cross-Doc Check " + check.getCheckCode() + " (" + check.getMatchStatus() + ")",
                        "Review and reconcile " + check.getFieldName() + " between "
                                + (check.getLeftDocVersion() != null ? check.getLeftDocVersion().getDocument().getTitle() : "Digital Twin")
                                + " and "
                                + (check.getRightDocVersion() != null ? check.getRightDocVersion().getDocument().getTitle() : "Digital Twin"),
                        mapPriority(sev),
                        check.getExplanation(),
                        "VERIFICATION_ANALYST",
                        dueDate)));
            }
        }

        return getBundle(caseId);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public RiskAndGapBundle getBundle(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        List<RiskDto> risks = riskRepository.findByVerificationCaseIdOrderByRiskPointsDesc(caseId).stream()
                .map(r -> new RiskDto(
                        r.getId(), r.getRiskCategory(), r.getSeverity(), r.getRiskPoints(),
                        r.getRequirement() != null ? r.getRequirement().getRequirementCode() : null,
                        r.getReason(), r.getBusinessImpact(), r.getRecommendedAction(), r.getReviewStatus()))
                .toList();

        Map<RiskCategory, Long> categoryCounts = new EnumMap<>(RiskCategory.class);
        for (RiskCategory c : RiskCategory.values()) {
            categoryCounts.put(c, 0L);
        }
        for (RiskDto r : risks) {
            categoryCounts.merge(r.riskCategory(), 1L, Long::sum);
        }

        List<RecommendationDto> recs = recommendationRepository.findByVerificationCaseIdOrderByCreatedAtDesc(caseId).stream()
                .map(rec -> new RecommendationDto(
                        rec.getId(), rec.getRequirement() != null ? rec.getRequirement().getRequirementCode() : null,
                        rec.getProblemSummary(), rec.getActionText(), rec.getPriority(),
                        rec.getExplanation(), rec.getOwnerRole(), rec.getDueDate(), rec.getProgressStatus()))
                .toList();

        List<GapClosureDto> gaps = gapRepository.findByVerificationCaseIdOrderByUpdatedAtDesc(caseId).stream()
                .map(g -> new GapClosureDto(
                        g.getId(), g.getRequirement() != null ? g.getRequirement().getRequirementCode() : null,
                        g.getMissingOrWeakItem(), g.getClauseReference(), g.getWhyRequired(),
                        g.getActionRequired(), g.getWhereToObtain(), g.getPriority(),
                        g.getDeadline(), g.getProgressStatus()))
                .toList();

        return new RiskAndGapBundle(caseId, categoryCounts, risks, recs, gaps);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public GapClosureDto updateGapStatus(UUID gapId, GapClosureStatus status) {
        GapClosureItem item = gapRepository.findById(gapId)
                .orElseThrow(() -> new ResourceNotFoundException("Gap closure item not found: " + gapId));
        accessGuard.assertCanAccessOrganization(item.getVerificationCase().getBidder().getOrganization().getId());
        item.setProgressStatus(status);
        GapClosureItem saved = gapRepository.save(item);
        return new GapClosureDto(
                saved.getId(),
                saved.getRequirement() != null ? saved.getRequirement().getRequirementCode() : null,
                saved.getMissingOrWeakItem(), saved.getClauseReference(), saved.getWhyRequired(),
                saved.getActionRequired(), saved.getWhereToObtain(), saved.getPriority(),
                saved.getDeadline(), saved.getProgressStatus());
    }

    private RiskCategory mapRiskCategory(RequirementCategory cat, VerificationResult res) {
        if (res.getExplanation() != null && res.getExplanation().toLowerCase().contains("expired")) {
            return RiskCategory.EXPIRY;
        }
        if (res.getStatus() == ComplianceStatus.MISSING_EVIDENCE) {
            return RiskCategory.DOCUMENTATION;
        }
        return switch (cat) {
            case FINANCIAL -> RiskCategory.FINANCIAL;
            case STATUTORY, DECLARATION -> RiskCategory.STATUTORY;
            case TECHNICAL, OEM_AUTHORIZATION -> RiskCategory.TECHNICAL;
            case ELIGIBILITY, EXPERIENCE -> RiskCategory.ELIGIBILITY;
            case LOCAL_CONTENT, OTHER -> RiskCategory.TENDER_SPECIFIC;
        };
    }

    private RiskLevel deriveSeverity(RequirementCriticality crit, ComplianceStatus status) {
        if (status == ComplianceStatus.VERIFIED_NON_COMPLIANT) {
            return crit == RequirementCriticality.CRITICAL_MANDATORY ? RiskLevel.CRITICAL : RiskLevel.HIGH;
        }
        if (status == ComplianceStatus.MISSING_EVIDENCE) {
            return crit == RequirementCriticality.CRITICAL_MANDATORY ? RiskLevel.CRITICAL : RiskLevel.HIGH;
        }
        if (status == ComplianceStatus.PARTIALLY_COMPLIANT || status == ComplianceStatus.UNVERIFIABLE) {
            return RiskLevel.MODERATE;
        }
        return crit == RequirementCriticality.OPTIONAL_SCORED ? RiskLevel.LOW : RiskLevel.MODERATE;
    }

    private int pointsFor(RiskLevel level) {
        return switch (level) {
            case CRITICAL -> 90;
            case HIGH -> 70;
            case MODERATE -> 45;
            case LOW -> 20;
        };
    }

    private ActionPriority mapPriority(RiskLevel level) {
        return switch (level) {
            case CRITICAL -> ActionPriority.CRITICAL;
            case HIGH -> ActionPriority.HIGH;
            case MODERATE -> ActionPriority.MEDIUM;
            case LOW -> ActionPriority.LOW;
        };
    }

    private String buildActionText(TenderRequirement req, ComplianceStatus status) {
        String docLabel = req.getRequiredDocType() != null ? req.getRequiredDocType() : "supporting evidence";
        return switch (status) {
            case MISSING_EVIDENCE -> "Obtain and upload valid " + docLabel + " satisfying " + req.getRequirementCode() + ".";
            case VERIFIED_NON_COMPLIANT -> "Resolve non-compliance for " + req.getTitle() + " (renew expired certificate or submit qualifying evidence).";
            case PARTIALLY_COMPLIANT -> "Attach missing documentary proof (" + docLabel + ") to substantiate Digital Twin declaration.";
            case UNVERIFIABLE -> "Re-upload a clear, non-corrupted scan of " + docLabel + " for verification.";
            default -> "Conduct manual procurement review for " + req.getRequirementCode() + " and document justification.";
        };
    }

    public record RiskDto(
            UUID id, RiskCategory riskCategory, RiskLevel severity, int riskPoints,
            String requirementCode, String reason, String businessImpact,
            String recommendedAction, RiskReviewStatus reviewStatus
    ) {}

    public record RecommendationDto(
            UUID id, String requirementCode, String problemSummary, String actionText,
            ActionPriority priority, String explanation, String ownerRole,
            LocalDate dueDate, RecommendationStatus progressStatus
    ) {}

    public record GapClosureDto(
            UUID id, String requirementCode, String missingOrWeakItem, String clauseReference,
            String whyRequired, String actionRequired, String whereToObtain,
            ActionPriority priority, Instant deadline, GapClosureStatus progressStatus
    ) {}

    public record RiskAndGapBundle(
            UUID caseId,
            Map<RiskCategory, Long> categoryCounts,
            List<RiskDto> risks,
            List<RecommendationDto> recommendations,
            List<GapClosureDto> gapClosureItems
    ) {}
}
