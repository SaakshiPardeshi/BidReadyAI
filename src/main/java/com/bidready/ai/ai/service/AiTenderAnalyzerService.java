package com.bidready.ai.ai.service;

import com.bidready.ai.ai.dto.AiExtractionDtos.AiExtractedRequirementItem;
import com.bidready.ai.ai.dto.AiExtractionDtos.AiTenderAnalysisResponse;
import com.bidready.ai.ai.prompt.AiPromptTemplates;
import com.bidready.ai.ai.rag.RagVectorIngestionService;
import com.bidready.ai.ai.validator.AiOutputValidator;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ProcessingStatus;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.tender.domain.ExtractionSource;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.Tender;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderStatus;
import com.bidready.ai.tender.domain.TenderVersion;
import com.bidready.ai.tender.repository.TenderRepository;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.tender.repository.TenderVersionRepository;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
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
 * Analyzes uploaded tender PDFs using Spring AI structured outputs (when live API key is set)
 * or grounded deterministic fallback, validates against hallucinations, saves PENDING_REVIEW
 * requirements, and indexes page chunks into pgvector.
 */
@Service
public class AiTenderAnalyzerService {

    private static final Logger log = LoggerFactory.getLogger(AiTenderAnalyzerService.class);

    private final TenderRepository tenderRepository;
    private final TenderVersionRepository tenderVersionRepository;
    private final TenderRequirementRepository requirementRepository;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository documentVersionRepository;
    private final DocumentProcessingService processingService;
    private final ChatClient.Builder chatClientBuilder;
    private final DeterministicFallbackExtractor fallbackExtractor;
    private final AiOutputValidator outputValidator;
    private final RagVectorIngestionService ragIngestionService;
    private final String apiKey;

    public AiTenderAnalyzerService(
            TenderRepository tenderRepository,
            TenderVersionRepository tenderVersionRepository,
            TenderRequirementRepository requirementRepository,
            DocumentRepository documentRepository,
            DocumentVersionRepository documentVersionRepository,
            DocumentProcessingService processingService,
            ChatClient.Builder chatClientBuilder,
            DeterministicFallbackExtractor fallbackExtractor,
            AiOutputValidator outputValidator,
            RagVectorIngestionService ragIngestionService,
            @Value("${spring.ai.openai.api-key:placeholder-not-configured}") String apiKey) {
        this.tenderRepository = tenderRepository;
        this.tenderVersionRepository = tenderVersionRepository;
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
        this.documentVersionRepository = documentVersionRepository;
        this.processingService = processingService;
        this.chatClientBuilder = chatClientBuilder;
        this.fallbackExtractor = fallbackExtractor;
        this.outputValidator = outputValidator;
        this.ragIngestionService = ragIngestionService;
        this.apiKey = apiKey;
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public TenderAnalysisSummary analyzeTenderWithDocument(UUID tenderId, UUID documentId) {
        Tender tender = tenderRepository.findWithOrgById(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender not found: " + tenderId));
        TenderVersion activeVersion = tenderVersionRepository.findByTenderIdAndActiveTrue(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("No active tender version found."));
        Document doc = documentRepository.findWithOrgById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));

        DocumentVersion docVer = documentVersionRepository
                .findByDocumentIdAndVersionNumber(documentId, doc.getCurrentVersion())
                .orElseThrow(() -> new ResourceNotFoundException("Latest document version not found."));

        if (docVer.getProcessingStatus() == ProcessingStatus.UPLOADED) {
            processingService.extractForDocument(documentId, docVer.getVersionNumber());
            docVer = documentVersionRepository.findById(docVer.getId()).orElseThrow();
        }
        if (docVer.getProcessingStatus() == ProcessingStatus.CORRUPTED_OR_UNREADABLE
                || docVer.getExtractedFullText() == null || docVer.getExtractedFullText().isBlank()) {
            throw new BusinessConflictException("Document text could not be extracted; cannot analyze tender.");
        }

        activeVersion.setSourceDocumentId(documentId);
        tenderVersionRepository.save(activeVersion);

        String fullText = docVer.getExtractedFullText();
        AiTenderAnalysisResponse rawResponse = invokeExtractionModel(fullText);
        var validated = outputValidator.validateTenderRequirements(rawResponse, fullText);

        List<RequirementDto> savedDtos = new ArrayList<>();
        int index = 1;
        for (AiExtractedRequirementItem item : validated.accepted()) {
            String code = ensureUniqueCode(activeVersion.getId(), item.requirementCode(), index++);
            TenderRequirement saved = requirementRepository.save(new TenderRequirement(
                    activeVersion,
                    code,
                    item.title(),
                    item.description(),
                    item.originalClause(),
                    item.clauseReference(),
                    item.pageNumber(),
                    item.category() != null ? item.category() : RequirementCategory.OTHER,
                    item.criticality() != null ? item.criticality() : RequirementCriticality.MANDATORY,
                    item.ruleCode(),
                    item.thresholdNumeric(),
                    item.thresholdUnit(),
                    item.requiredDocType(),
                    ExtractionSource.AI_EXTRACTED,
                    BigDecimal.valueOf(item.confidence() != null ? item.confidence() : 0.75),
                    RequirementReviewStatus.PENDING_REVIEW
            ));
            savedDtos.add(toDto(saved));
        }

        int indexedChunks = ragIngestionService.indexDocumentVersion(
                doc.getOrganization().getId(),
                doc.getId(),
                docVer.getId(),
                doc.getTitle(),
                doc.getOwnerScope().name(),
                tender.getId(),
                fullText);

        tender.setStatus(TenderStatus.REQUIREMENTS_REVIEW);
        tenderRepository.save(tender);

        List<String> allWarnings = new ArrayList<>();
        if (rawResponse.warnings() != null) {
            allWarnings.addAll(rawResponse.warnings());
        }
        allWarnings.addAll(validated.warnings());

        return new TenderAnalysisSummary(
                tenderId,
                activeVersion.getId(),
                savedDtos.size(),
                indexedChunks,
                isLiveAiConfigured() ? "SPRING_AI_LLM" : "DETERMINISTIC_FALLBACK",
                savedDtos,
                allWarnings
        );
    }

