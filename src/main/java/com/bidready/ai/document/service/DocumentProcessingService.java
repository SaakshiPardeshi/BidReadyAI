package com.bidready.ai.document.service;

import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.DocumentProcessingException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.document.processing.DocumentTextExtractionResult;
import com.bidready.ai.document.processing.PdfAndImageTextExtractor;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import com.bidready.ai.document.storage.SecureLocalVaultStorageService;
import com.bidready.ai.document.web.DocumentDtos.DocumentTextDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Orchestrates PDFBox + Tess4J OCR extraction and updates DocumentVersion metadata safely.
 */
@Service
public class DocumentProcessingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessingService.class);

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final SecureLocalVaultStorageService storageService;
    private final PdfAndImageTextExtractor textExtractor;
    private final AccessGuardService accessGuard;

    public DocumentProcessingService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            SecureLocalVaultStorageService storageService,
            PdfAndImageTextExtractor textExtractor,
            AccessGuardService accessGuard) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.storageService = storageService;
        this.textExtractor = textExtractor;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public DocumentTextDto extractForDocument(UUID documentId, Integer versionNumber) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());

        int targetVer = versionNumber != null ? versionNumber : doc.getCurrentVersion();
        DocumentVersion dv = versionRepository.findByDocumentIdAndVersionNumber(documentId, targetVer)
                .orElseThrow(() -> new ResourceNotFoundException("Version " + targetVer + " not found."));
        return runExtractionInternal(dv);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public DocumentTextDto getExtractedText(UUID documentId, Integer versionNumber) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());

        int targetVer = versionNumber != null ? versionNumber : doc.getCurrentVersion();
        DocumentVersion dv = versionRepository.findByDocumentIdAndVersionNumber(documentId, targetVer)
                .orElseThrow(() -> new ResourceNotFoundException("Version " + targetVer + " not found."));
        return toTextDto(dv);
    }

    @Async
    @Transactional
    public void extractAsync(UUID documentVersionId) {
        versionRepository.findById(documentVersionId).ifPresent(this::runExtractionInternal);
    }

    private DocumentTextDto runExtractionInternal(DocumentVersion dv) {
        byte[] bytes = storageService.read(dv.getStorageKey());
        try {
            DocumentTextExtractionResult result = textExtractor.extract(bytes, dv.getMimeType());
            dv.setPageCount(result.pageCount());
            dv.setExtractionMethod(result.overallMethod());
            dv.setOcrConfidence(BigDecimal.valueOf(result.averageConfidence()));
            dv.setExtractedFullText(result.combinedFormattedText());
            dv.setProcessingStatus(ProcessingStatus.TEXT_EXTRACTED);
            return toTextDto(versionRepository.save(dv));
        } catch (DocumentProcessingException ex) {
            log.warn("Document version {} failed extraction: {}", dv.getId(), ex.getMessage());
            dv.setExtractionMethod(ExtractionMethod.FAILED);
            dv.setOcrConfidence(BigDecimal.ZERO);
            dv.setProcessingStatus(ProcessingStatus.CORRUPTED_OR_UNREADABLE);
            dv.setExtractedFullText("[EXTRACTION_FAILED] " + ex.getMessage());
            return toTextDto(versionRepository.save(dv));
        }
    }

    private DocumentTextDto toTextDto(DocumentVersion dv) {
        return new DocumentTextDto(
                dv.getId(),
                dv.getVersionNumber(),
                dv.getPageCount(),
                dv.getExtractionMethod(),
                dv.getOcrConfidence(),
                dv.getProcessingStatus(),
                dv.getExtractedFullText()
        );
    }
}
