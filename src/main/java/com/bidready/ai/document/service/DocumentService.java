package com.bidready.ai.document.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.processing.FileSecurityValidator;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import com.bidready.ai.document.repository.ExtractedDocumentFieldRepository;
import com.bidready.ai.document.storage.SecureLocalVaultStorageService;
import com.bidready.ai.document.web.DocumentDtos.DocumentDetailDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentSummaryDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentVersionDto;
import com.bidready.ai.document.web.DocumentDtos.DownloadPayload;
import com.bidready.ai.document.web.DocumentDtos.ExtractedFieldDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages secure vault uploads, immutable document versioning, metadata, and access-controlled downloads.
 */
@Service
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final ExtractedDocumentFieldRepository fieldRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final FileSecurityValidator fileValidator;
    private final SecureLocalVaultStorageService storageService;
    private final AccessGuardService accessGuard;
    private final AuditEventService auditEventService;

    public DocumentService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            ExtractedDocumentFieldRepository fieldRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            FileSecurityValidator fileValidator,
            SecureLocalVaultStorageService storageService,
            AccessGuardService accessGuard,
            AuditEventService auditEventService) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.fieldRepository = fieldRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.fileValidator = fileValidator;
        this.storageService = storageService;
        this.accessGuard = accessGuard;
        this.auditEventService = auditEventService;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public Page<DocumentSummaryDto> searchDocuments(String docType, String search, Pageable pageable) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        UUID orgScope = accessGuard.isPrivilegedEvaluatorOrAdmin(principal)
                ? null
                : principal.getOrganizationId();
        String normType = (docType == null || docType.isBlank()) ? null : docType.trim().toUpperCase();
        return documentRepository.searchDocuments(orgScope, normType, search, pageable).map(this::toSummary);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public DocumentDetailDto getDocumentDetail(UUID documentId) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());
        List<DocumentVersionDto> versions = versionRepository.findByDocumentIdOrderByVersionNumberDesc(documentId).stream()
                .map(this::toVersionDto)
                .toList();
        return new DocumentDetailDto(
                doc.getId(),
                doc.getOrganization().getId(),
                doc.getOrganization().getName(),
                doc.getOwnerScope(),
                doc.getDocumentType(),
                doc.getTitle(),
                doc.getCurrentVersion(),
                doc.getCreatedAt(),
                versions
        );
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','BIDDER')")
    @Transactional
    public DocumentDetailDto uploadNewDocument(
            String documentType,
            String title,
            OwnerScope ownerScope,
            String originalFilename,
            byte[] content,
            LocalDate issueDate,
            LocalDate expiryDate,
            String financialYear) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        OwnerScope resolvedScope = ownerScope != null ? ownerScope : OwnerScope.BIDDER_VAULT;
        if (resolvedScope == OwnerScope.TENDER_DOC
                && !(principal.hasRole(RoleName.PROCUREMENT_OFFICER) || principal.hasRole(RoleName.SYSTEM_ADMIN))) {
            throw new AccessDeniedException("Only Procurement Officers or Admins can upload TENDER_DOC artifacts.");
        }

        var validated = fileValidator.validate(originalFilename, content);
        Organization org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found."));
        User uploader = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Document doc = documentRepository.save(new Document(org, resolvedScope, documentType, title, uploader));
        var stored = storageService.store(org.getId(), doc.getId(), 1, content);

        versionRepository.save(new DocumentVersion(
                doc,
                1,
                validated.sanitizedFilename(),
                stored.storageKey(),
                validated.detectedMimeType(),
                stored.sizeBytes(),
                stored.sha256Hex(),
                issueDate,
                expiryDate,
                financialYear,
                uploader));

        auditEventService.record("DOCUMENT_UPLOADED", "Document", doc.getId(), null,
                null, Map.of("documentType", doc.getDocumentType(), "version", 1, "sha256", stored.sha256Hex()),
                "Secure vault upload v1", null, doc.getId());

        return getDocumentDetail(doc.getId());
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','BIDDER')")
    @Transactional
    public DocumentVersionDto uploadNewVersion(
            UUID documentId,
            String originalFilename,
            byte[] content,
            LocalDate issueDate,
            LocalDate expiryDate,
            String financialYear) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        if (!principal.hasRole(RoleName.SYSTEM_ADMIN)
                && !doc.getOrganization().getId().equals(principal.getOrganizationId())) {
            throw new AccessDeniedException("Cannot upload version to another organization's document.");
        }

        var validated = fileValidator.validate(originalFilename, content);
        User uploader = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        int nextVer = doc.getCurrentVersion() + 1;
        doc.setCurrentVersion(nextVer);
        documentRepository.save(doc);

        var stored = storageService.store(doc.getOrganization().getId(), doc.getId(), nextVer, content);
        DocumentVersion created = versionRepository.save(new DocumentVersion(
                doc,
                nextVer,
                validated.sanitizedFilename(),
                stored.storageKey(),
                validated.detectedMimeType(),
                stored.sizeBytes(),
                stored.sha256Hex(),
                issueDate,
                expiryDate,
                financialYear,
                uploader));
        auditEventService.record("DOCUMENT_VERSION_UPLOADED", "DocumentVersion", created.getId(), null,
                Map.of("version", nextVer - 1), Map.of("version", nextVer, "sha256", stored.sha256Hex()),
                "Uploaded new immutable document version v" + nextVer, null, doc.getId());
        return toVersionDto(created);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public DownloadPayload downloadVersion(UUID documentId, Integer versionNumber) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());

        int targetVer = versionNumber != null ? versionNumber : doc.getCurrentVersion();
        DocumentVersion dv = versionRepository.findByDocumentIdAndVersionNumber(documentId, targetVer)
                .orElseThrow(() -> new ResourceNotFoundException("Version " + targetVer + " not found for document " + documentId));
        byte[] bytes = storageService.read(dv.getStorageKey());
        return new DownloadPayload(dv.getOriginalFilename(), dv.getMimeType(), bytes);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<ExtractedFieldDto> getExtractedFields(UUID documentId, Integer versionNumber) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());

        int targetVer = versionNumber != null ? versionNumber : doc.getCurrentVersion();
        DocumentVersion dv = versionRepository.findByDocumentIdAndVersionNumber(documentId, targetVer)
                .orElseThrow(() -> new ResourceNotFoundException("Version " + targetVer + " not found."));
        return fieldRepository.findByDocumentVersionIdOrderByFieldKeyAsc(dv.getId()).stream()
                .map(f -> new ExtractedFieldDto(
                        f.getId(), f.getFieldKey(), f.getFieldValue(), f.getNormalizedValue(),
                        f.getPageNumber(), f.getSourceSnippet(), f.getExtractionMethod(),
                        f.getConfidence(), f.getVerificationStatus(), f.getExtractedAt()))
                .toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','BIDDER')")
    @Transactional
    public void archiveDocument(UUID documentId) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        if (!principal.hasRole(RoleName.SYSTEM_ADMIN)
                && !doc.getOrganization().getId().equals(principal.getOrganizationId())) {
            throw new AccessDeniedException("Cannot archive another organization's document.");
        }
        doc.setArchived(true);
        documentRepository.save(doc);
    }

    private DocumentSummaryDto toSummary(Document d) {
        return new DocumentSummaryDto(
                d.getId(),
                d.getOrganization().getId(),
                d.getOrganization().getName(),
                d.getOwnerScope(),
                d.getDocumentType(),
                d.getTitle(),
                d.getCurrentVersion(),
                d.getCreatedAt(),
                d.getUpdatedAt()
        );
    }

    private DocumentVersionDto toVersionDto(DocumentVersion v) {
        return new DocumentVersionDto(
                v.getId(),
                v.getVersionNumber(),
                v.getOriginalFilename(),
                v.getMimeType(),
                v.getFileSizeBytes(),
                v.getSha256Hash(),
                v.getPageCount(),
                v.getExtractionMethod(),
                v.getOcrConfidence(),
                v.getProcessingStatus(),
                v.getIssueDate(),
                v.getExpiryDate(),
                v.getFinancialYear(),
                v.getCreatedAt()
        );
    }
}
