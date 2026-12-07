package com.bidready.ai.tender.web;

import com.bidready.ai.tender.domain.ExtractionSource;
import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.TenderStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TenderDtos {

    private TenderDtos() {
    }

    public record CreateTenderRequest(
            @NotBlank(message = "Tender reference number is required") @Size(max = 100) String tenderReferenceNo,
            @NotBlank(message = "Title is required") @Size(max = 350) String title,
            @Size(max = 200) String departmentName,
            @NotNull(message = "Procurement category is required") ProcurementCategory procurementCategory,
            @DecimalMin("0.00") BigDecimal estimatedValueInr,
            Instant submissionDeadline,
            Boolean mseExemptionAllowed,
            Boolean startupExemptionAllowed,
            Boolean miiPreferenceApplicable
    ) {
        public CreateTenderRequest {
            mseExemptionAllowed = Boolean.TRUE.equals(mseExemptionAllowed);
            startupExemptionAllowed = Boolean.TRUE.equals(startupExemptionAllowed);
            miiPreferenceApplicable = Boolean.TRUE.equals(miiPreferenceApplicable);
        }
    }

    public record CreateVersionRequest(
            Instant submissionDeadline,
            Boolean mseExemptionAllowed,
            Boolean startupExemptionAllowed,
            Boolean miiPreferenceApplicable,
            @NotBlank(message = "Change summary is required for a new version") String changeSummary
    ) {
        public CreateVersionRequest {
            mseExemptionAllowed = Boolean.TRUE.equals(mseExemptionAllowed);
            startupExemptionAllowed = Boolean.TRUE.equals(startupExemptionAllowed);
            miiPreferenceApplicable = Boolean.TRUE.equals(miiPreferenceApplicable);
        }
    }

    public record AddManualRequirementRequest(
            @NotBlank(message = "Requirement code is required") @Size(max = 40) String requirementCode,
            @NotBlank(message = "Title is required") @Size(max = 255) String title,
            @NotBlank(message = "Description is required") String description,
            @NotBlank(message = "Original clause text is required") String originalClause,
            @Size(max = 100) String clauseReference,
            @Min(1) Integer pageNumber,
            @NotNull RequirementCategory category,
            @NotNull RequirementCriticality criticality,
            @Size(max = 60) String ruleCode,
            BigDecimal thresholdNumeric,
            @Size(max = 40) String thresholdUnit,
            @Size(max = 60) String requiredDocType
    ) {
    }

    public record TenderVersionDto(
            UUID id,
            int versionNumber,
            Instant submissionDeadline,
            boolean mseExemptionAllowed,
            boolean startupExemptionAllowed,
            boolean miiPreferenceApplicable,
            String changeSummary,
            boolean active,
            Instant createdAt
    ) {
    }

    public record TenderSummaryDto(
            UUID id,
            UUID procuringOrgId,
            String procuringOrgName,
            String tenderReferenceNo,
            String title,
            String departmentName,
            ProcurementCategory procurementCategory,
            BigDecimal estimatedValueInr,
            TenderStatus status,
            Instant createdAt
    ) {
    }

    public record TenderDetailDto(
            UUID id,
            UUID procuringOrgId,
            String procuringOrgName,
            String tenderReferenceNo,
            String title,
            String departmentName,
            ProcurementCategory procurementCategory,
            BigDecimal estimatedValueInr,
            TenderStatus status,
            Instant createdAt,
            List<TenderVersionDto> versions
    ) {
    }

    public record RequirementDto(
            UUID id,
            UUID tenderVersionId,
            String requirementCode,
            String title,
            String description,
            String originalClause,
            String clauseReference,
            Integer pageNumber,
            RequirementCategory category,
            RequirementCriticality criticality,
            String ruleCode,
            BigDecimal thresholdNumeric,
            String thresholdUnit,
            String requiredDocType,
            ExtractionSource extractionSource,
            BigDecimal extractionConfidence,
            RequirementReviewStatus reviewStatus
    ) {
    }
}
