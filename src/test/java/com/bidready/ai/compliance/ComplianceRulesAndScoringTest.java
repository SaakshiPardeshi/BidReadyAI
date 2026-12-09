package com.bidready.ai.compliance;

import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.bidder.domain.BidderFinancial;
import com.bidready.ai.bidder.domain.BidderProfile;
import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.rules.IndianStatutoryValidator;
import com.bidready.ai.compliance.rules.MiiLocalContentRule;
import com.bidready.ai.compliance.rules.StatutoryIdFormatRule;
import com.bidready.ai.compliance.rules.TurnoverThresholdRule;
import com.bidready.ai.compliance.scoring.WeightedComplianceScoringService;
import com.bidready.ai.tender.domain.ExtractionSource;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderVersion;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Deterministic unit tests for Java Compliance Rules and Weighted Compliance Scoring.
 */
class ComplianceRulesAndScoringTest {

    private final TurnoverThresholdRule turnoverRule = new TurnoverThresholdRule();
    private final MiiLocalContentRule miiRule = new MiiLocalContentRule();
    private final WeightedComplianceScoringService scoringService = new WeightedComplianceScoringService();

    @Test
    void turnoverBelowThresholdReturnsNonCompliantWhileAboveReturnsPartialWithoutDocOrCompliant() {
        TenderVersion tv = Mockito.mock(TenderVersion.class);
        when(tv.isMseExemptionAllowed()).thenReturn(false);

        Bidder bidder = Mockito.mock(Bidder.class);
        BidderProfile profile = Mockito.mock(BidderProfile.class);

        TenderRequirement req = new TenderRequirement(
                tv, "REQ-FIN-1", "Turnover", "Min 2.5 Cr", "Min 2.5 Cr", "Sec 4.1", 4,
                RequirementCategory.FINANCIAL, RequirementCriticality.CRITICAL_MANDATORY,
                "RULE_TURNOVER_THRESHOLD", new BigDecimal("25000000.00"), "INR", "TURNOVER_CERT",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        BidderFinancial lowFy = new BidderFinancial(profile, "2024-2025", new BigDecimal("18000000.00"), null, true, true);
        var lowCtx = new RuleEvaluationContext(tv, req, bidder, profile, List.of(), List.of(lowFy), List.of(), Map.of(), LocalDate.now());
        assertEquals(ComplianceStatus.VERIFIED_NON_COMPLIANT, turnoverRule.evaluate(lowCtx).status());

        BidderFinancial highFy = new BidderFinancial(profile, "2024-2025", new BigDecimal("30000000.00"), null, true, true);
        var highNoDocCtx = new RuleEvaluationContext(tv, req, bidder, profile, List.of(), List.of(highFy), List.of(), Map.of(), LocalDate.now());
        assertEquals(ComplianceStatus.PARTIALLY_COMPLIANT, turnoverRule.evaluate(highNoDocCtx).status());
    }

    @Test
    void highWeightedScoreNeverHidesCriticalMandatoryFailure() {
        TenderVersion tv = Mockito.mock(TenderVersion.class);

        TenderRequirement criticalFailReq = new TenderRequirement(
                tv, "REQ-CRIT", "Expired BIS", "BIS cert", "Clause 2", "2", 1,
                RequirementCategory.TECHNICAL, RequirementCriticality.CRITICAL_MANDATORY,
                "RULE_EXPIRY_FRESHNESS", null, null, "BIS_CERT",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        TenderRequirement mand1 = new TenderRequirement(
                tv, "REQ-M1", "GST", "GST", "Clause 3", "3", 1,
                RequirementCategory.STATUTORY, RequirementCriticality.MANDATORY,
                "RULE_DOC_PRESENCE", null, null, "GST_CERT",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        TenderRequirement mand2 = new TenderRequirement(
                tv, "REQ-M2", "PAN", "PAN", "Clause 4", "4", 1,
                RequirementCategory.STATUTORY, RequirementCriticality.MANDATORY,
                "RULE_DOC_PRESENCE", null, null, "PAN_CARD",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        TenderRequirement critPass = new TenderRequirement(
                tv, "REQ-C2", "Turnover", "Turnover", "Clause 5", "5", 1,
                RequirementCategory.FINANCIAL, RequirementCriticality.CRITICAL_MANDATORY,
                "RULE_TURNOVER_THRESHOLD", BigDecimal.TEN, "INR", "TURNOVER_CERT",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        List<VerificationResult> results = List.of(
                mockResult(criticalFailReq, ComplianceStatus.VERIFIED_NON_COMPLIANT),
                mockResult(mand1, ComplianceStatus.VERIFIED_COMPLIANT),
                mockResult(mand2, ComplianceStatus.VERIFIED_COMPLIANT),
                mockResult(critPass, ComplianceStatus.VERIFIED_COMPLIANT)
        );

        var summary = scoringService.computeScore(results);
        assertEquals(new BigDecimal("70.00"), summary.overallScore());
        assertTrue(summary.hasCriticalBlocker(), "Critical mandatory failure must trigger blocker flag!");
        assertFalse(summary.criticalBlockers().isEmpty());
    }

    @Test
    void miiRuleFlagsMissingDeclarationWithoutCallingItNonCompliant() {
        TenderVersion tv = Mockito.mock(TenderVersion.class);
        Bidder bidder = Mockito.mock(Bidder.class);
        TenderRequirement miiReq = new TenderRequirement(
                tv, "REQ-MII", "Local Content", "50% MII", "Clause 6", "6", 2,
                RequirementCategory.LOCAL_CONTENT, RequirementCriticality.MANDATORY,
                "RULE_MII_LOCAL_CONTENT", new BigDecimal("50"), "PCT", "MII_DECLARATION",
                ExtractionSource.MANUAL_ADDED, BigDecimal.ONE, RequirementReviewStatus.APPROVED);

        var ctx = new RuleEvaluationContext(tv, miiReq, bidder, null, List.of(), List.of(), List.of(), Map.of(), LocalDate.now());
        assertEquals(ComplianceStatus.MISSING_EVIDENCE, miiRule.evaluate(ctx).status());
    }

    @Test
    void indianStatutoryValidatorEnforcesMod36GstinAndDecodesPanCinUdyam() {
        assertTrue(IndianStatutoryValidator.validateGstin("27AABCA4821M1ZN").valid());
        assertEquals("Maharashtra", IndianStatutoryValidator.validateGstin("27AABCA4821M1ZN").details().get("stateName"));
        assertFalse(IndianStatutoryValidator.validateGstin("27AABCA4821M1Z5").valid(), "Invalid Mod-36 check digit must fail");

        var pan = IndianStatutoryValidator.validatePan("AABCA4821M");
        assertTrue(pan.valid());
        assertEquals("Company", pan.details().get("entityType"));

        var cin = IndianStatutoryValidator.validateCin("U31900MH2020PTC341209");
        assertTrue(cin.valid());
        assertEquals("2020", cin.details().get("incorporationYear"));

        assertTrue(IndianStatutoryValidator.validateUdyam("UDYAM-MH-01-0042891").valid());
        assertFalse(IndianStatutoryValidator.validateUdyam("UDYAM-XX-01-0042891").valid());
    }

    private VerificationResult mockResult(TenderRequirement req, ComplianceStatus status) {
        return new VerificationResult(
                null, req, req.getRuleCode(), "1.0", status,
                VerificationLabel.MANUAL_VERIFICATION, "test", Map.of(), List.of(), Map.of(), false, 50);
    }
}
