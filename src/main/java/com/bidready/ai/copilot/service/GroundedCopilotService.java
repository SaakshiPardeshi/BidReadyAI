package com.bidready.ai.copilot.service;

import com.bidready.ai.ai.prompt.AiPromptTemplates;
import com.bidready.ai.ai.rag.RagVectorIngestionService;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.compliance.repository.VerificationResultRepository;
import com.bidready.ai.compliance.rules.ProcurementPolicyKnowledge;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.CrossDocumentCheck;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CaseDocumentRepository;
import com.bidready.ai.verification.repository.CrossDocumentCheckRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Evidence-Grounded Procurement Officer Copilot backed by PostgreSQL pgvector RAG
 * (when live embeddings/LLM are configured) and deterministic scoped text/evidence retrieval.
 * Never invents facts; returns INSUFFICIENT_EVIDENCE when evidence is absent.
 */
@Service
public class GroundedCopilotService {

    private static final Logger log = LoggerFactory.getLogger(GroundedCopilotService.class);
    private static final Pattern PAGE_BLOCK = Pattern.compile("\\[PAGE (\\d+)\\]\\s*([\\s\\S]*?)(?=\\[PAGE \\d+\\]|$)");

    private final VerificationCaseRepository caseRepository;
    private final VerificationResultRepository resultRepository;
    private final CrossDocumentCheckRepository crossDocRepository;
    private final CaseDocumentRepository caseDocumentRepository;
    private final TenderRequirementRepository requirementRepository;
    private final VectorStore vectorStore;
    private final RagVectorIngestionService ragIngestionService;
    private final ChatClient.Builder chatClientBuilder;
    private final AccessGuardService accessGuard;

