package com.bidready.ai.risk.repository;

import com.bidready.ai.risk.domain.RiskAssessment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RiskAssessmentRepository extends JpaRepository<RiskAssessment, UUID> {
    @EntityGraph(attributePaths = {"requirement"})
    List<RiskAssessment> findByVerificationCaseIdOrderByRiskPointsDesc(UUID caseId);
    void deleteByVerificationCaseId(UUID caseId);
}
