package com.bidready.ai.verification.repository;

import com.bidready.ai.verification.domain.OfficerComment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OfficerCommentRepository extends JpaRepository<OfficerComment, UUID> {

    @EntityGraph(attributePaths = {"requirement", "author"})
    List<OfficerComment> findByVerificationCaseIdOrderByCreatedAtDesc(UUID caseId);
}
