package com.bidready.ai.ai.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chunks extracted page text and indexes vectors into PostgreSQL pgvector with strict
 * tenant/tender/document metadata for scoped RAG retrieval.
 */
@Service
public class RagVectorIngestionService {

    private static final Logger log = LoggerFactory.getLogger(RagVectorIngestionService.class);
    private static final Pattern PAGE_BLOCK = Pattern.compile("\\[PAGE (\\d+)\\]\\s*([\\s\\S]*?)(?=\\[PAGE \\d+\\]|$)");

    private final VectorStore vectorStore;
    private final String apiKey;
    private final TokenTextSplitter textSplitter = new TokenTextSplitter();

    public RagVectorIngestionService(
            VectorStore vectorStore,
            @Value("${spring.ai.openai.api-key:placeholder-not-configured}") String apiKey) {
        this.vectorStore = vectorStore;
        this.apiKey = apiKey;
    }

    public boolean isLiveEmbeddingConfigured() {
        return apiKey != null && !apiKey.isBlank()
                && !apiKey.startsWith("placeholder") && !apiKey.startsWith("replace-with");
    }

    public int indexDocumentVersion(
            UUID organizationId,
            UUID documentId,
            UUID documentVersionId,
            String title,
            String ownerScope,
            UUID tenderId,
            String pageTaggedText) {
        if (!isLiveEmbeddingConfigured()) {
            log.debug("Skipping remote embedding generation for docVersion={} (no live AI_API_KEY configured)", documentVersionId);
            return 0;
        }
        List<Document> pageDocs = buildPageDocuments(
                organizationId, documentId, documentVersionId, title, ownerScope, tenderId, pageTaggedText);
        if (pageDocs.isEmpty()) {
            return 0;
        }
        List<Document> chunks = textSplitter.apply(pageDocs);
        try {
            vectorStore.add(chunks);
            log.info("Indexed {} pgvector chunks for documentVersion={}", chunks.size(), documentVersionId);
            return chunks.size();
        } catch (Exception ex) {
            log.warn("pgvector indexing skipped/failed for documentVersion={} ({}); extraction continues without vector index.",
                    documentVersionId, ex.getMessage());
            return 0;
        }
    }

    List<Document> buildPageDocuments(
            UUID organizationId,
            UUID documentId,
            UUID documentVersionId,
            String title,
            String ownerScope,
            UUID tenderId,
            String pageTaggedText) {
        List<Document> docs = new ArrayList<>();
        if (pageTaggedText == null || pageTaggedText.isBlank()) {
            return docs;
        }
        Matcher m = PAGE_BLOCK.matcher(pageTaggedText);
        boolean foundPages = false;
        while (m.find()) {
            foundPages = true;
            int pageNum = Integer.parseInt(m.group(1));
            String content = m.group(2).trim();
            if (!content.isBlank()) {
                docs.add(new Document(content, metadata(organizationId, documentId, documentVersionId, title, ownerScope, tenderId, pageNum)));
            }
        }
        if (!foundPages) {
            docs.add(new Document(pageTaggedText.trim(), metadata(organizationId, documentId, documentVersionId, title, ownerScope, tenderId, 1)));
        }
        return docs;
    }

    private Map<String, Object> metadata(
            UUID organizationId,
            UUID documentId,
            UUID documentVersionId,
            String title,
            String ownerScope,
            UUID tenderId,
            int pageNumber) {
        Map<String, Object> map = new HashMap<>();
        map.put("organizationId", organizationId.toString());
        map.put("documentId", documentId.toString());
        map.put("documentVersionId", documentVersionId.toString());
        map.put("documentTitle", title);
        map.put("ownerScope", ownerScope);
        map.put("pageNumber", pageNumber);
        if (tenderId != null) {
            map.put("tenderId", tenderId.toString());
        }
        return map;
    }
}
