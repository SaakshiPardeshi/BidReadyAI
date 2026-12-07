package com.bidready.ai.tender.repository;

import com.bidready.ai.tender.domain.TenderVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenderVersionRepository extends JpaRepository<TenderVersion, UUID> {
    List<TenderVersion> findByTenderIdOrderByVersionNumberDesc(UUID tenderId);
    Optional<TenderVersion> findByTenderIdAndActiveTrue(UUID tenderId);
}
