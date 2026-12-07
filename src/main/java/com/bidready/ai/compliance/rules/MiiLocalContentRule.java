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
public class MiiLocalContentRule implements ComplianceRule {

    private static final BigDecimal DEFAULT_CLASS_I_PCT = BigDecimal.valueOf(50);

    @Override
    public String getRuleCode() { return "RULE_MII_LOCAL_CONTENT"; }

    @Override
    public String getRuleVersion() { return "1.0"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        List<CaseDocument> docs = ctx.matchingDocuments(
                ctx.requirement().getRequiredDocType() != null ? ctx.requirement().getRequiredDocType() : "MII_DECLARATION");
        if (docs.isEmpty()) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), "MII_DECLARATION",
                    "Make in India local content self-certification / CA declaration is missing.");
        }

        BigDecimal requiredPct = ctx.requirement().getThresholdNumeric() != null
                ? ctx.requirement().getThresholdNumeric()
                : DEFAULT_CLASS_I_PCT;

        BigDecimal actualPct = ctx.findFieldInDocuments(docs, "LOCAL_CONTENT_PCT")
                .map(f -> RuleSupportHelper.parseDecimalOrNull(f.getNormalizedValue()))
                .orElse(ctx.bidderProfile() != null ? ctx.bidderProfile().getLocalContentPct() : null);

        if (actualPct == null) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "MII declaration uploaded, but local content percentage could not be verified automatically.",
                    Map.of("requiredPct", requiredPct), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        boolean compliant = actualPct.compareTo(requiredPct) >= 0;
        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(),
                compliant ? ComplianceStatus.VERIFIED_COMPLIANT : ComplianceStatus.VERIFIED_NON_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                compliant ? "Declared local content " + actualPct + "% meets required " + requiredPct + "%."
                        : "Declared local content " + actualPct + "% is below required " + requiredPct + "%.",
                Map.of("actualPct", actualPct, "requiredPct", requiredPct),
                RuleSupportHelper.toEvidenceRefs(docs), !compliant);
    }
}
