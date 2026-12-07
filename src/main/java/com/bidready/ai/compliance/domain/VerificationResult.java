package com.bidready.ai.compliance.domain;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.VerificationCase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "verification_results")
public class VerificationResult {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requirement_id", nullable = false)
    private TenderRequirement requirement;

    @Column(name = "rule_code", length = 60)
    private String ruleCode;

    @Column(name = "rule_version", length = 20)
    private String ruleVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ComplianceStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_label", nullable = false, length = 30)
    private VerificationLabel verificationLabel = VerificationLabel.MANUAL_VERIFICATION;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "calculation_details", columnDefinition = "jsonb")
    private Map<String, Object> calculationDetails;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence_refs", columnDefinition = "jsonb")
    private List<Map<String, Object>> evidenceRefs;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "confidence_breakdown", columnDefinition = "jsonb")
    private Map<String, Object> confidenceBreakdown;

    @Column(name = "requires_human_review", nullable = false)
    private boolean requiresHumanReview = false;

    @Column(name = "is_overridden", nullable = false)
    private boolean overridden = false;

    @Column(name = "priority_score", nullable = false)
    private int priorityScore = 50;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;

    protected VerificationResult() {
    }

    public VerificationResult(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            String ruleCode,
            String ruleVersion,
            ComplianceStatus status,
            VerificationLabel verificationLabel,
            String explanation,
            Map<String, Object> calculationDetails,
            List<Map<String, Object>> evidenceRefs,
            Map<String, Object> confidenceBreakdown,
            boolean requiresHumanReview,
            int priorityScore) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.ruleCode = ruleCode;
        this.ruleVersion = ruleVersion;
        this.status = status;
        this.verificationLabel = verificationLabel;
        this.explanation = explanation;
        this.calculationDetails = calculationDetails;
        this.evidenceRefs = evidenceRefs;
        this.confidenceBreakdown = confidenceBreakdown;
        this.requiresHumanReview = requiresHumanReview;
        this.priorityScore = priorityScore;
        this.evaluatedAt = Instant.now();
    }

    @PrePersist
    void onSave() {
        if (this.evaluatedAt == null) {
            this.evaluatedAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public String getRuleCode() { return ruleCode; }
    public String getRuleVersion() { return ruleVersion; }
    public ComplianceStatus getStatus() { return status; }
    public void setStatus(ComplianceStatus status) { this.status = status; }
    public VerificationLabel getVerificationLabel() { return verificationLabel; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public Map<String, Object> getCalculationDetails() { return calculationDetails; }
    public List<Map<String, Object>> getEvidenceRefs() { return evidenceRefs; }
    public Map<String, Object> getConfidenceBreakdown() { return confidenceBreakdown; }
    public boolean isRequiresHumanReview() { return requiresHumanReview; }
    public void setRequiresHumanReview(boolean requiresHumanReview) { this.requiresHumanReview = requiresHumanReview; }
    public boolean isOverridden() { return overridden; }
    public void setOverridden(boolean overridden) { this.overridden = overridden; }
    public int getPriorityScore() { return priorityScore; }
    public Instant getEvaluatedAt() { return evaluatedAt; }
}
