package com.bidready.ai.audit.repository;

import com.bidready.ai.audit.domain.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    Optional<AuditEvent> findTopByOrderBySequenceNumDesc();

    List<AuditEvent> findAllByOrderBySequenceNumAsc();

    List<AuditEvent> findByCaseIdOrderBySequenceNumDesc(UUID caseId);

    Page<AuditEvent> findAllByOrderBySequenceNumDesc(Pageable pageable);
}
