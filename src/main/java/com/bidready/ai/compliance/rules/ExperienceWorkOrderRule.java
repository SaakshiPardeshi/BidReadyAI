package com.bidready.ai.compliance.rules;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.engine.ComplianceRule;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.engine.RuleEvaluationOutcome;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CaseDocument;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Component
public class ExperienceWorkOrderRule implements ComplianceRule {

    @Override
    public String getRuleCode() { return "RULE_EXPERIENCE_WORK_ORDER"; }

    @Override
    public String getRuleVersion() { return "1.0"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        List<CaseDocument> docs = ctx.matchingDocuments(
                ctx.requirement().getRequiredDocType() != null ? ctx.requirement().getRequiredDocType() : "WORK_ORDER");

        if (ctx.tenderVersion().isMseExemptionAllowed() && ctx.bidderProfile() != null && ctx.bidderProfile().isMse()
                && !ctx.matchingDocuments("UDYAM_CERT").isEmpty()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Satisfied via tender-permitted MSE prior-experience relaxation (Udyam certificate verified).",
                    Map.of("exemptionApplied", "MSE"),
                    RuleSupportHelper.toEvidenceRefs(ctx.matchingDocuments("UDYAM_CERT")), false);
        }

        if (docs.isEmpty()) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), "WORK_ORDER",
                    "Prior experience certificates / work orders are missing from case evidence.");
        }

        BigDecimal threshold = ctx.requirement().getThresholdNumeric();
        String unit = ctx.requirement().getThresholdUnit();
        if (threshold == null) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "Work order(s) attached; no numeric threshold specified for automated evaluation.",
                    Map.of("workOrderCount", docs.size()), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        if ("YEARS".equalsIgnoreCase(unit)) {
            Integer actualYears = ctx.bidderProfile() != null ? ctx.bidderProfile().getYearsInOperation() : null;
            if (actualYears == null) {
                actualYears = ctx.findFieldInDocuments(docs, "EXPERIENCE_YEARS")
                        .map(f -> RuleSupportHelper.parseDecimalOrNull(f.getNormalizedValue()))
                        .map(BigDecimal::intValue)
                        .orElse(null);
            }
            if (actualYears == null) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                        VerificationLabel.NEEDS_REVIEW, "Work order uploaded, but years of experience not extracted.",
                        Map.of("requiredYears", threshold), RuleSupportHelper.toEvidenceRefs(docs), true);
            }
            if (BigDecimal.valueOf(actualYears).compareTo(threshold) >= 0) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                        VerificationLabel.MANUAL_VERIFICATION,
                        "Experience (" + actualYears + " years) meets required minimum (" + threshold + " years).",
                        Map.of("actualYears", actualYears, "requiredYears", threshold),
                        RuleSupportHelper.toEvidenceRefs(docs), false);
            }
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Experience (" + actualYears + " years) is below required minimum (" + threshold + " years).",
                    Map.of("actualYears", actualYears, "requiredYears", threshold),
                    RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        BigDecimal workValue = ctx.findFieldInDocuments(docs, "WORK_ORDER_VALUE_INR")
                .map(f -> RuleSupportHelper.parseDecimalOrNull(f.getNormalizedValue()))
                .orElse(null);
        if (workValue == null) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW, "Work order uploaded; contract value requires officer review.",
                    Map.of("requiredThreshold", threshold), RuleSupportHelper.toEvidenceRefs(docs), true);
        }
        boolean ok = workValue.compareTo(threshold) >= 0;
        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(),
                ok ? ComplianceStatus.VERIFIED_COMPLIANT : ComplianceStatus.VERIFIED_NON_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                ok ? "Work order value INR " + workValue + " meets required INR " + threshold
                        : "Work order value INR " + workValue + " is below required INR " + threshold,
                Map.of("workOrderValueInr", workValue, "requiredThreshold", threshold),
                RuleSupportHelper.toEvidenceRefs(docs), !ok);
    }
}
