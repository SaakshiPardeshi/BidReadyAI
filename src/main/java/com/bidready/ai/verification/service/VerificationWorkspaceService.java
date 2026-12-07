package com.bidready.ai.verification.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.compliance.repository.VerificationResultRepository;
import com.bidready.ai.compliance.scoring.WeightedComplianceScoringService;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.document.repository.ExtractedDocumentFieldRepository;
import com.bidready.ai.risk.service.RiskAndGapService;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.CaseStatus;
import com.bidready.ai.verification.domain.ClarificationRequest;
import com.bidready.ai.verification.domain.ClarificationStatus;
import com.bidready.ai.verification.domain.DecisionScope;
import com.bidready.ai.verification.domain.HumanDecision;
import com.bidready.ai.verification.domain.OfficerComment;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CaseDocumentRepository;
import com.bidready.ai.verification.repository.ClarificationRequestRepository;
import com.bidready.ai.verification.repository.HumanDecisionRepository;
import com.bidready.ai.verification.repository.OfficerCommentRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import com.bidready.ai.verification.web.WorkspaceDtos.AddCommentRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationCreateRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationDto;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationRespondRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.FinalDecisionRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.HumanDecisionDto;
import com.bidready.ai.verification.web.WorkspaceDtos.OfficerCommentDto;
import com.bidready.ai.verification.web.WorkspaceDtos.OverrideRequirementRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceExtractedFieldDto;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceRequirementItemDto;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceSnapshotDto;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Coordinates the 3-Pane Verification Workspace, officer requirement overrides,
 * clarification workflows, comments, and human-in-the-loop final decisions.
 */
@Service
public class VerificationWorkspaceService {

    private static final Set<CaseStatus> ALLOWED_FINAL_DECISIONS = Set.of(
            CaseStatus.APPROVED_ELIGIBLE,
            CaseStatus.CONDITIONALLY_ELIGIBLE,
            CaseStatus.REJECTED_NON_COMPLIANT
    );

    private final VerificationCaseRepository caseRepository;
    private final VerificationCaseService caseService;
    private final TenderRequirementRepository requirementRepository;
    private final VerificationResultRepository resultRepository;
    private final CaseDocumentRepository caseDocumentRepository;
    private final ExtractedDocumentFieldRepository fieldRepository;
    private final CrossDocumentCheckService crossDocService;
    private final RiskAndGapService riskAndGapService;
    private final OfficerCommentRepository commentRepository;
    private final ClarificationRequestRepository clarificationRepository;
    private final HumanDecisionRepository decisionRepository;
    private final WeightedComplianceScoringService scoringService;
    private final UserRepository userRepository;
    private final AuditEventService auditEventService;
    private final AccessGuardService accessGuard;

