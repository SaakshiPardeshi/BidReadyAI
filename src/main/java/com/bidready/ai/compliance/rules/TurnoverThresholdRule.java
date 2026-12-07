package com.bidready.ai.compliance.rules;

import com.bidready.ai.bidder.domain.BidderFinancial;
import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.engine.ComplianceRule;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.engine.RuleEvaluationOutcome;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CaseDocument;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic financial turnover threshold rule supporting multi-year average calculation
 * and conditional MSE/Startup relaxations when explicitly allowed by the tender version.
 */
@Component
public class TurnoverThresholdRule implements ComplianceRule {

    @Override
    public String getRuleCode() { return "RULE_TURNOVER_THRESHOLD"; }

    @Override
    public String getRuleVersion() { return "1.0"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        BigDecimal requiredInr = ctx.requirement().getThresholdNumeric();
        List<CaseDocument> docs = ctx.matchingDocuments(
                ctx.requirement().getRequiredDocType() != null ? ctx.requirement().getRequiredDocType() : "TURNOVER_CERT");
        if (docs.isEmpty()) {
            docs = ctx.matchingDocuments("FINANCIAL_STATEMENT");
        }

        // Conditional MSE / Startup exemption only if tender explicitly permits AND bidder holds proof
        if (ctx.tenderVersion().isMseExemptionAllowed() && ctx.bidderProfile() != null && ctx.bidderProfile().isMse()
                && !ctx.matchingDocuments("UDYAM_CERT").isEmpty()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Satisfied via tender-permitted MSE turnover exemption (verified Udyam certificate linked).",
                    Map.of("exemptionApplied", "MSE", "requiredThresholdInr", requiredInr != null ? requiredInr : BigDecimal.ZERO),
                    RuleSupportHelper.toEvidenceRefs(ctx.matchingDocuments("UDYAM_CERT")), false);
        }

        if (requiredInr == null) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "Tender turnover requirement lacks a numeric INR threshold; officer confirmation required.",
                    Map.of(), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        BigDecimal evaluatedTurnover = null;
        String sourceNote = "";

        if (!ctx.financials().isEmpty()) {
            BigDecimal sum = ctx.financials().stream()
                    .map(BidderFinancial::getAnnualTurnoverInr)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            evaluatedTurnover = sum.divide(BigDecimal.valueOf(ctx.financials().size()), 2, RoundingMode.HALF_UP);
            sourceNote = "Average across " + ctx.financials().size() + " Digital Twin financial year(s)";
        } else {
            var extractedOpt = ctx.findFieldInDocuments(docs, "ANNUAL_TURNOVER_INR");
            if (extractedOpt.isPresent()) {
                evaluatedTurnover = RuleSupportHelper.parseDecimalOrNull(extractedOpt.get().getNormalizedValue());
                sourceNote = "Extracted turnover from " + docs.getFirst().getDocumentVersion().getOriginalFilename();
            }
        }

        if (evaluatedTurnover == null) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), "TURNOVER_CERT",
                    "No financial year turnover data or extracted TURNOVER_CERT found to evaluate INR " + requiredInr + " threshold.");
        }

        Map<String, Object> calc = new LinkedHashMap<>();
        calc.put("requiredThresholdInr", requiredInr);
        calc.put("evaluatedTurnoverInr", evaluatedTurnover);
        calc.put("source", sourceNote);
        calc.put("documentEvidenceCount", docs.size());

        if (evaluatedTurnover.compareTo(requiredInr) >= 0) {
            if (docs.isEmpty()) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.PARTIALLY_COMPLIANT,
                        VerificationLabel.MANUAL_VERIFICATION,
                        "Digital Twin average turnover (INR " + evaluatedTurnover + ") meets threshold (INR "
                                + requiredInr + "), but supporting CA/Financial PDF is not attached to case.",
                        calc, List.of(), true);
            }
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Evaluated turnover INR " + evaluatedTurnover + " satisfies required threshold INR " + requiredInr + ".",
                    calc, RuleSupportHelper.toEvidenceRefs(docs), false);
        }

        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                "Evaluated turnover INR " + evaluatedTurnover + " is below required threshold INR " + requiredInr + ".",
                calc, RuleSupportHelper.toEvidenceRefs(docs), true);
    }
}
