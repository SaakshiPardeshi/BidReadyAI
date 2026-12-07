package com.bidready.ai.compliance.repository;

import com.bidready.ai.compliance.domain.VerificationResult;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VerificationResultRepository extends JpaRepository<VerificationResult, UUID> {

    @EntityGraph(attributePaths = {"requirement"})
    List<VerificationResult> findByVerificationCaseIdOrderByPriorityScoreDesc(UUID caseId);

    Optional<VerificationResult> findByVerificationCaseIdAndRequirementId(UUID caseId, UUID requirementId);

    void deleteByVerificationCaseId(UUID caseId);
}
