package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.CrossDocumentCheck;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CrossDocumentCheckRepository extends JpaRepository<CrossDocumentCheck, UUID> {

    @EntityGraph(attributePaths = {"leftDocVersion", "leftDocVersion.document", "rightDocVersion", "rightDocVersion.document"})
    List<CrossDocumentCheck> findByVerificationCaseIdOrderByCheckedAtDesc(UUID caseId);

    void deleteByVerificationCaseId(UUID caseId);
}
