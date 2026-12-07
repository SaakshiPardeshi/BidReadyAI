package com.bidready.ai.ai.dto;

import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;

import java.math.BigDecimal;
import java.util.List;

/**
 * Structured AI output contracts for tender requirement extraction and document field extraction.
 */
public final class AiExtractionDtos {

    private AiExtractionDtos() {
    }

    public record AiTenderAnalysisResponse(
            List<AiExtractedRequirementItem> requirements,
            List<String> warnings
    ) {
    }

    public record AiExtractedRequirementItem(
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
            String applicableBidderType,
            Double confidence
    ) {
    }

    public record AiDocumentExtractionResponse(
            List<AiExtractedFieldItem> fields,
            List<String> warnings
    ) {
    }

    public record AiExtractedFieldItem(
            String fieldKey,
            String fieldValue,
            String normalizedValue,
            Integer pageNumber,
            String sourceSnippet,
            Double confidence
    ) {
    }
}
