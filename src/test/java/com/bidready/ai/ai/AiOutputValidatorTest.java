package com.bidready.ai.ai;

import com.bidready.ai.ai.dto.AiExtractionDtos.AiDocumentExtractionResponse;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedFieldItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedRequirementItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiTenderAnalysisResponse;
import com.bidready.ai.ai.validator.AiOutputValidator;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Unit tests verifying AiOutputValidator rejects hallucinated clauses/fields
 * that do not appear in the source document text.
 */
class AiOutputValidatorTest {

    private final AiOutputValidator validator = new AiOutputValidator();

    @Test
    void rejectsUngroundedRequirementClausesAndAcceptsGroundedOnes() {
        String tenderText = "[PAGE 1]\nClause 3.1: Bidder must possess active GST Registration Certificate.\n"
                + "[PAGE 2]\nClause 4.2: Minimum average annual turnover of INR 25000000 required.";

        var grounded = new AiExtractedRequirementItem(
                "REQ-1", "Active GST", "Must have active GST",
                "Bidder must possess active GST Registration Certificate.", "Clause 3.1",
                1, RequirementCategory.STATUTORY, RequirementCriticality.CRITICAL_MANDATORY,
                "RULE_DOC_PRESENCE", null, null, "GST_CERT", "ALL", 0.91);

        var hallucinated = new AiExtractedRequirementItem(
                "REQ-FAKE", "ISO 27001", "Invented clause",
                "Bidder must hold NATO Secret Facility Clearance and ISO 99999.", "Clause 9.9",
                5, RequirementCategory.TECHNICAL, RequirementCriticality.MANDATORY,
                "RULE_DOC_PRESENCE", BigDecimal.TEN, null, "OTHER", "ALL", 0.99);

        var result = validator.validateTenderRequirements(
                new AiTenderAnalysisResponse(List.of(grounded, hallucinated), List.of()), tenderText);

        assertEquals(1, result.accepted().size());
        assertEquals("REQ-1", result.accepted().getFirst().requirementCode());
        assertFalse(result.warnings().isEmpty());
    }

    @Test
    void rejectsHallucinatedFieldsAndNotFoundMarkers() {
        String docText = "[PAGE 1]\nGSTIN: 27AABCU9603R1ZM\nLegal Name: Aarav GridTech Solutions Pvt Ltd";

        var validField = new AiExtractedFieldItem("GSTIN", "27AABCU9603R1ZM", "27AABCU9603R1ZM", 1, "27AABCU9603R1ZM", 0.95);
        var unknownMarker = new AiExtractedFieldItem("EXPIRY_DATE", "NOT_FOUND", null, 1, "", 0.0);
        var hallucinated = new AiExtractedFieldItem("PAN", "ZZZZZ9999Z", "ZZZZZ9999Z", 1, "PAN: ZZZZZ9999Z", 0.90);

        var result = validator.validateDocumentFields(
                new AiDocumentExtractionResponse(List.of(validField, unknownMarker, hallucinated), List.of()), docText);

        assertEquals(1, result.accepted().size());
        assertEquals("GSTIN", result.accepted().getFirst().fieldKey());
        assertFalse(result.warnings().isEmpty());
    }
}
