package com.bidready.ai.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "audit_events")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "sequence_num", nullable = false, unique = true, updatable = false)
    private Long sequenceNum;

    @Column(name = "event_timestamp", nullable = false, updatable = false)
    private Instant eventTimestamp;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "actor_role", length = 50, updatable = false)
    private String actorRole;

    @Column(name = "action_type", nullable = false, length = 60, updatable = false)
    private String actionType;

    @Column(name = "entity_type", nullable = false, length = 60, updatable = false)
    private String entityType;

    @Column(name = "entity_id", updatable = false)
    private UUID entityId;

    @Column(name = "case_id", updatable = false)
    private UUID caseId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_state_json", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> beforeStateJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_state_json", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> afterStateJson;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String reason;

    @Column(name = "rule_version", length = 20, updatable = false)
    private String ruleVersion;

    @Column(name = "document_id", updatable = false)
    private UUID documentId;

    @Column(name = "prev_hash", nullable = false, length = 64, updatable = false)
    private String prevHash;

    @Column(name = "event_hash", nullable = false, length = 64, updatable = false)
    private String eventHash;

    protected AuditEvent() {
    }

    public AuditEvent(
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
            String eventHash) {
        this.sequenceNum = sequenceNum;
        this.eventTimestamp = eventTimestamp;
        this.actorUserId = actorUserId;
        this.actorRole = actorRole;
        this.actionType = actionType;
        this.entityType = entityType;
        this.entityId = entityId;
        this.caseId = caseId;
        this.beforeStateJson = beforeStateJson;
        this.afterStateJson = afterStateJson;
        this.reason = reason;
        this.ruleVersion = ruleVersion;
        this.documentId = documentId;
        this.prevHash = prevHash;
        this.eventHash = eventHash;
    }

    public UUID getId() { return id; }
    public Long getSequenceNum() { return sequenceNum; }
    public Instant getEventTimestamp() { return eventTimestamp; }
    public UUID getActorUserId() { return actorUserId; }
    public String getActorRole() { return actorRole; }
    public String getActionType() { return actionType; }
    public String getEntityType() { return entityType; }
    public UUID getEntityId() { return entityId; }
    public UUID getCaseId() { return caseId; }
    public Map<String, Object> getBeforeStateJson() { return beforeStateJson; }
    public Map<String, Object> getAfterStateJson() { return afterStateJson; }
    public String getReason() { return reason; }
    public String getRuleVersion() { return ruleVersion; }
    public UUID getDocumentId() { return documentId; }
    public String getPrevHash() { return prevHash; }
    public String getEventHash() { return eventHash; }
}
