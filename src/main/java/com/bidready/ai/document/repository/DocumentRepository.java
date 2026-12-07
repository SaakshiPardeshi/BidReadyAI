package com.bidready.ai.document.repository;

import com.bidready.ai.document.domain.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    @EntityGraph(attributePaths = {"organization"})
    Optional<Document> findWithOrgById(UUID id);

    @EntityGraph(attributePaths = {"organization"})
    @Query("""
            SELECT d FROM Document d
            WHERE d.archived = false
              AND (:orgId IS NULL OR d.organization.id = :orgId)
              AND (:docType IS NULL OR :docType = '' OR d.documentType = :docType)
              AND (:search IS NULL OR :search = '' OR LOWER(d.title) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Document> searchDocuments(
            @Param("orgId") UUID orgId,
            @Param("docType") String docType,
            @Param("search") String search,
            Pageable pageable);
}
