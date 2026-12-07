package com.bidready.ai.report.repository;

import com.bidready.ai.report.domain.ReportRecord;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<ReportRecord, UUID> {

    @EntityGraph(attributePaths = {"generatedBy", "verificationCase", "verificationCase.bidder", "verificationCase.bidder.organization"})
    List<ReportRecord> findByVerificationCaseIdOrderByGeneratedAtDesc(UUID caseId);

    @EntityGraph(attributePaths = {"generatedBy", "verificationCase", "verificationCase.bidder", "verificationCase.bidder.organization"})
    Optional<ReportRecord> findWithGraphById(UUID id);
}
