package com.bidready.ai.ai.service;

import com.bidready.ai.ai.dto.AiExtractionDtos.AiDocumentExtractionResponse;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedFieldItem;
import com.bidready.ai.ai.prompt.AiPromptTemplates;
import com.bidready.ai.ai.rag.RagVectorIngestionService;
import com.bidready.ai.ai.validator.AiOutputValidator;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.document.domain.FieldExtractionMethod;
import com.bidready.ai.document.domain.FieldVerificationStatus;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import com.bidready.ai.document.repository.ExtractedDocumentFieldRepository;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.document.web.DocumentDtos.ExtractedFieldDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Extracts structured factual fields from bidder documents using Spring AI or grounded regex fallback,
 * persists provenance-tracked ExtractedDocumentField rows, and indexes RAG chunks.
 */
@Service
public class AiDocumentExtractorService {

    private static final Logger log = LoggerFactory.getLogger(AiDocumentExtractorService.class);

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final ExtractedDocumentFieldRepository fieldRepository;
    private final DocumentProcessingService processingService;
    private final ChatClient.Builder chatClientBuilder;
    private final DeterministicFallbackExtractor fallbackExtractor;
    private final AiOutputValidator outputValidator;
    private final RagVectorIngestionService ragIngestionService;
    private final AccessGuardService accessGuard;
    private final String apiKey;

    public AiDocumentExtractorService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            ExtractedDocumentFieldRepository fieldRepository,
            DocumentProcessingService processingService,
            ChatClient.Builder chatClientBuilder,
            DeterministicFallbackExtractor fallbackExtractor,
            AiOutputValidator outputValidator,
            RagVectorIngestionService ragIngestionService,
            AccessGuardService accessGuard,
            @Value("${spring.ai.openai.api-key:placeholder-not-configured}") String apiKey) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.fieldRepository = fieldRepository;
        this.processingService = processingService;
        this.chatClientBuilder = chatClientBuilder;
        this.fallbackExtractor = fallbackExtractor;
        this.outputValidator = outputValidator;
        this.ragIngestionService = ragIngestionService;
        this.accessGuard = accessGuard;
        this.apiKey = apiKey;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public DocumentFieldExtractionSummary extractFields(UUID documentId, Integer versionNumber) {
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        accessGuard.assertCanAccessOrganization(doc.getOrganization().getId());

        int targetVer = versionNumber != null ? versionNumber : doc.getCurrentVersion();
        DocumentVersion dv = versionRepository.findByDocumentIdAndVersionNumber(documentId, targetVer)
                .orElseThrow(() -> new ResourceNotFoundException("Document version not found."));

        if (dv.getProcessingStatus() == ProcessingStatus.UPLOADED) {
            processingService.extractForDocument(documentId, targetVer);
            dv = versionRepository.findById(dv.getId()).orElseThrow();
        }
        if (dv.getProcessingStatus() == ProcessingStatus.CORRUPTED_OR_UNREADABLE
                || dv.getExtractedFullText() == null || dv.getExtractedFullText().isBlank()) {
            throw new BusinessConflictException("Document text is unavailable or unreadable for field extraction.");
        }

        String text = dv.getExtractedFullText();
        boolean usedLiveAi = isLiveAiConfigured();
        AiDocumentExtractionResponse raw = usedLiveAi
                ? invokeLiveModel(text)
                : fallbackExtractor.extractDocumentFields(text);

        var validated = outputValidator.validateDocumentFields(raw, text);
        FieldExtractionMethod method = usedLiveAi
                ? FieldExtractionMethod.AI_STRUCTURED
                : FieldExtractionMethod.REGEX_DETERMINISTIC;

        // Replace prior unverified extracted fields on re-extraction
        List<ExtractedDocumentField> existing = fieldRepository.findByDocumentVersionIdOrderByFieldKeyAsc(dv.getId());
        if (!existing.isEmpty()) {
            fieldRepository.deleteAll(existing);
        }

        List<ExtractedFieldDto> savedDtos = new ArrayList<>();
        for (AiExtractedFieldItem item : validated.accepted()) {
            ExtractedDocumentField saved = fieldRepository.save(new ExtractedDocumentField(
                    dv,
                    item.fieldKey(),
                    item.fieldValue(),
                    item.normalizedValue(),
                    item.pageNumber(),
                    item.sourceSnippet(),
                    method,
                    BigDecimal.valueOf(item.confidence() != null ? item.confidence() : 0.75)
            ));
            savedDtos.add(toDto(saved));
        }

        dv.setProcessingStatus(ProcessingStatus.FIELDS_EXTRACTED);
        versionRepository.save(dv);

        int chunks = ragIngestionService.indexDocumentVersion(
                doc.getOrganization().getId(),
                doc.getId(),
                dv.getId(),
                doc.getTitle(),
                doc.getOwnerScope().name(),
                null,
                text);

        return new DocumentFieldExtractionSummary(documentId, dv.getId(), method, chunks, savedDtos, validated.warnings());
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST')")
    @Transactional
    public ExtractedFieldDto verifyField(UUID fieldId, String correctedValue, boolean confirmed, String normalizedValue) {
        ExtractedDocumentField field = fieldRepository.findById(fieldId)
                .orElseThrow(() -> new ResourceNotFoundException("Extracted field not found: " + fieldId));
        if (correctedValue != null && !correctedValue.isBlank()
                && !correctedValue.trim().equals(field.getFieldValue())) {
            field.setFieldValue(correctedValue.trim());
            field.setNormalizedValue(normalizedValue != null && !normalizedValue.isBlank()
                    ? normalizedValue.trim().toUpperCase()
                    : correctedValue.trim().toUpperCase());
            field.setVerificationStatus(FieldVerificationStatus.HUMAN_CORRECTED);
        } else {
            field.setVerificationStatus(confirmed
                    ? FieldVerificationStatus.HUMAN_CONFIRMED
                    : FieldVerificationStatus.DISPUTED);
        }
        return toDto(fieldRepository.save(field));
    }

    private AiDocumentExtractionResponse invokeLiveModel(String text) {
        try {
            ChatClient client = chatClientBuilder.build();
            AiDocumentExtractionResponse res = client.prompt()
                    .system(AiPromptTemplates.DOCUMENT_FIELD_EXTRACTION_SYSTEM)
                    .user("Extract structured fields from this document text:\n\n" + text)
                    .call()
                    .entity(AiDocumentExtractionResponse.class);
            if (res != null) {
                return res;
            }
        } catch (Exception ex) {
            log.warn("Live Spring AI field extraction failed ({}); falling back to deterministic extractor.", ex.getMessage());
        }
        return fallbackExtractor.extractDocumentFields(text);
    }

    private boolean isLiveAiConfigured() {
        return apiKey != null && !apiKey.isBlank()
                && !apiKey.startsWith("placeholder") && !apiKey.startsWith("replace-with");
    }

    private ExtractedFieldDto toDto(ExtractedDocumentField f) {
        return new ExtractedFieldDto(
                f.getId(), f.getFieldKey(), f.getFieldValue(), f.getNormalizedValue(),
                f.getPageNumber(), f.getSourceSnippet(), f.getExtractionMethod(),
                f.getConfidence(), f.getVerificationStatus(), f.getExtractedAt());
    }

    public record DocumentFieldExtractionSummary(
            UUID documentId,
            UUID documentVersionId,
            FieldExtractionMethod extractionMethod,
            int ragChunksIndexed,
            List<ExtractedFieldDto> fields,
            List<String> warnings
    ) {
    }
}
