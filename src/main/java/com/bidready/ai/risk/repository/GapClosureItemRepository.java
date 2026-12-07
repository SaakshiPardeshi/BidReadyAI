package com.bidready.ai.risk.repository;

import com.bidready.ai.risk.domain.GapClosureItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GapClosureItemRepository extends JpaRepository<GapClosureItem, UUID> {
    @EntityGraph(attributePaths = {"requirement"})
    List<GapClosureItem> findByVerificationCaseIdOrderByUpdatedAtDesc(UUID caseId);
    void deleteByVerificationCaseId(UUID caseId);
}
