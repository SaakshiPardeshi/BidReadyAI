package com.bidready.ai.compliance.rules;

import com.bidready.ai.bidder.domain.BidderRegistration;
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
public class ExpiryFreshnessRule implements ComplianceRule {

    @Override
    public String getRuleCode() { return "RULE_EXPIRY_FRESHNESS"; }

    @Override
    public String getRuleVersion() { return "1.0"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        String docType = ctx.requirement().getRequiredDocType();
        List<CaseDocument> docs = ctx.matchingDocuments(docType);
        if (docs.isEmpty()) {
            // Check Digital Twin registrations if document missing
            List<BidderRegistration> matchingRegs = ctx.registrations().stream()
                    .filter(r -> docType != null && docType.toUpperCase().contains(r.getRegistrationType().toUpperCase()))
                    .toList();
            if (matchingRegs.isEmpty()) {
                return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), docType,
                        "No certificate or registration found for " + docType + ".");
            }
            LocalDate regExpiry = matchingRegs.getFirst().getExpiryDate();
            if (regExpiry == null) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                        VerificationLabel.NEEDS_REVIEW,
                        "Registration exists in Digital Twin without expiry date or attached certificate PDF.",
                        Map.of("registrationType", matchingRegs.getFirst().getRegistrationType()), List.of(), true);
            }
            if (regExpiry.isBefore(ctx.evaluationDate())) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                        VerificationLabel.MANUAL_VERIFICATION,
                        "Registration expired on " + regExpiry + " (before " + ctx.evaluationDate() + ").",
                        Map.of("expiryDate", regExpiry.toString()), List.of(), true);
            }
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.PARTIALLY_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Digital Twin registration is valid until " + regExpiry + ", but supporting certificate PDF is not linked.",
                    Map.of("expiryDate", regExpiry.toString()), List.of(), true);
        }

        if (RuleSupportHelper.hasAnyUnreadable(docs)) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.UNVERIFIABLE,
                    VerificationLabel.NEEDS_REVIEW, "Certificate unreadable due to OCR/PDF failure.",
                    Map.of(), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        LocalDate expiry = RuleSupportHelper.resolveExpiry(docs.getFirst(), ctx);
        if (expiry == null) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "Document uploaded (" + docType + "), but expiry date could not be confirmed automatically.",
                    Map.of("evaluationDate", ctx.evaluationDate().toString()),
                    RuleSupportHelper.toEvidenceRefs(docs), true);
        }
        if (expiry.isBefore(ctx.evaluationDate())) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    "Certificate (" + docType + ") expired on " + expiry + " prior to " + ctx.evaluationDate() + ".",
                    Map.of("expiryDate", expiry.toString(), "evaluationDate", ctx.evaluationDate().toString()),
                    RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                "Certificate (" + docType + ") is valid until " + expiry + " (on/after " + ctx.evaluationDate() + ").",
                Map.of("expiryDate", expiry.toString(), "evaluationDate", ctx.evaluationDate().toString()),
                RuleSupportHelper.toEvidenceRefs(docs), false);
    }
}
