package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.ClarificationRequest;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClarificationRequestRepository extends JpaRepository<ClarificationRequest, UUID> {

    @EntityGraph(attributePaths = {"requirement", "requestedBy", "verificationCase", "verificationCase.bidder", "verificationCase.bidder.organization"})
    List<ClarificationRequest> findByVerificationCaseIdOrderByCreatedAtDesc(UUID caseId);

    @EntityGraph(attributePaths = {"requirement", "requestedBy", "verificationCase", "verificationCase.bidder", "verificationCase.bidder.organization"})
    Optional<ClarificationRequest> findWithGraphById(UUID id);
}
