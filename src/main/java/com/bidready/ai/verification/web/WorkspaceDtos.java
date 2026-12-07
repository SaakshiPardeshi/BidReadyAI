package com.bidready.ai.verification.web;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.document.domain.FieldVerificationStatus;
import com.bidready.ai.risk.domain.RiskCategory;
import com.bidready.ai.risk.domain.RiskLevel;
import com.bidready.ai.risk.service.RiskAndGapService.GapClosureDto;
import com.bidready.ai.risk.service.RiskAndGapService.RecommendationDto;
import com.bidready.ai.risk.service.RiskAndGapService.RiskDto;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService.CrossDocumentCheckDto;
import com.bidready.ai.verification.domain.CaseStatus;
import com.bidready.ai.verification.domain.ClarificationStatus;
import com.bidready.ai.verification.domain.DecisionScope;
import com.bidready.ai.verification.web.VerificationDtos.CaseDocumentDto;
import com.bidready.ai.verification.web.VerificationDtos.CaseSummaryDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WorkspaceDtos {

    private WorkspaceDtos() {
    }

    public record OverrideRequirementRequest(
            @NotNull(message = "New compliance status is required") ComplianceStatus newStatus,
            @NotBlank(message = "Override justification reason is required") String reason
    ) {
    }

    public record FinalDecisionRequest(
            @NotNull(message = "Final decision status is required") CaseStatus decisionStatus,
            @NotBlank(message = "Decision reason is required") String reason
    ) {
    }

    public record AddCommentRequest(
            UUID requirementId,
            @NotBlank(message = "Comment text is required") String commentText
    ) {
    }

    public record ClarificationCreateRequest(
            UUID requirementId,
            @NotBlank(message = "Subject is required") String subject,
            @NotBlank(message = "Message is required") String message,
            Instant dueAt
    ) {
    }

    public record ClarificationRespondRequest(
            @NotBlank(message = "Response is required") String bidderResponse
    ) {
    }

    public record WorkspaceRequirementItemDto(
            UUID requirementId,
            String requirementCode,
            String title,
            String description,
            String originalClause,
            String clauseReference,
            Integer pageNumber,
            RequirementCategory category,
            RequirementCriticality criticality,
            String requiredDocType,
            String ruleCode,
            String ruleVersion,
            ComplianceStatus status,
            VerificationLabel verificationLabel,
            String explanation,
            Map<String, Object> confidenceBreakdown,
            List<Map<String, Object>> evidenceRefs,
            boolean requiresHumanReview,
            boolean overridden
    ) {
    }

    public record WorkspaceExtractedFieldDto(
            UUID documentId,
            String documentType,
            String documentTitle,
            int versionNumber,
            String fieldKey,
            String fieldValue,
            String normalizedValue,
            Integer pageNumber,
            String sourceSnippet,
            BigDecimal confidence,
            FieldVerificationStatus verificationStatus
    ) {
    }

    public record OfficerCommentDto(
            UUID id,
            UUID requirementId,
            String requirementCode,
            String authorName,
            String commentText,
            Instant createdAt
    ) {
    }

    public record ClarificationDto(
            UUID id,
            UUID requirementId,
            String requirementCode,
            String requestedByName,
            String subject,
            String message,
            Instant dueAt,
            ClarificationStatus status,
            String bidderResponse,
            Instant respondedAt,
            Instant createdAt
    ) {
    }

    public record HumanDecisionDto(
            UUID id,
            UUID requirementId,
            String requirementCode,
            DecisionScope decisionScope,
            String previousStatus,
            String newStatus,
            String reason,
            String decidedByName,
            Instant decidedAt
    ) {
    }

    public record WorkspaceSnapshotDto(
            CaseSummaryDto caseSummary,
            Map<String, Object> scoreBreakdown,
            Map<RiskCategory, Long> riskCategoryCounts,
            List<WorkspaceRequirementItemDto> requirements,
            List<CaseDocumentDto> linkedDocuments,
            List<WorkspaceExtractedFieldDto> extractedFields,
            List<CrossDocumentCheckDto> crossChecks,
            List<RiskDto> risks,
            List<RecommendationDto> recommendations,
            List<GapClosureDto> gapClosureItems,
            List<OfficerCommentDto> comments,
            List<ClarificationDto> clarifications,
            List<HumanDecisionDto> humanDecisions
    ) {
    }
}
