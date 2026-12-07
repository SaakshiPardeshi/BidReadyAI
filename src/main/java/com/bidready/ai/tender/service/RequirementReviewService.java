package com.bidready.ai.tender.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewLog;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.ReviewAction;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.repository.RequirementReviewLogRepository;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Implements the Human Requirement Review Gate: officers approve, edit, or reject
 * AI-extracted requirements with full before/after JSON change logs.
 */
@Service
public class RequirementReviewService {

    private final TenderRequirementRepository requirementRepository;
    private final RequirementReviewLogRepository reviewLogRepository;
    private final UserRepository userRepository;
    private final AccessGuardService accessGuard;
    private final AuditEventService auditEventService;

    public RequirementReviewService(
            TenderRequirementRepository requirementRepository,
            RequirementReviewLogRepository reviewLogRepository,
            UserRepository userRepository,
            AccessGuardService accessGuard,
            AuditEventService auditEventService) {
        this.requirementRepository = requirementRepository;
        this.reviewLogRepository = reviewLogRepository;
        this.userRepository = userRepository;
        this.accessGuard = accessGuard;
        this.auditEventService = auditEventService;
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public RequirementDto reviewRequirement(UUID requirementId, ReviewRequirementCommand command) {
        TenderRequirement req = requirementRepository.findById(requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("Requirement not found: " + requirementId));
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        User reviewer = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Reviewer user not found."));

        Map<String, Object> previous = snapshot(req);

        switch (command.action()) {
            case APPROVED -> req.setReviewStatus(RequirementReviewStatus.APPROVED);
            case REJECTED -> req.setReviewStatus(RequirementReviewStatus.REJECTED);
            case EDITED -> {
                if (command.title() != null && !command.title().isBlank()) {
                    req.setTitle(command.title().trim());
                }
                if (command.description() != null && !command.description().isBlank()) {
                    req.setDescription(command.description().trim());
                }
                if (command.category() != null) {
                    req.setCategory(command.category());
                }
                if (command.criticality() != null) {
                    req.setCriticality(command.criticality());
                }
                if (command.ruleCode() != null) {
                    req.setRuleCode(command.ruleCode().isBlank() ? null : command.ruleCode().trim());
                }
                if (command.thresholdNumeric() != null) {
                    req.setThresholdNumeric(command.thresholdNumeric());
                }
                if (command.thresholdUnit() != null) {
                    req.setThresholdUnit(command.thresholdUnit());
                }
                if (command.requiredDocType() != null) {
                    req.setRequiredDocType(command.requiredDocType());
                }
                req.setReviewStatus(RequirementReviewStatus.EDITED_APPROVED);
            }
            case MANUALLY_ADDED -> throw new IllegalArgumentException("Use TenderService.addManualRequirement for manual additions.");
        }

        req.setReviewedBy(reviewer);
        req.setReviewedAt(Instant.now());
        req.setReviewComment(command.comment());
        TenderRequirement saved = requirementRepository.save(req);

        Map<String, Object> updated = snapshot(saved);
        reviewLogRepository.save(new RequirementReviewLog(
                saved, reviewer, command.action(), previous, updated, command.comment()));
        auditEventService.record("REQUIREMENT_REVIEWED", "TenderRequirement", saved.getId(), null,
                previous, updated, command.comment(), null, null);

        return toDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public List<RequirementReviewLogDto> getHistory(UUID requirementId) {
        return reviewLogRepository.findByRequirementIdOrderByCreatedAtDesc(requirementId).stream()
                .map(l -> new RequirementReviewLogDto(
                        l.getId(),
                        l.getAction(),
                        l.getReviewer().getFullName(),
                        l.getComment(),
                        l.getPreviousJson(),
                        l.getUpdatedJson(),
                        l.getCreatedAt()))
                .toList();
    }

    private Map<String, Object> snapshot(TenderRequirement r) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", r.getTitle());
        map.put("category", r.getCategory().name());
        map.put("criticality", r.getCriticality().name());
        map.put("ruleCode", r.getRuleCode());
        map.put("thresholdNumeric", r.getThresholdNumeric());
        map.put("thresholdUnit", r.getThresholdUnit());
        map.put("requiredDocType", r.getRequiredDocType());
        map.put("reviewStatus", r.getReviewStatus().name());
        return map;
    }

    private RequirementDto toDto(TenderRequirement r) {
        return new RequirementDto(
                r.getId(), r.getTenderVersion().getId(), r.getRequirementCode(), r.getTitle(),
                r.getDescription(), r.getOriginalClause(), r.getClauseReference(), r.getPageNumber(),
                r.getCategory(), r.getCriticality(), r.getRuleCode(), r.getThresholdNumeric(),
                r.getThresholdUnit(), r.getRequiredDocType(), r.getExtractionSource(),
                r.getExtractionConfidence(), r.getReviewStatus());
    }

    public record ReviewRequirementCommand(
            ReviewAction action,
            String title,
            String description,
            RequirementCategory category,
            RequirementCriticality criticality,
            String ruleCode,
            BigDecimal thresholdNumeric,
            String thresholdUnit,
            String requiredDocType,
            String comment
    ) {
    }

    public record RequirementReviewLogDto(
            UUID id,
            ReviewAction action,
            String reviewerName,
            String comment,
            Map<String, Object> previousJson,
            Map<String, Object> updatedJson,
            Instant createdAt
    ) {
    }
}
