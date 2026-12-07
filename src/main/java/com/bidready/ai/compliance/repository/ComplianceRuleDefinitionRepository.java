package com.bidready.ai.compliance.repository;

import com.bidready.ai.compliance.domain.ComplianceRuleDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ComplianceRuleDefinitionRepository extends JpaRepository<ComplianceRuleDefinition, UUID> {
    List<ComplianceRuleDefinition> findByActiveTrueOrderByRuleCodeAsc();
}
