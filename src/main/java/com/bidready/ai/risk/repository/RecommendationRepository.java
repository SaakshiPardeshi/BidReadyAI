package com.bidready.ai.risk.repository;

import com.bidready.ai.risk.domain.Recommendation;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RecommendationRepository extends JpaRepository<Recommendation, UUID> {
    @EntityGraph(attributePaths = {"requirement"})
    List<Recommendation> findByVerificationCaseIdOrderByCreatedAtDesc(UUID caseId);
    void deleteByVerificationCaseId(UUID caseId);
}
