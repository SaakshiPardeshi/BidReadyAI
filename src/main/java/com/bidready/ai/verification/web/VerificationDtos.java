package com.bidready.ai.verification.web;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.risk.domain.RiskLevel;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.verification.domain.CaseMode;
import com.bidready.ai.verification.domain.CaseStatus;
import com.bidready.ai.verification.domain.ReuseCheckStatus;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VerificationDtos {

    private VerificationDtos() {
    }

    public record CreateCaseRequest(
            @NotNull(message = "Tender ID is required") UUID tenderId,
            UUID bidderId,
            CaseMode caseMode
    ) {
        public CreateCaseRequest {
            if (caseMode == null) {
                caseMode = CaseMode.OFFICIAL;
            }
        }
    }

    public record LinkDocumentRequest(
            @NotNull(message = "Document ID is required") UUID documentId,
            Integer versionNumber,
            Boolean reusedFromVault
    ) {
        public LinkDocumentRequest {
            reusedFromVault = Boolean.TRUE.equals(reusedFromVault);
        }
    }

    public record CaseDocumentDto(
            UUID documentId,
            UUID documentVersionId,
            String documentType,
            String title,
            int versionNumber,
            boolean reusedFromVault,
            ReuseCheckStatus reuseCheckStatus,
            Instant linkedAt
    ) {
    }

    public record CaseSummaryDto(
            UUID id,
            String caseCode,
            UUID tenderId,
            String tenderReferenceNo,
            String tenderTitle,
            int tenderVersionNumber,
            UUID bidderId,
            String bidderLegalName,
            CaseMode caseMode,
            CaseStatus status,
            BigDecimal overallScore,
            boolean hasCriticalBlocker,
            RiskLevel overallRiskLevel,
            Instant lastEvaluatedAt,
            Instant createdAt
    ) {
    }

    public record VerificationResultDto(
            UUID id,
            UUID requirementId,
            String requirementCode,
            String requirementTitle,
            RequirementCategory category,
            RequirementCriticality criticality,
            String ruleCode,
            String ruleVersion,
            ComplianceStatus status,
            VerificationLabel verificationLabel,
            String explanation,
            Map<String, Object> calculationDetails,
            List<Map<String, Object>> evidenceRefs,
            Map<String, Object> confidenceBreakdown,
            boolean requiresHumanReview,
            boolean overridden,
            int priorityScore,
            Instant evaluatedAt
    ) {
    }

    public record ComplianceDashboardDto(
            CaseSummaryDto caseSummary,
            Map<String, Object> scoreBreakdown,
            Map<ComplianceStatus, Long> statusCounts,
            List<CaseDocumentDto> linkedDocuments,
            List<VerificationResultDto> results
    ) {
    }
}
