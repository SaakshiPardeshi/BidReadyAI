package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.CaseDocumentId;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CaseDocumentRepository extends JpaRepository<CaseDocument, CaseDocumentId> {

    @EntityGraph(attributePaths = {"documentVersion", "documentVersion.document"})
    List<CaseDocument> findByVerificationCaseId(UUID caseId);
}
