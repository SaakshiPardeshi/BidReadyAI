package com.bidready.ai.compliance.engine;

import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.bidder.domain.BidderFinancial;
import com.bidready.ai.bidder.domain.BidderProfile;
import com.bidready.ai.bidder.domain.BidderRegistration;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderVersion;
import com.bidready.ai.verification.domain.CaseDocument;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable evaluation context passed to deterministic Java ComplianceRule implementations.
 */
public record RuleEvaluationContext(
        TenderVersion tenderVersion,
        TenderRequirement requirement,
        Bidder bidder,
        BidderProfile bidderProfile,
        List<BidderRegistration> registrations,
        List<BidderFinancial> financials,
        List<CaseDocument> linkedDocuments,
        Map<UUID, List<ExtractedDocumentField>> fieldsByDocVersionId,
        LocalDate evaluationDate
) {
    public List<CaseDocument> matchingDocuments(String requiredDocType) {
        if (requiredDocType == null || requiredDocType.isBlank()) {
            return List.of();
        }
        String norm = requiredDocType.trim().toUpperCase();
        return linkedDocuments.stream()
                .filter(cd -> cd.getDocumentVersion().getDocument().getDocumentType().equalsIgnoreCase(norm))
                .toList();
    }

    public Optional<ExtractedDocumentField> findFieldInDocuments(List<CaseDocument> docs, String fieldKey) {
        for (CaseDocument cd : docs) {
            List<ExtractedDocumentField> fields = fieldsByDocVersionId.getOrDefault(cd.getDocumentVersion().getId(), List.of());
            for (ExtractedDocumentField f : fields) {
                if (f.getFieldKey().equalsIgnoreCase(fieldKey)) {
                    return Optional.of(f);
                }
            }
        }
        return Optional.empty();
    }

    public Optional<ExtractedDocumentField> findAnyField(String fieldKey) {
        return findFieldInDocuments(linkedDocuments, fieldKey);
    }

    public List<DocumentVersion> docVersions(List<CaseDocument> docs) {
        return docs.stream().map(CaseDocument::getDocumentVersion).toList();
    }
}
