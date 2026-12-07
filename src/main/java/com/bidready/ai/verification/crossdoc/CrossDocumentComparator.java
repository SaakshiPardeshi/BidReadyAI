package com.bidready.ai.verification.crossdoc;

import com.bidready.ai.verification.domain.CrossDocMatchStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Compares normalized document fields using 7-tier non-accusatory discrepancy classification.
 */
@Component
public class CrossDocumentComparator {

    private final FieldNormalizer normalizer;

    public CrossDocumentComparator(FieldNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    public ComparisonOutcome compareIdentifiers(String fieldLabel, String leftRaw, String rightRaw) {
        if (isBlank(leftRaw) || isBlank(rightRaw)) {
            return new ComparisonOutcome(CrossDocMatchStatus.MISSING,
                    fieldLabel + " is missing in one of the sources; cross-check incomplete.");
        }
        if (leftRaw.trim().equals(rightRaw.trim())) {
            return new ComparisonOutcome(CrossDocMatchStatus.EXACT_MATCH,
                    fieldLabel + " matches identically across sources (" + leftRaw.trim() + ").");
        }
        String normLeft = normalizer.normalizeIdentifier(leftRaw);
        String normRight = normalizer.normalizeIdentifier(rightRaw);
        if (normLeft.equals(normRight)) {
            return new ComparisonOutcome(CrossDocMatchStatus.FORMATTING_DIFFERENCE,
                    fieldLabel + " matches after normalizing casing/spacing ('" + leftRaw + "' vs '" + rightRaw + "').");
        }
        return new ComparisonOutcome(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                fieldLabel + " differs across sources ('" + leftRaw + "' vs '" + rightRaw
                        + "'). May indicate an outdated record, subsidiary entity, or OCR variance — manual review recommended.");
    }

    public ComparisonOutcome compareCompanyNames(String leftRaw, String rightRaw) {
        if (isBlank(leftRaw) || isBlank(rightRaw)) {
            return new ComparisonOutcome(CrossDocMatchStatus.MISSING,
                    "Legal company name missing in one source; unable to complete name cross-check.");
        }
        if (leftRaw.trim().equals(rightRaw.trim())) {
            return new ComparisonOutcome(CrossDocMatchStatus.EXACT_MATCH,
                    "Legal company name matches identically ('" + leftRaw.trim() + "').");
        }
        String normLeft = normalizer.normalizeCompanyName(leftRaw);
        String normRight = normalizer.normalizeCompanyName(rightRaw);
        if (normLeft.equals(normRight)) {
            return new ComparisonOutcome(CrossDocMatchStatus.FORMATTING_DIFFERENCE,
                    "Company name differs only in corporate abbreviation/formatting ('" + leftRaw + "' vs '" + rightRaw + "').");
        }
        double sim = normalizer.jaccardTokenSimilarity(normLeft, normRight);
        if (sim >= 0.60) {
            return new ComparisonOutcome(CrossDocMatchStatus.MINOR_INCONSISTENCY,
                    "Company name shows partial similarity ('" + leftRaw + "' vs '" + rightRaw
                            + "'); may reflect trade name or abbreviation — analyst confirmation advised.");
        }
        return new ComparisonOutcome(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                "Company name differs significantly ('" + leftRaw + "' vs '" + rightRaw
                        + "'); may indicate group/sister entity, name change, or OCR misread — officer review required.");
    }

    public ComparisonOutcome compareAddresses(String leftRaw, String rightRaw) {
        if (isBlank(leftRaw) || isBlank(rightRaw)) {
            return new ComparisonOutcome(CrossDocMatchStatus.MISSING,
                    "Registered address missing in one source.");
        }
        if (leftRaw.trim().equalsIgnoreCase(rightRaw.trim())) {
            return new ComparisonOutcome(CrossDocMatchStatus.EXACT_MATCH, "Registered address matches across sources.");
        }
        String normLeft = normalizer.normalizeAddress(leftRaw);
        String normRight = normalizer.normalizeAddress(rightRaw);
        if (normLeft.equals(normRight)) {
            return new ComparisonOutcome(CrossDocMatchStatus.FORMATTING_DIFFERENCE,
                    "Registered address matches after punctuation/abbreviation normalization.");
        }
        double sim = normalizer.jaccardTokenSimilarity(normLeft, normRight);
        if (sim >= 0.55) {
            return new ComparisonOutcome(CrossDocMatchStatus.MINOR_INCONSISTENCY,
                    "Address partially overlaps; minor unit/landmark variance observed — review recommended.");
        }
        return new ComparisonOutcome(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                "Addresses appear inconsistent; may reflect branch vs. registered office — review recommended.");
    }

    public ComparisonOutcome compareMonetaryAmounts(String fieldLabel, String leftRaw, String rightRaw) {
        var leftOpt = normalizer.parseInrAmount(leftRaw);
        var rightOpt = normalizer.parseInrAmount(rightRaw);
        if (leftOpt.isEmpty() || rightOpt.isEmpty()) {
            return new ComparisonOutcome(CrossDocMatchStatus.UNABLE_TO_VERIFY,
                    "Could not parse numeric INR amount for " + fieldLabel + " comparison.");
        }
        BigDecimal left = leftOpt.get();
        BigDecimal right = rightOpt.get();
        if (left.compareTo(right) == 0) {
            return new ComparisonOutcome(CrossDocMatchStatus.EXACT_MATCH,
                    fieldLabel + " matches exactly at INR " + left.toPlainString() + ".");
        }
        BigDecimal max = left.abs().max(right.abs());
        if (max.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal diffPct = left.subtract(right).abs()
                    .divide(max, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));
            if (diffPct.compareTo(BigDecimal.ONE) <= 0) {
                return new ComparisonOutcome(CrossDocMatchStatus.MINOR_INCONSISTENCY,
                        fieldLabel + " differs by " + diffPct + "% (likely rounding difference: "
                                + left.toPlainString() + " vs " + right.toPlainString() + ").");
            }
        }
        return new ComparisonOutcome(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                fieldLabel + " differs materially across sources (INR " + left.toPlainString()
                        + " vs INR " + right.toPlainString() + "); financial statement reconciliation required.");
    }

    public ComparisonOutcome compareFinancialYears(String leftRaw, String rightRaw) {
        if (isBlank(leftRaw) || isBlank(rightRaw)) {
            return new ComparisonOutcome(CrossDocMatchStatus.MISSING, "Financial year missing in one source.");
        }
        if (leftRaw.trim().equals(rightRaw.trim())) {
            return new ComparisonOutcome(CrossDocMatchStatus.EXACT_MATCH, "Financial year matches (" + leftRaw.trim() + ").");
        }
        String normLeft = normalizer.normalizeFinancialYear(leftRaw);
        String normRight = normalizer.normalizeFinancialYear(rightRaw);
        if (normLeft.equals(normRight)) {
            return new ComparisonOutcome(CrossDocMatchStatus.FORMATTING_DIFFERENCE,
                    "Financial year matches after normalization ('" + leftRaw + "' vs '" + rightRaw + "' -> " + normLeft + ").");
        }
        return new ComparisonOutcome(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                "Financial years do not align ('" + leftRaw + "' vs '" + rightRaw + "').");
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public record ComparisonOutcome(CrossDocMatchStatus status, String explanation) {
    }
}
