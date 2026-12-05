package com.bidready.ai.audit.service;

import com.bidready.ai.audit.domain.AuditEvent;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Deterministic SHA-256 calculator for tamper-evident audit hash chaining.
 * Normalizes timestamps to microsecond precision (PostgreSQL TIMESTAMPTZ resolution)
 * and sorts JSONB map keys recursively before hashing.
 */
@Component
public class AuditHashCalculator {

    public static final String GENESIS_PREV_HASH = "0".repeat(64);

    private final ObjectMapper objectMapper;

    public AuditHashCalculator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String computeHash(
            long sequenceNum,
            Instant eventTimestamp,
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
            UUID documentId,
            String prevHash) {
        Instant truncated = eventTimestamp.truncatedTo(ChronoUnit.MICROS);
        String canonical = sequenceNum
                + "|" + truncated.getEpochSecond() + "." + truncated.getNano()
                + "|" + str(actorUserId)
                + "|" + str(actorRole)
                + "|" + str(actionType)
                + "|" + str(entityType)
                + "|" + str(entityId)
                + "|" + str(caseId)
                + "|" + canonicalJson(beforeState)
                + "|" + canonicalJson(afterState)
                + "|" + str(reason)
                + "|" + str(ruleVersion)
                + "|" + str(documentId)
                + "|" + str(prevHash);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public String computeHashForEvent(AuditEvent ev) {
        return computeHash(
                ev.getSequenceNum(),
                ev.getEventTimestamp(),
                ev.getActorUserId(),
                ev.getActorRole(),
                ev.getActionType(),
                ev.getEntityType(),
                ev.getEntityId(),
                ev.getCaseId(),
                ev.getBeforeStateJson(),
                ev.getAfterStateJson(),
                ev.getReason(),
                ev.getRuleVersion(),
                ev.getDocumentId(),
                ev.getPrevHash()
        );
    }

    private String canonicalJson(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return "{}";
        }
        return objectMapper.writeValueAsString(normalize(map));
    }

    @SuppressWarnings("unchecked")
    private Object normalize(Object val) {
        if (val instanceof Map<?, ?> rawMap) {
            TreeMap<String, Object> sorted = new TreeMap<>();
            for (var entry : rawMap.entrySet()) {
                sorted.put(String.valueOf(entry.getKey()), normalize(entry.getValue()));
            }
            return sorted;
        }
        if (val instanceof List<?> rawList) {
            List<Object> normalizedList = new ArrayList<>(rawList.size());
            for (Object item : rawList) {
                normalizedList.add(normalize(item));
            }
            return normalizedList;
        }
        return val != null ? String.valueOf(val) : null;
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