    public GroundedCopilotService(
            VerificationCaseRepository caseRepository,
            VerificationResultRepository resultRepository,
            CrossDocumentCheckRepository crossDocRepository,
            CaseDocumentRepository caseDocumentRepository,
            TenderRequirementRepository requirementRepository,
            VectorStore vectorStore,
            RagVectorIngestionService ragIngestionService,
            ChatClient.Builder chatClientBuilder,
            AccessGuardService accessGuard) {
        this.caseRepository = caseRepository;
        this.resultRepository = resultRepository;
        this.crossDocRepository = crossDocRepository;
        this.caseDocumentRepository = caseDocumentRepository;
        this.requirementRepository = requirementRepository;
        this.vectorStore = vectorStore;
        this.ragIngestionService = ragIngestionService;
        this.chatClientBuilder = chatClientBuilder;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public CopilotAnswer askQuestion(UUID caseId, String question) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        if (question == null || question.isBlank()) {
            return new CopilotAnswer(
                    "INSUFFICIENT_EVIDENCE: Please provide a specific compliance or evidence question.",
                    "NONE", List.of(), true);
        }

        List<CaseDocument> linkedDocs = caseDocumentRepository.findByVerificationCaseId(caseId);
        List<TenderRequirement> reqs = requirementRepository
                .findByTenderVersionIdOrderByRequirementCodeAsc(vCase.getTenderVersion().getId());
        List<VerificationResult> results = resultRepository.findByVerificationCaseIdOrderByPriorityScoreDesc(caseId);
        List<CrossDocumentCheck> crossChecks = crossDocRepository.findByVerificationCaseIdOrderByCheckedAtDesc(caseId);

        List<String> citations = new ArrayList<>();
        StringBuilder contextBuilder = new StringBuilder();

        // 1. Try pgvector similarity search scoped strictly to this case's tender/documents
        if (ragIngestionService.isLiveEmbeddingConfigured()) {
            try {
                Set<String> allowedDocVersionIds = linkedDocs.stream()
                        .map(cd -> cd.getDocumentVersion().getId().toString())
                        .collect(Collectors.toSet());
                String tenderIdStr = vCase.getTenderVersion().getTender().getId().toString();

                List<Document> hits = vectorStore.similaritySearch(
                        SearchRequest.builder().query(question).topK(15).build());
                for (Document hit : hits) {
                    String docVerMeta = String.valueOf(hit.getMetadata().getOrDefault("documentVersionId", ""));
                    String tenderMeta = String.valueOf(hit.getMetadata().getOrDefault("tenderId", ""));
                    if (allowedDocVersionIds.contains(docVerMeta) || tenderIdStr.equals(tenderMeta)) {
                        String title = String.valueOf(hit.getMetadata().getOrDefault("documentTitle", "Document"));
                        String page = String.valueOf(hit.getMetadata().getOrDefault("pageNumber", "?"));
                        String ref = "[" + title + " | Page " + page + "]";
                        if (!citations.contains(ref)) {
                            citations.add(ref);
                        }
                        contextBuilder.append(ref).append(" [EXTRACTED]: ").append(hit.getText()).append("\n\n");
                    }
                }
            } catch (Exception ex) {
                log.warn("pgvector RAG search failed ({}); falling back to scoped lexical retrieval.", ex.getMessage());
            }
        }

        // 2. Always include scoped deterministic [VERIFIED] case facts & lexical page matches
        Set<String> queryTokens = tokenize(question);
        for (CaseDocument cd : linkedDocs) {
            DocumentVersion dv = cd.getDocumentVersion();
            if (dv.getExtractedFullText() == null) {
                continue;
            }
            Matcher m = PAGE_BLOCK.matcher(dv.getExtractedFullText());
            while (m.find()) {
                int pg = Integer.parseInt(m.group(1));
                String body = m.group(2).trim();
                if (matchesTokens(body, queryTokens)) {
                    String ref = "[" + dv.getDocument().getTitle() + " | Page " + pg + "]";
                    if (!citations.contains(ref)) {
                        citations.add(ref);
                    }
                    contextBuilder.append(ref).append(" [EXTRACTED]: ").append(truncate(body, 500)).append("\n");
                }
            }
        }

        for (TenderRequirement req : reqs) {
            if (matchesTokens(req.getTitle() + " " + req.getOriginalClause() + " " + req.getCategory(), queryTokens)) {
                String ref = "[Tender Clause " + (req.getClauseReference() != null ? req.getClauseReference() : req.getRequirementCode())
                        + " | Page " + (req.getPageNumber() != null ? req.getPageNumber() : 1) + "]";
                if (!citations.contains(ref)) {
                    citations.add(ref);
                }
                contextBuilder.append(ref).append(" [REQUIREMENT]: ")
                        .append(req.getRequirementCode()).append(" - ").append(req.getOriginalClause()).append("\n");
            }
        }

        for (VerificationResult r : results) {
            TenderRequirement req = r.getRequirement();
            if (matchesTokens(req.getRequirementCode() + " " + req.getTitle() + " " + r.getStatus() + " " + r.getExplanation(), queryTokens)) {
                String ref = "[Rule Result " + req.getRequirementCode() + "]";
                if (!citations.contains(ref)) {
                    citations.add(ref);
                }
                contextBuilder.append(ref).append(" [VERIFIED_RULE_STATUS=").append(r.getStatus()).append("]: ")
                        .append(r.getExplanation()).append("\n");
            }
        }

        for (CrossDocumentCheck c : crossChecks) {
            if (matchesTokens(c.getCheckCode() + " " + c.getFieldName() + " " + c.getExplanation(), queryTokens)) {
                String ref = "[Cross-Doc " + c.getCheckCode() + "]";
                if (!citations.contains(ref)) {
                    citations.add(ref);
                }
                contextBuilder.append(ref).append(" [CROSS_CHECK=").append(c.getMatchStatus()).append("]: ")
                        .append(c.getExplanation()).append("\n");
            }
        }

        if (citations.isEmpty()) {
            return new CopilotAnswer(
                    "INSUFFICIENT_EVIDENCE: No matching tender clauses, extracted document pages, or rule findings were found in this case for your question. Manual officer review is recommended.",
                    ragIngestionService.isLiveEmbeddingConfigured() ? "PGVECTOR_RAG" : "GROUNDED_LOCAL_RETRIEVAL",
                    List.of(),
                    true);
        }

        if (ragIngestionService.isLiveEmbeddingConfigured()) {
            try {
                String llmAnswer = chatClientBuilder.build().prompt()
                        .system(AiPromptTemplates.GROUNDED_COPILOT_SYSTEM)
                        .user("CASE: " + vCase.getCaseCode() + " | Bidder: " + vCase.getBidder().getLegalName()
                                + "\n\nRETRIEVED EVIDENCE CONTEXT:\n" + contextBuilder
                                + "\n" + ProcurementPolicyKnowledge.combinedPolicyContext()
                                + "\n\nQUESTION: " + question)
                        .call()
                        .content();
                if (llmAnswer != null && !llmAnswer.isBlank()) {
                    return new CopilotAnswer(llmAnswer, "PGVECTOR_RAG_LLM", citations, false);
                }
            } catch (Exception ex) {
                log.warn("Copilot LLM synthesis failed ({}); returning grounded context summary.", ex.getMessage());
            }
        }

        // Grounded deterministic synthesis when offline/no API key
        String answer = "Grounded Case Findings for " + vCase.getCaseCode() + " (" + vCase.getBidder().getLegalName() + "):\n\n"
                + contextBuilder
                + "\nNote: Distinguish [EXTRACTED] text from [VERIFIED_RULE_STATUS] deterministic checks before recording a final decision.";
        return new CopilotAnswer(answer, "GROUNDED_LOCAL_RETRIEVAL", citations, false);
    }

    private Set<String> tokenize(String text) {
        if (text == null) {
            return Set.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(t -> t.length() >= 3)
                .filter(t -> !Set.of("the", "and", "for", "with", "what", "does", "have", "this", "that", "from", "are").contains(t))
                .collect(Collectors.toCollection(HashSet::new));
    }

    private boolean matchesTokens(String text, Set<String> tokens) {
        if (text == null || tokens.isEmpty()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String tok : tokens) {
            if (lower.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    public record CopilotAnswer(
            String answer,
            String retrievalMode,
            List<String> citations,
            boolean insufficientEvidence
    ) {
    }
}
