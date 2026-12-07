package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.HumanDecision;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface HumanDecisionRepository extends JpaRepository<HumanDecision, UUID> {

    @EntityGraph(attributePaths = {"requirement", "decidedBy"})
    List<HumanDecision> findByVerificationCaseIdOrderByDecidedAtDesc(UUID caseId);
}
