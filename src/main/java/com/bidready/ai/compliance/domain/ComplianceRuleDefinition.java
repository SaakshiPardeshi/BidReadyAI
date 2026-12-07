package com.bidready.ai.compliance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "compliance_rule_definitions")
public class ComplianceRuleDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "rule_code", nullable = false, length = 60)
    private String ruleCode;

    @Column(name = "rule_version", nullable = false, length = 20)
    private String ruleVersion;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(name = "default_weight", nullable = false, precision = 5, scale = 2)
    private BigDecimal defaultWeight = BigDecimal.ONE;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ComplianceRuleDefinition() {
    }

    public UUID getId() { return id; }
    public String getRuleCode() { return ruleCode; }
    public String getRuleVersion() { return ruleVersion; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCategory() { return category; }
    public BigDecimal getDefaultWeight() { return defaultWeight; }
    public boolean isActive() { return active; }
}
