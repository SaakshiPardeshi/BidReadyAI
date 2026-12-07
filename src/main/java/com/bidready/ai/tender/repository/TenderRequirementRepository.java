package com.bidready.ai.tender.repository;

import com.bidready.ai.tender.domain.TenderRequirement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenderRequirementRepository extends JpaRepository<TenderRequirement, UUID> {
    List<TenderRequirement> findByTenderVersionIdOrderByRequirementCodeAsc(UUID tenderVersionId);
    boolean existsByTenderVersionIdAndRequirementCodeIgnoreCase(UUID tenderVersionId, String requirementCode);
}
