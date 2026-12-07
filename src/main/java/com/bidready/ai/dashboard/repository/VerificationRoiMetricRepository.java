package com.bidready.ai.dashboard.repository;

import com.bidready.ai.dashboard.domain.VerificationRoiMetric;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VerificationRoiMetricRepository extends JpaRepository<VerificationRoiMetric, UUID> {

    @EntityGraph(attributePaths = {"verificationCase"})
    List<VerificationRoiMetric> findTop50ByOrderByRecordedAtDesc();

    List<VerificationRoiMetric> findByVerificationCaseIdOrderByRecordedAtDesc(UUID caseId);
}
