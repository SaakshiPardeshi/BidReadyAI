package com.bidready.ai.audit.repository;

import com.bidready.ai.audit.domain.EvidenceLineageLink;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EvidenceLineageLinkRepository extends JpaRepository<EvidenceLineageLink, UUID> {

    @EntityGraph(attributePaths = {"requirement", "verificationResult", "documentVersion", "documentVersion.document", "extractedField"})
    List<EvidenceLineageLink> findByVerificationCaseIdOrderByCreatedAtDesc(UUID caseId);

    void deleteByVerificationCaseId(UUID caseId);
}
