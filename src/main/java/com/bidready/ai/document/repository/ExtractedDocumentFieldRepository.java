package com.bidready.ai.document.repository;

import com.bidready.ai.document.domain.ExtractedDocumentField;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExtractedDocumentFieldRepository extends JpaRepository<ExtractedDocumentField, UUID> {
    List<ExtractedDocumentField> findByDocumentVersionIdOrderByFieldKeyAsc(UUID documentVersionId);
}
