package com.bidready.ai.compliance.rules;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.compliance.engine.RuleEvaluationContext;
import com.bidready.ai.compliance.engine.RuleEvaluationOutcome;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.verification.domain.CaseDocument;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared deterministic helpers for compliance rules to avoid duplicated evidence/parsing code.
 */
final class RuleSupportHelper {

    private RuleSupportHelper() {
    }

    static List<Map<String, Object>> toEvidenceRefs(List<CaseDocument> docs) {
        return docs.stream().map(cd -> {
            DocumentVersion dv = cd.getDocumentVersion();
            Map<String, Object> ref = new LinkedHashMap<>();
            ref.put("documentId", dv.getDocument().getId().toString());
            ref.put("documentVersionId", dv.getId().toString());
            ref.put("documentType", dv.getDocument().getDocumentType());
            ref.put("title", dv.getDocument().getTitle());
            ref.put("versionNumber", dv.getVersionNumber());
            ref.put("reuseCheckStatus", cd.getReuseCheckStatus().name());
            return ref;
        }).toList();
    }

    static boolean hasAnyUnreadable(List<CaseDocument> docs) {
        return docs.stream().anyMatch(cd ->
                cd.getDocumentVersion().getProcessingStatus() == ProcessingStatus.CORRUPTED_OR_UNREADABLE);
    }

    static LocalDate resolveExpiry(CaseDocument cd, RuleEvaluationContext ctx) {
        if (cd.getDocumentVersion().getExpiryDate() != null) {
            return cd.getDocumentVersion().getExpiryDate();
        }
        return ctx.findFieldInDocuments(List.of(cd), "EXPIRY_DATE")
                .map(f -> {
                    try {
                        return LocalDate.parse(f.getNormalizedValue());
                    } catch (Exception ex) {
                        return null;
                    }
                })
                .orElse(null);
    }

    static BigDecimal parseDecimalOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static RuleEvaluationOutcome missingEvidence(String ruleCode, String ruleVersion, String docType, String reason) {
        return new RuleEvaluationOutcome(
                ruleCode, ruleVersion, ComplianceStatus.MISSING_EVIDENCE,
                VerificationLabel.MANUAL_VERIFICATION, reason,
                Map.of("requiredDocType", docType != null ? docType : "UNSPECIFIED"),
                List.of(), true);
    }
}
