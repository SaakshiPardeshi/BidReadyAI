package com.bidready.ai.integration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "integration_configs")
public class IntegrationConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "provider_code", nullable = false, unique = true, length = 40)
    private String providerCode;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private IntegrationMode mode = IntegrationMode.DEMO_SIMULATED;

    @Column(name = "endpoint_url", length = 300)
    private String endpointUrl;

    @Column(name = "timeout_ms", nullable = false)
    private int timeoutMs = 5000;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries = 2;

    @Column(name = "rate_limit_rpm", nullable = false)
    private int rateLimitRpm = 60;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected IntegrationConfig() {
    }

    public IntegrationConfig(String providerCode, String displayName, IntegrationMode mode, int timeoutMs, int maxRetries, int rateLimitRpm) {
        this.providerCode = providerCode;
        this.displayName = displayName;
        this.mode = mode;
        this.timeoutMs = timeoutMs;
        this.maxRetries = maxRetries;
        this.rateLimitRpm = rateLimitRpm;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getProviderCode() { return providerCode; }
    public String getDisplayName() { return displayName; }
    public IntegrationMode getMode() { return mode; }
    public void setMode(IntegrationMode mode) { this.mode = mode; }
    public String getEndpointUrl() { return endpointUrl; }
    public void setEndpointUrl(String endpointUrl) { this.endpointUrl = endpointUrl; }
    public int getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
    public int getMaxRetries() { return maxRetries; }
    public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
    public int getRateLimitRpm() { return rateLimitRpm; }
    public void setRateLimitRpm(int rateLimitRpm) { this.rateLimitRpm = rateLimitRpm; }
    public Instant getUpdatedAt() { return updatedAt; }
}
