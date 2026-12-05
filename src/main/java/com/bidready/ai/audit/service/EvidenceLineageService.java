package com.bidready.ai.audit.service;

import com.bidready.ai.audit.domain.EvidenceLineageLink;
import com.bidready.ai.audit.repository.EvidenceLineageLinkRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Maintains and queries end-to-end Evidence Lineage chains:
 * Tender Clause -> Requirement -> Compliance Rule Result -> Document Version -> Extracted Field -> Source Label.
 */
@Service
public class EvidenceLineageService {

    private final EvidenceLineageLinkRepository lineageRepository;
    private final VerificationCaseRepository caseRepository;
    private final AccessGuardService accessGuard;

    public EvidenceLineageService(
            EvidenceLineageLinkRepository lineageRepository,
            VerificationCaseRepository caseRepository,
            AccessGuardService accessGuard) {
        this.lineageRepository = lineageRepository;
        this.caseRepository = caseRepository;
        this.accessGuard = accessGuard;
    }

    @Transactional
    public void resetCaseLineage(UUID caseId) {
        lineageRepository.deleteByVerificationCaseId(caseId);
        lineageRepository.flush();
    }

    @Transactional
    public void recordForResult(
            VerificationCase vCase,
            VerificationResult result,
            List<CaseDocument> matchedDocs,
            Map<UUID, List<ExtractedDocumentField>> fieldsMap) {
        String sourceLabel = result.getVerificationLabel().name();
        if (matchedDocs == null || matchedDocs.isEmpty()) {
            lineageRepository.save(new EvidenceLineageLink(
                    vCase,
                    result.getRequirement(),
                    result,
                    null,
                    null,
                    sourceLabel,
                    result.getRuleCode(),
                    "Rule outcome [" + result.getStatus() + "]: " + result.getExplanation()
            ));
            return;
        }

        for (CaseDocument cd : matchedDocs) {
            DocumentVersion dv = cd.getDocumentVersion();
            List<ExtractedDocumentField> fields = fieldsMap.getOrDefault(dv.getId(), List.of());
            if (fields.isEmpty()) {
                lineageRepository.save(new EvidenceLineageLink(
                        vCase,
                        result.getRequirement(),
                        result,
                        dv,
                        null,
                        sourceLabel,
                        result.getRuleCode(),
                        "Document v" + dv.getVersionNumber() + " (" + dv.getOriginalFilename() + ") -> " + result.getStatus()
                ));
            } else {
                for (ExtractedDocumentField field : fields) {
                    lineageRepository.save(new EvidenceLineageLink(
                            vCase,
                            result.getRequirement(),
                            result,
                            dv,
                            field,
                            sourceLabel,
                            result.getRuleCode(),
                            "Field " + field.getFieldKey() + "=" + field.getNormalizedValue()
                                    + (field.getPageNumber() != null ? " [Page " + field.getPageNumber() + "]" : "")
                    ));
                }
            }
        }
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<EvidenceLineageDto> getLineageForCase(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        return lineageRepository.findByVerificationCaseIdOrderByCreatedAtDesc(caseId).stream()
                .map(l -> new EvidenceLineageDto(
                        l.getId(),
                        l.getRequirement() != null ? l.getRequirement().getRequirementCode() : "-",
                        l.getRequirement() != null ? l.getRequirement().getTitle() : "-",
                        l.getRequirement() != null ? l.getRequirement().getClauseReference() : null,
                        l.getRequirement() != null ? l.getRequirement().getOriginalClause() : null,
                        l.getRuleCode(),
                        l.getVerificationResult() != null ? l.getVerificationResult().getRuleVersion() : null,
                        l.getVerificationResult() != null ? l.getVerificationResult().getStatus().name() : null,
                        l.getDocumentVersion() != null ? l.getDocumentVersion().getDocument().getDocumentType() : null,
                        l.getDocumentVersion() != null ? l.getDocumentVersion().getDocument().getTitle() : null,
                        l.getDocumentVersion() != null ? l.getDocumentVersion().getVersionNumber() : null,
                        l.getDocumentVersion() != null ? l.getDocumentVersion().getSha256Hash() : null,
                        l.getExtractedField() != null ? l.getExtractedField().getFieldKey() : null,
                        l.getExtractedField() != null ? l.getExtractedField().getFieldValue() : null,
                        l.getExtractedField() != null ? l.getExtractedField().getPageNumber() : null,
                        l.getSourceLabel(),
                        l.getSummaryNote(),
                        l.getCreatedAt()
                )).toList();
    }

    public record EvidenceLineageDto(
            UUID id,
            String requirementCode,
            String requirementTitle,
            String clauseReference,
            String originalClause,
            String ruleCode,
            String ruleVersion,
            String resultStatus,
            String documentType,
            String documentTitle,
            Integer documentVersionNumber,
            String documentSha256,
            String extractedFieldKey,
            String extractedFieldValue,
            Integer pageNumber,
            String sourceLabel,
            String summaryNote,
            Instant createdAt
    ) {
    }
}
