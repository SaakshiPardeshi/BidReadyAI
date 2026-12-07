package com.bidready.ai.integration.domain;

import com.bidready.ai.common.VerificationLabel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "integration_logs")
public class IntegrationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "provider_code", nullable = false, length = 40)
    private String providerCode;

    @Column(name = "case_id")
    private UUID caseId;

    @Column(name = "request_summary", nullable = false, length = 255)
    private String requestSummary;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_label", nullable = false, length = 30)
    private VerificationLabel verificationLabel;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(nullable = false)
    private boolean success;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "executed_at", nullable = false, updatable = false)
    private Instant executedAt;

    protected IntegrationLog() {
    }

    public IntegrationLog(
            String providerCode,
            UUID caseId,
            String requestSummary,
            VerificationLabel verificationLabel,
            Integer httpStatus,
            Long latencyMs,
            boolean success,
            String errorMessage) {
        this.providerCode = providerCode;
        this.caseId = caseId;
        this.requestSummary = requestSummary;
        this.verificationLabel = verificationLabel;
        this.httpStatus = httpStatus;
        this.latencyMs = latencyMs;
        this.success = success;
        this.errorMessage = errorMessage;
    }

    @PrePersist
    void onCreate() {
        this.executedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getProviderCode() { return providerCode; }
    public UUID getCaseId() { return caseId; }
    public String getRequestSummary() { return requestSummary; }
    public VerificationLabel getVerificationLabel() { return verificationLabel; }
    public Integer getHttpStatus() { return httpStatus; }
    public Long getLatencyMs() { return latencyMs; }
    public boolean isSuccess() { return success; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getExecutedAt() { return executedAt; }
}
