package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.VerificationCase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VerificationCaseRepository extends JpaRepository<VerificationCase, UUID> {

    @EntityGraph(attributePaths = {"tenderVersion", "tenderVersion.tender", "bidder", "bidder.organization"})
    Optional<VerificationCase> findWithGraphById(UUID id);

    @EntityGraph(attributePaths = {"tenderVersion", "tenderVersion.tender", "bidder", "bidder.organization"})
    @Query("""
            SELECT c FROM VerificationCase c
            WHERE (:bidderOrgId IS NULL OR c.bidder.organization.id = :bidderOrgId)
            """)
    Page<VerificationCase> findVisibleCases(@Param("bidderOrgId") UUID bidderOrgId, Pageable pageable);
}
