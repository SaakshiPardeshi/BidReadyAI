package com.bidready.ai.integration.repository;

import com.bidready.ai.integration.domain.IntegrationLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface IntegrationLogRepository extends JpaRepository<IntegrationLog, UUID> {
    List<IntegrationLog> findTop50ByOrderByExecutedAtDesc();
    List<IntegrationLog> findByCaseIdOrderByExecutedAtDesc(UUID caseId);
}
