package com.bidready.ai.integration.repository;

import com.bidready.ai.integration.domain.IntegrationConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationConfigRepository extends JpaRepository<IntegrationConfig, UUID> {
    List<IntegrationConfig> findAllByOrderByProviderCodeAsc();
    Optional<IntegrationConfig> findByProviderCodeIgnoreCase(String providerCode);
}