    private AiTenderAnalysisResponse invokeExtractionModel(String fullText) {
        if (!isLiveAiConfigured()) {
            return fallbackExtractor.extractTenderRequirements(fullText);
        }
        try {
            ChatClient client = chatClientBuilder.build();
            AiTenderAnalysisResponse response = client.prompt()
                    .system(AiPromptTemplates.TENDER_REQUIREMENT_EXTRACTION_SYSTEM)
                    .user("Extract structured compliance requirements from this tender text:\n\n" + fullText)
                    .call()
                    .entity(AiTenderAnalysisResponse.class);
            if (response != null) {
                return response;
            }
        } catch (Exception ex) {
            log.warn("Live Spring AI tender analysis failed ({}); using deterministic grounded fallback.", ex.getMessage());
        }
        return fallbackExtractor.extractTenderRequirements(fullText);
    }

    private boolean isLiveAiConfigured() {
        return apiKey != null && !apiKey.isBlank()
                && !apiKey.startsWith("placeholder") && !apiKey.startsWith("replace-with");
    }

    private String ensureUniqueCode(UUID versionId, String candidateCode, int index) {
        String code = candidateCode;
        int attempt = index;
        while (requirementRepository.existsByTenderVersionIdAndRequirementCodeIgnoreCase(versionId, code)) {
            code = candidateCode + "-" + attempt++;
        }
        return code;
    }

    private RequirementDto toDto(TenderRequirement r) {
        return new RequirementDto(
                r.getId(), r.getTenderVersion().getId(), r.getRequirementCode(), r.getTitle(),
                r.getDescription(), r.getOriginalClause(), r.getClauseReference(), r.getPageNumber(),
                r.getCategory(), r.getCriticality(), r.getRuleCode(), r.getThresholdNumeric(),
                r.getThresholdUnit(), r.getRequiredDocType(), r.getExtractionSource(),
                r.getExtractionConfidence(), r.getReviewStatus());
    }

    public record TenderAnalysisSummary(
            UUID tenderId,
            UUID tenderVersionId,
            int extractedCount,
            int ragChunksIndexed,
            String extractionMode,
            List<RequirementDto> requirements,
            List<String> warnings
    ) {
    }
}
