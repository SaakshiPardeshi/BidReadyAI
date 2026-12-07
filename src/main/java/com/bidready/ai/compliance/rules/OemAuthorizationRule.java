package com.bidready.ai.compliance.rules;

import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.engine.ComplianceRule;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.engine.RuleEvaluationOutcome;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CaseDocument;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Component
public class OemAuthorizationRule implements ComplianceRule {

    @Override
    public String getRuleCode() { return "RULE_OEM_AUTHORIZATION"; }

    @Override
    public String getRuleVersion() { return "1.0"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        if (ctx.bidder().getBidderType() == BidderType.OEM) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Bidder is registered directly as an Original Equipment Manufacturer (OEM).",
                    Map.of("bidderType", "OEM"), List.of(), false);
        }

        List<CaseDocument> docs = ctx.matchingDocuments(
                ctx.requirement().getRequiredDocType() != null ? ctx.requirement().getRequiredDocType() : "OEM_AUTH");
        if (docs.isEmpty()) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), "OEM_AUTH",
                    "Tender-specific OEM Authorization letter (MAF) is missing.");
        }

        CaseDocument cd = docs.getFirst();
        LocalDate expiry = RuleSupportHelper.resolveExpiry(cd, ctx);
        if (expiry != null && expiry.isBefore(ctx.evaluationDate())) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "OEM authorization letter expired on " + expiry + ".",
                    Map.of("expiryDate", expiry.toString()), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        if (cd.isReusedFromVault()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "OEM authorization was reused from vault; tender-specific MAF validity must be confirmed by officer.",
                    Map.of("reusedFromVault", true), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                "OEM authorization document is attached and valid.",
                Map.of("docCount", docs.size()), RuleSupportHelper.toEvidenceRefs(docs), false);
    }
}
