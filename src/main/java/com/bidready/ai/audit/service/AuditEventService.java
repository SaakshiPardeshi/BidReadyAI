package com.bidready.ai.audit.service;

import com.bidready.ai.audit.domain.AuditEvent;
import com.bidready.ai.audit.repository.AuditEventRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Append-only, PostgreSQL-backed tamper-evident hash-chained Audit Trail service
 * and cryptographic chain integrity verifier.
 */
@Service
public class AuditEventService {

    private static final long AUDIT_CHAIN_LOCK_KEY = 728391004L;

    private final AuditEventRepository auditRepository;
    private final VerificationCaseRepository caseRepository;
    private final AuditHashCalculator hashCalculator;
    private final AccessGuardService accessGuard;
    private final JdbcTemplate jdbcTemplate;

    public AuditEventService(
            AuditEventRepository auditRepository,
            VerificationCaseRepository caseRepository,
            AuditHashCalculator hashCalculator,
            AccessGuardService accessGuard,
            JdbcTemplate jdbcTemplate) {
        this.auditRepository = auditRepository;
        this.caseRepository = caseRepository;
        this.hashCalculator = hashCalculator;
        this.accessGuard = accessGuard;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public AuditEvent record(
            String actionType,
            String entityType,
            UUID entityId,
            UUID caseId,
            Map<String, Object> beforeState,
            Map<String, Object> afterState,
            String reason,
            String ruleVersion,
            UUID documentId) {
        ActorContext actor = resolveCurrentActor();
        return recordWithActor(actor.userId(), actor.role(), actionType, entityType, entityId, caseId,
                beforeState, afterState, reason, ruleVersion, documentId);
    }

    @Transactional
    public AuditEvent recordWithActor(
            UUID actorUserId,
            String actorRole,
            String actionType,
            String entityType,
            UUID entityId,
            UUID caseId,
            Map<String, Object> beforeState,
            Map<String, Object> afterState,
            String reason,
            String ruleVersion,
            UUID documentId) {
        // Serialize hash-chain appends across concurrent transactions in PostgreSQL
        jdbcTemplate.execute("SELECT pg_advisory_xact_lock(" + AUDIT_CHAIN_LOCK_KEY + ")");

        String prevHash = auditRepository.findTopByOrderBySequenceNumDesc()
                .map(AuditEvent::getEventHash)
                .orElse(AuditHashCalculator.GENESIS_PREV_HASH);

        Long nextSeq = jdbcTemplate.queryForObject(
                "SELECT nextval(pg_get_serial_sequence('audit_events', 'sequence_num'))", Long.class);
        if (nextSeq == null) {
            throw new IllegalStateException("Unable to allocate next audit sequence_num.");
        }

        Instant timestamp = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String truncatedRole = truncate(actorRole, 50);
        String truncatedRuleVer = truncate(ruleVersion, 20);
        String eventHash = hashCalculator.computeHash(
                nextSeq, timestamp, actorUserId, truncatedRole,
                actionType, entityType, entityId, caseId,
                beforeState, afterState, reason, truncatedRuleVer, documentId, prevHash);

        return auditRepository.save(new AuditEvent(
                nextSeq, timestamp, actorUserId, truncatedRole,
                actionType, entityType, entityId, caseId,
                beforeState, afterState, reason, truncatedRuleVer, documentId, prevHash, eventHash));
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<AuditEventDto> listForCase(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());
        return auditRepository.findByCaseIdOrderBySequenceNumDesc(caseId).stream().map(this::toDto).toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public Page<AuditEventDto> listAll(Pageable pageable) {
        return auditRepository.findAllByOrderBySequenceNumDesc(pageable).map(this::toDto);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public AuditIntegrityReport verifyChainIntegrity() {
        List<AuditEvent> events = auditRepository.findAllByOrderBySequenceNumAsc();
        if (events.isEmpty()) {
            return new AuditIntegrityReport(true, 0, null, "Audit log is empty; genesis integrity intact.", Instant.now());
        }

        String expectedPrev = AuditHashCalculator.GENESIS_PREV_HASH;
        for (int i = 0; i < events.size(); i++) {
            AuditEvent ev = events.get(i);
            if (!expectedPrev.equals(ev.getPrevHash())) {
                return new AuditIntegrityReport(
                        false, i + 1, ev.getSequenceNum(),
                        "Broken prev_hash link at sequence #" + ev.getSequenceNum()
                                + ": expected " + expectedPrev.substring(0, 12) + "... but found " + ev.getPrevHash().substring(0, Math.min(12, ev.getPrevHash().length())) + "...",
                        Instant.now());
            }
            String recomputed = hashCalculator.computeHashForEvent(ev);
            if (!recomputed.equals(ev.getEventHash())) {
                return new AuditIntegrityReport(
                        false, i + 1, ev.getSequenceNum(),
                        "Hash mismatch (tampered payload) at sequence #" + ev.getSequenceNum()
                                + " (" + ev.getActionType() + ")",
                        Instant.now());
            }
            expectedPrev = ev.getEventHash();
        }
        return new AuditIntegrityReport(
                true, events.size(), null,
                "All " + events.size() + " sequential audit events verified with intact SHA-256 hash chain.",
                Instant.now());
    }

    private ActorContext resolveCurrentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BidReadyUserPrincipal principal) {
            String roles = principal.getRoleNames().stream().map(Enum::name).collect(Collectors.joining(","));
            return new ActorContext(principal.getUserId(), roles);
        }
        return new ActorContext(null, "SYSTEM");
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private AuditEventDto toDto(AuditEvent e) {
        return new AuditEventDto(
                e.getId(),
                e.getSequenceNum(),
                e.getEventTimestamp(),
                e.getActorUserId(),
                e.getActorRole(),
                e.getActionType(),
                e.getEntityType(),
                e.getEntityId(),
                e.getCaseId(),
                e.getBeforeStateJson(),
                e.getAfterStateJson(),
                e.getReason(),
                e.getRuleVersion(),
                e.getDocumentId(),
                e.getPrevHash(),
                e.getEventHash()
        );
    }

    private record ActorContext(UUID userId, String role) {
    }

    public record AuditEventDto(
            UUID id,
            Long sequenceNum,
            Instant eventTimestamp,
            UUID actorUserId,
            String actorRole,
            String actionType,
            String entityType,
            UUID entityId,
            UUID caseId,
            Map<String, Object> beforeStateJson,
            Map<String, Object> afterStateJson,
            String reason,
            String ruleVersion,
            UUID documentId,
            String prevHash,
            String eventHash
    ) {
    }

    public record AuditIntegrityReport(
            boolean valid,
            int eventsChecked,
            Long firstBrokenSequenceNum,
            String message,
            Instant verifiedAt
    ) {
    }
}
