package com.bidready.ai.verification;

import com.bidready.ai.verification.crossdoc.CrossDocumentComparator;
import com.bidready.ai.verification.crossdoc.FieldNormalizer;
import com.bidready.ai.verification.domain.CrossDocMatchStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic unit tests for FieldNormalizer and 7-tier CrossDocumentComparator.
 */
class CrossDocumentComparatorTest {

    private final FieldNormalizer normalizer = new FieldNormalizer();
    private final CrossDocumentComparator comparator = new CrossDocumentComparator(normalizer);

    @Test
    void classifiesCompanyNameFormattingDifferenceVsMaterialMismatch() {
        var fmt = comparator.compareCompanyNames("Aarav GridTech Pvt. Ltd.", "AARAV GRIDTECH PRIVATE LIMITED");
        assertEquals(CrossDocMatchStatus.FORMATTING_DIFFERENCE, fmt.status());

        var mat = comparator.compareCompanyNames("Aarav GridTech Pvt Ltd", "Apex Zenith Infra Corp");
        assertEquals(CrossDocMatchStatus.MATERIAL_INCONSISTENCY, mat.status());
        assertFalse(mat.explanation().toLowerCase().contains("fraud"), "Must not label mismatch as fraud");
    }

    @Test
    void verifiesPanAgainstGstinEmbeddedPan() {
        String panFromGstin = normalizer.extractPanFromGstin("27AABCU9603R1ZM").orElseThrow();
        assertEquals("AABCU9603R", panFromGstin);

        assertEquals(CrossDocMatchStatus.EXACT_MATCH,
                comparator.compareIdentifiers("PAN", "AABCU9603R", panFromGstin).status());

        assertEquals(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                comparator.compareIdentifiers("PAN", "ZZZZZ9999Z", panFromGstin).status());
    }

    @Test
    void distinguishesRoundingMinorVarianceFromMaterialTurnoverMismatchAndNormalizesFy() {
        assertEquals(CrossDocMatchStatus.MINOR_INCONSISTENCY,
                comparator.compareMonetaryAmounts("Turnover", "28000000", "28050000").status());

        assertEquals(CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                comparator.compareMonetaryAmounts("Turnover", "28000000", "19000000").status());

        var fy = comparator.compareFinancialYears("FY 2024-25", "2024-2025");
        assertEquals(CrossDocMatchStatus.FORMATTING_DIFFERENCE, fy.status());
        assertTrue(fy.explanation().contains("2024-2025"));
    }
}
