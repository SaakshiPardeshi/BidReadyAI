package com.bidready.ai.compliance.rules;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.engine.ComplianceRule;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.engine.RuleEvaluationOutcome;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.CaseDocument;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class StatutoryIdFormatRule implements ComplianceRule {

    @Override
    public String getRuleCode() { return "RULE_STATUTORY_ID_FORMAT"; }

    @Override
    public String getRuleVersion() { return "1.1"; }

    @Override
    public boolean supports(TenderRequirement requirement) {
        return getRuleCode().equalsIgnoreCase(requirement.getRuleCode());
    }

    @Override
    public RuleEvaluationOutcome evaluate(RuleEvaluationContext ctx) {
        String docType = ctx.requirement().getRequiredDocType();
        List<CaseDocument> docs = ctx.matchingDocuments(docType);
        if (docs.isEmpty()) {
            return RuleSupportHelper.missingEvidence(getRuleCode(), getRuleVersion(), docType,
                    "Statutory document (" + docType + ") is missing from case evidence.");
        }

        String normalizedDoc = docType != null ? docType.toUpperCase() : "";
        String idValue;
        IndianStatutoryValidator.ValidationOutcome validation;

        if (normalizedDoc.contains("PAN")) {
            idValue = ctx.findFieldInDocuments(docs, "PAN")
                    .map(f -> f.getNormalizedValue())
                    .orElse(ctx.bidderProfile() != null ? ctx.bidderProfile().getPanNormalized() : null);
            validation = IndianStatutoryValidator.validatePan(idValue);
        } else if (normalizedDoc.contains("GST")) {
            idValue = ctx.findFieldInDocuments(docs, "GSTIN")
                    .map(f -> f.getNormalizedValue())
                    .orElse(ctx.bidderProfile() != null ? ctx.bidderProfile().getGstinNormalized() : null);
            validation = IndianStatutoryValidator.validateGstin(idValue);
        } else if (normalizedDoc.contains("UDYAM")) {
            idValue = ctx.findFieldInDocuments(docs, "UDYAM_NUMBER")
                    .map(f -> f.getNormalizedValue())
                    .orElse(ctx.bidderProfile() != null ? ctx.bidderProfile().getUdyamNumber() : null);
            validation = IndianStatutoryValidator.validateUdyam(idValue);
        } else {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW, "Statutory document uploaded; manual format check needed.",
                    Map.of("docType", normalizedDoc), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        if (idValue == null || idValue.isBlank()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.NEEDS_MANUAL_REVIEW,
                    VerificationLabel.NEEDS_REVIEW,
                    "Document (" + docType + ") uploaded, but statutory ID was not extracted yet.",
                    Map.of("docType", normalizedDoc), RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        Map<String, Object> details = new LinkedHashMap<>(validation.details());
        details.put("docType", normalizedDoc);

        if (!validation.valid()) {
            return new RuleEvaluationOutcome(
                    getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_NON_COMPLIANT,
                    VerificationLabel.MANUAL_VERIFICATION,
                    validation.message(),
                    details, RuleSupportHelper.toEvidenceRefs(docs), true);
        }

        return new RuleEvaluationOutcome(
                getRuleCode(), getRuleVersion(), ComplianceStatus.VERIFIED_COMPLIANT,
                VerificationLabel.MANUAL_VERIFICATION,
                validation.message(),
                details, RuleSupportHelper.toEvidenceRefs(docs), false);
    }
}
