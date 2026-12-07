package com.bidready.ai.tender.repository;

import com.bidready.ai.tender.domain.RequirementReviewLog;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RequirementReviewLogRepository extends JpaRepository<RequirementReviewLog, UUID> {

    @EntityGraph(attributePaths = {"reviewer"})
    List<RequirementReviewLog> findByRequirementIdOrderByCreatedAtDesc(UUID requirementId);
}