    public VerificationWorkspaceService(
            VerificationCaseRepository caseRepository,
            VerificationCaseService caseService,
            TenderRequirementRepository requirementRepository,
            VerificationResultRepository resultRepository,
            CaseDocumentRepository caseDocumentRepository,
            ExtractedDocumentFieldRepository fieldRepository,
            CrossDocumentCheckService crossDocService,
            RiskAndGapService riskAndGapService,
            OfficerCommentRepository commentRepository,
            ClarificationRequestRepository clarificationRepository,
            HumanDecisionRepository decisionRepository,
            WeightedComplianceScoringService scoringService,
            UserRepository userRepository,
            AuditEventService auditEventService,
            AccessGuardService accessGuard) {
        this.caseRepository = caseRepository;
        this.caseService = caseService;
        this.requirementRepository = requirementRepository;
        this.resultRepository = resultRepository;
        this.caseDocumentRepository = caseDocumentRepository;
        this.fieldRepository = fieldRepository;
        this.crossDocService = crossDocService;
        this.riskAndGapService = riskAndGapService;
        this.commentRepository = commentRepository;
        this.clarificationRepository = clarificationRepository;
        this.decisionRepository = decisionRepository;
        this.scoringService = scoringService;
        this.userRepository = userRepository;
        this.auditEventService = auditEventService;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public WorkspaceSnapshotDto getWorkspace(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        var dashboard = caseService.getDashboard(caseId);
        List<TenderRequirement> reqs = requirementRepository
                .findByTenderVersionIdOrderByRequirementCodeAsc(vCase.getTenderVersion().getId());
        Map<UUID, VerificationResult> resultByReq = resultRepository
                .findByVerificationCaseIdOrderByPriorityScoreDesc(caseId).stream()
                .collect(Collectors.toMap(r -> r.getRequirement().getId(), Function.identity(), (a, b) -> a));

        List<WorkspaceRequirementItemDto> reqItems = reqs.stream().map(req -> {
            VerificationResult r = resultByReq.get(req.getId());
            return new WorkspaceRequirementItemDto(
                    req.getId(),
                    req.getRequirementCode(),
                    req.getTitle(),
                    req.getDescription(),
                    req.getOriginalClause(),
                    req.getClauseReference(),
                    req.getPageNumber(),
                    req.getCategory(),
                    req.getCriticality(),
                    req.getRequiredDocType(),
                    r != null ? r.getRuleCode() : req.getRuleCode(),
                    r != null ? r.getRuleVersion() : "N/A",
                    r != null ? r.getStatus() : ComplianceStatus.VERIFICATION_PENDING,
                    r != null ? r.getVerificationLabel() : com.bidready.ai.common.VerificationLabel.MANUAL_VERIFICATION,
                    r != null ? r.getExplanation() : "Not evaluated yet. Run deterministic rules to populate.",
                    r != null ? r.getConfidenceBreakdown() : Map.of(),
                    r != null ? r.getEvidenceRefs() : List.of(),
                    r != null && r.isRequiresHumanReview(),
                    r != null && r.isOverridden()
            );
        }).toList();

        List<WorkspaceExtractedFieldDto> extractedFields = new ArrayList<>();
        for (CaseDocument cd : caseDocumentRepository.findByVerificationCaseId(caseId)) {
            var dv = cd.getDocumentVersion();
            var doc = dv.getDocument();
            for (ExtractedDocumentField f : fieldRepository.findByDocumentVersionIdOrderByFieldKeyAsc(dv.getId())) {
                extractedFields.add(new WorkspaceExtractedFieldDto(
                        doc.getId(), doc.getDocumentType(), doc.getTitle(), dv.getVersionNumber(),
                        f.getFieldKey(), f.getFieldValue(), f.getNormalizedValue(),
                        f.getPageNumber(), f.getSourceSnippet(), f.getConfidence(), f.getVerificationStatus()
                ));
            }
        }

        var crossChecks = crossDocService.listChecksForCase(caseId);
        var riskBundle = riskAndGapService.getBundle(caseId);

        List<OfficerCommentDto> comments = commentRepository.findByVerificationCaseIdOrderByCreatedAtDesc(caseId)
                .stream().map(this::toCommentDto).toList();
        List<ClarificationDto> clarifications = clarificationRepository.findByVerificationCaseIdOrderByCreatedAtDesc(caseId)
                .stream().map(this::toClarificationDto).toList();
        List<HumanDecisionDto> decisions = decisionRepository.findByVerificationCaseIdOrderByDecidedAtDesc(caseId)
                .stream().map(this::toDecisionDto).toList();

        return new WorkspaceSnapshotDto(
                dashboard.caseSummary(),
                dashboard.scoreBreakdown(),
                riskBundle.categoryCounts(),
                reqItems,
                dashboard.linkedDocuments(),
                extractedFields,
                crossChecks,
                riskBundle.risks(),
                riskBundle.recommendations(),
                riskBundle.gapClosureItems(),
                comments,
                clarifications,
                decisions
        );
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST')")
    @Transactional
    public HumanDecisionDto overrideRequirement(UUID caseId, UUID requirementId, OverrideRequirementRequest req) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        User actor = currentUser();

        VerificationResult result = resultRepository.findByVerificationCaseIdAndRequirementId(caseId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("Evaluation result not found for requirement " + requirementId));

        String previousStatus = result.getStatus().name();
        result.setStatus(req.newStatus());
        result.setRequiresHumanReview(req.newStatus() == ComplianceStatus.NEEDS_MANUAL_REVIEW);
        result.setOverridden(true);
        result.setExplanation("[OFFICER OVERRIDE by " + actor.getFullName() + ": " + req.reason() + "] " + result.getExplanation());
        resultRepository.save(result);

        HumanDecision decision = decisionRepository.save(new HumanDecision(
                vCase, result.getRequirement(), DecisionScope.REQUIREMENT_OVERRIDE,
                previousStatus, req.newStatus().name(), req.reason().trim(), actor));

        List<VerificationResult> allResults = resultRepository.findByVerificationCaseIdOrderByPriorityScoreDesc(caseId);
        var summary = scoringService.computeScore(allResults);
        vCase.setOverallScore(summary.overallScore());
        vCase.setScoreBreakdown(summary.scoreBreakdown());
        vCase.setHasCriticalBlocker(summary.hasCriticalBlocker());
        caseRepository.save(vCase);

        auditEventService.record("REQUIREMENT_OVERRIDDEN", "VerificationResult", result.getId(), caseId,
                Map.of("status", previousStatus),
                Map.of("status", req.newStatus().name(), "requirementCode", result.getRequirement().getRequirementCode()),
                req.reason().trim(), result.getRuleVersion(), null);

        return toDecisionDto(decision);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER')")
    @Transactional
    public HumanDecisionDto recordFinalDecision(UUID caseId, FinalDecisionRequest req) {
        if (!ALLOWED_FINAL_DECISIONS.contains(req.decisionStatus())) {
            throw new BusinessConflictException("Final decision must be APPROVED_ELIGIBLE, CONDITIONALLY_ELIGIBLE, or REJECTED_NON_COMPLIANT.");
        }
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        User actor = currentUser();

        String previousStatus = vCase.getStatus().name();
        vCase.setStatus(req.decisionStatus());
        vCase.setAssignedOfficer(actor);
        caseRepository.save(vCase);

        HumanDecision saved = decisionRepository.save(new HumanDecision(
                vCase, null, DecisionScope.FINAL_CASE_DECISION,
                previousStatus, req.decisionStatus().name(), req.reason().trim(), actor));
        auditEventService.record("FINAL_CASE_DECISION", "VerificationCase", caseId, caseId,
                Map.of("status", previousStatus),
                Map.of("status", req.decisionStatus().name()),
                req.reason().trim(), null, null);
        return toDecisionDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional
    public OfficerCommentDto addComment(UUID caseId, AddCommentRequest req) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        User actor = currentUser();
        TenderRequirement requirement = resolveRequirement(req.requirementId());

        OfficerComment saved = commentRepository.save(new OfficerComment(
                vCase, requirement, actor, req.commentText().trim()));
        auditEventService.record("OFFICER_COMMENT_ADDED", "OfficerComment", saved.getId(), caseId,
                null, Map.of("comment", saved.getCommentText()), "Officer review comment recorded", null, null);
        return toCommentDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST')")
    @Transactional
    public ClarificationDto requestClarification(UUID caseId, ClarificationCreateRequest req) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        User actor = currentUser();
        TenderRequirement requirement = resolveRequirement(req.requirementId());

        ClarificationRequest saved = clarificationRepository.save(new ClarificationRequest(
                vCase, requirement, actor, req.subject().trim(), req.message().trim(), req.dueAt()));
        if (vCase.getStatus() == CaseStatus.REVIEW_REQUIRED || vCase.getStatus() == CaseStatus.READY_FOR_DECISION) {
            vCase.setStatus(CaseStatus.CLARIFICATION_REQUESTED);
            caseRepository.save(vCase);
        }
        auditEventService.record("CLARIFICATION_REQUESTED", "ClarificationRequest", saved.getId(), caseId,
                null, Map.of("subject", saved.getSubject()), saved.getMessage(), null, null);
        return toClarificationDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public ClarificationDto respondToClarification(UUID clarificationId, ClarificationRespondRequest req) {
        ClarificationRequest cr = clarificationRepository.findWithGraphById(clarificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Clarification request not found: " + clarificationId));
        accessGuard.assertCanAccessOrganization(cr.getVerificationCase().getBidder().getOrganization().getId());

        cr.setBidderResponse(req.bidderResponse().trim());
        cr.setRespondedAt(Instant.now());
        cr.setStatus(ClarificationStatus.BIDDER_RESPONDED);
        ClarificationRequest saved = clarificationRepository.save(cr);

        VerificationCase vCase = cr.getVerificationCase();
        if (vCase.getStatus() == CaseStatus.CLARIFICATION_REQUESTED) {
            vCase.setStatus(CaseStatus.REVIEW_REQUIRED);
            caseRepository.save(vCase);
        }
        auditEventService.record("CLARIFICATION_RESPONDED", "ClarificationRequest", saved.getId(), vCase.getId(),
                Map.of("status", "OPEN"), Map.of("status", "BIDDER_RESPONDED"),
                saved.getBidderResponse(), null, null);
        return toClarificationDto(saved);
    }

    private TenderRequirement resolveRequirement(UUID requirementId) {
        if (requirementId == null) {
            return null;
        }
        return requirementRepository.findById(requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender requirement not found: " + requirementId));
    }

    private User currentUser() {
        return userRepository.findById(accessGuard.requireCurrentPrincipal().getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
    }

    private OfficerCommentDto toCommentDto(OfficerComment c) {
        return new OfficerCommentDto(
                c.getId(),
                c.getRequirement() != null ? c.getRequirement().getId() : null,
                c.getRequirement() != null ? c.getRequirement().getRequirementCode() : null,
                c.getAuthor().getFullName(),
                c.getCommentText(),
                c.getCreatedAt()
        );
    }

    private ClarificationDto toClarificationDto(ClarificationRequest c) {
        return new ClarificationDto(
                c.getId(),
                c.getRequirement() != null ? c.getRequirement().getId() : null,
                c.getRequirement() != null ? c.getRequirement().getRequirementCode() : null,
                c.getRequestedBy().getFullName(),
                c.getSubject(),
                c.getMessage(),
                c.getDueAt(),
                c.getStatus(),
                c.getBidderResponse(),
                c.getRespondedAt(),
                c.getCreatedAt()
        );
    }

    private HumanDecisionDto toDecisionDto(HumanDecision d) {
        return new HumanDecisionDto(
                d.getId(),
                d.getRequirement() != null ? d.getRequirement().getId() : null,
                d.getRequirement() != null ? d.getRequirement().getRequirementCode() : null,
                d.getDecisionScope(),
                d.getPreviousStatus(),
                d.getNewStatus(),
                d.getReason(),
                d.getDecidedBy().getFullName(),
                d.getDecidedAt()
        );
    }
}
