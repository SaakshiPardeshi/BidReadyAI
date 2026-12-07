package com.bidready.ai.compliance.rules;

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

/**
 * Default document-presence and readability check.
 * Missing evidence yields MISSING_EVIDENCE (never blindly VERIFIED_NON_COMPLIANT).
 */
@Component
public class DocumentPresenceRule implements ComplianceRule {

    @Override
    public String getRuleCode() {
        return "RULE_DOC_PRESENCE";
    }

    @Override
    public String getRuleVersion() {
        return "1.0";
    }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        String docType = ctx.requirement().getRequiredDocType();
        if (docType == null || docType.isBlank()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "Requirement does not specify an automated document type; manual verification required.",
                    Map.of("reason", "NO_REQUIRED_DOC_TYPE"), List.of(), true);
        }

        List<CaseDocument> docs = ctx.matchingDocuments(docType);
        if (docs.isEmpty()) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), docType,
                    "Required supporting document (" + docType + ") is missing from case evidence.");
        }
        if (RuleSupportHelper.hasAnyUnreadable(docs)) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.UNVERIFIABLE,
                    VerificationLabel.NEEDS_REVIEW,
                    "Uploaded document (" + docType + ") is marked CORRUPTED_OR_UNREADABLE; please re-upload.",
                    Map.of("docType", docType), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        // Check if document carries an expiry date that has already lapsed
        for (CaseDocument cd : docs) {
            LocalDate exp = RuleSupportHelper.resolveExpiry(cd, ctx);
            if (exp != null && exp.isBefore(ctx.evaluationDate())) {
                return new RuleEvaluationOutcome(
                        getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                        VerificationLabel.MANUAL_VERIFICATION,
                        "Linked document (" + docType + ") expired on " + exp + " before evaluation date " + ctx.evaluationDate() + ".",
                        Map.of("expiryDate", exp.toString(), "evaluationDate", ctx.evaluationDate().toString()),
                        RuleSupportHelper.toEvidenceRefs(docs), true);
            }
        }

        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                "Required document (" + docType + ") is present and readable in case evidence.",
                Map.of("matchedCount", docs.size(), "docType", docType),
                RuleSupportHelper.toEvidenceRefs(docs), false);
    }
}
