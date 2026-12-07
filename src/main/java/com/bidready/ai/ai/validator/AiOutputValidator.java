package com.bidready.ai.ai.validator;

import com.bidready.ai.ai.dto.AiExtractionDtos.AiDocumentExtractionResponse;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedFieldItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedRequirementItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiTenderAnalysisResponse;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Guards against AI hallucinations by verifying that extracted tender clauses and document fields
 * are actually grounded in the extracted source text and satisfy structural invariants.
 */
@Component
public class AiOutputValidator {

    private static final Set<String> NON_VALUE_MARKERS = Set.of("UNKNOWN", "NOT_FOUND", "UNVERIFIED", "N/A", "NONE", "");

    public ValidatedRequirements validateTenderRequirements(AiTenderAnalysisResponse raw, String sourceText) {
        if (raw == null || raw.requirements() == null) {
            return new ValidatedRequirements(List.of(), List.of("AI returned empty requirement list."));
        }
        String normalizedSource = normalizeForGrounding(sourceText);
        List<AiExtractedRequirementItem> accepted = new ArrayList<>();
        List<String> rejectedReasons = new ArrayList<>();

        for (AiExtractedRequirementItem item : raw.requirements()) {
            if (item == null || isBlank(item.title()) || isBlank(item.originalClause())) {
                rejectedReasons.add("Skipped requirement missing title or originalClause.");
                continue;
            }
            if (!isGroundedInSource(item.originalClause(), normalizedSource)) {
                rejectedReasons.add("Rejected potentially ungrounded clause for requirement '" + item.title() + "'.");
                continue;
            }
            int safePage = (item.pageNumber() != null && item.pageNumber() >= 1) ? item.pageNumber() : 1;
            double safeConf = clampConfidence(item.confidence());
            String code = isBlank(item.requirementCode())
                    ? "REQ-AI-" + (accepted.size() + 1)
                    : item.requirementCode().trim().toUpperCase(Locale.ROOT);

            accepted.add(new AiExtractedRequirementItem(
                    code,
                    item.title().trim(),
                    isBlank(item.description()) ? item.originalClause().trim() : item.description().trim(),
                    item.originalClause().trim(),
                    item.clauseReference(),
                    safePage,
                    item.category(),
                    item.criticality(),
                    item.ruleCode(),
                    item.thresholdNumeric(),
                    item.thresholdUnit(),
                    item.requiredDocType(),
                    isBlank(item.applicableBidderType()) ? "ALL" : item.applicableBidderType(),
                    safeConf
            ));
        }
        return new ValidatedRequirements(accepted, rejectedReasons);
    }

    public ValidatedFields validateDocumentFields(AiDocumentExtractionResponse raw, String sourceText) {
        if (raw == null || raw.fields() == null) {
            return new ValidatedFields(List.of(), List.of("AI returned empty field list."));
        }
        String normalizedSource = normalizeForGrounding(sourceText);
        List<AiExtractedFieldItem> accepted = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (AiExtractedFieldItem item : raw.fields()) {
            if (item == null || isBlank(item.fieldKey()) || isBlank(item.fieldValue())) {
                continue;
            }
            String valUpper = item.fieldValue().trim().toUpperCase(Locale.ROOT);
            if (NON_VALUE_MARKERS.contains(valUpper)) {
                continue;
            }
            String snippet = isBlank(item.sourceSnippet()) ? item.fieldValue() : item.sourceSnippet();
            if (!isGroundedInSource(snippet, normalizedSource) && !isGroundedInSource(item.fieldValue(), normalizedSource)) {
                warnings.add("Rejected ungrounded field '" + item.fieldKey() + "' = '" + item.fieldValue() + "'.");
                continue;
            }
            int safePage = (item.pageNumber() != null && item.pageNumber() >= 1) ? item.pageNumber() : 1;
            double safeConf = clampConfidence(item.confidence());
            String normVal = isBlank(item.normalizedValue()) ? item.fieldValue().trim() : item.normalizedValue().trim();

            accepted.add(new AiExtractedFieldItem(
                    item.fieldKey().trim().toUpperCase(Locale.ROOT),
                    item.fieldValue().trim(),
                    normVal,
                    safePage,
                    snippet.trim(),
                    safeConf
            ));
        }
        return new ValidatedFields(accepted, warnings);
    }

    /**
     * Checks whether the excerpt (or its core token window) appears in the source text after whitespace normalization.
     */
    boolean isGroundedInSource(String excerpt, String normalizedSource) {
        String normExcerpt = normalizeForGrounding(excerpt);
        if (normExcerpt.length() < 4) {
            return false;
        }
        if (normalizedSource.contains(normExcerpt)) {
            return true;
        }
        // Check significant anchor slice if minor punctuation differs
        if (normExcerpt.length() > 32) {
            String midSlice = normExcerpt.substring(0, Math.min(normExcerpt.length(), 40));
            return normalizedSource.contains(midSlice);
        }
        return false;
    }

    private String normalizeForGrounding(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private double clampConfidence(Double value) {
        if (value == null || Double.isNaN(value)) {
            return 0.5;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public record ValidatedRequirements(List<AiExtractedRequirementItem> accepted, List<String> warnings) {
    }

    public record ValidatedFields(List<AiExtractedFieldItem> accepted, List<String> warnings) {
    }
}
