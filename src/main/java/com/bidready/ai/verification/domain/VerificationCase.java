package com.bidready.ai.verification.domain;

import com.bidready.ai.auth.domain.User;
import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.risk.domain.RiskLevel;
import com.bidready.ai.tender.domain.TenderVersion;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "verification_cases")
public class VerificationCase {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "case_code", nullable = false, unique = true, length = 50)
    private String caseCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tender_version_id", nullable = false)
    private TenderVersion tenderVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidder_id", nullable = false)
    private Bidder bidder;

    @Enumerated(EnumType.STRING)
    @Column(name = "case_mode", nullable = false, length = 20)
    private CaseMode caseMode = CaseMode.OFFICIAL;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 35)
    private CaseStatus status = CaseStatus.DRAFT;

    @Column(name = "overall_score", precision = 5, scale = 2)
    private BigDecimal overallScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "score_breakdown", columnDefinition = "jsonb")
    private Map<String, Object> scoreBreakdown;

    @Column(name = "has_critical_blocker", nullable = false)
    private boolean hasCriticalBlocker = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_risk_level", length = 20)
    private RiskLevel overallRiskLevel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_analyst_id")
    private User assignedAnalyst;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_officer_id")
    private User assignedOfficer;

    @Column(name = "last_evaluated_at")
    private Instant lastEvaluatedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected VerificationCase() {
    }

    public VerificationCase(String caseCode, TenderVersion tenderVersion, Bidder bidder, CaseMode caseMode, User createdBy) {
        this.caseCode = caseCode;
        this.tenderVersion = tenderVersion;
        this.bidder = bidder;
        this.caseMode = caseMode;
        this.status = CaseStatus.DRAFT;
        this.createdBy = createdBy;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getCaseCode() { return caseCode; }
    public TenderVersion getTenderVersion() { return tenderVersion; }
    public void setTenderVersion(TenderVersion tenderVersion) { this.tenderVersion = tenderVersion; }
    public Bidder getBidder() { return bidder; }
    public CaseMode getCaseMode() { return caseMode; }
    public CaseStatus getStatus() { return status; }
    public void setStatus(CaseStatus status) { this.status = status; }
    public BigDecimal getOverallScore() { return overallScore; }
    public void setOverallScore(BigDecimal overallScore) { this.overallScore = overallScore; }
    public Map<String, Object> getScoreBreakdown() { return scoreBreakdown; }
    public void setScoreBreakdown(Map<String, Object> scoreBreakdown) { this.scoreBreakdown = scoreBreakdown; }
    public boolean isHasCriticalBlocker() { return hasCriticalBlocker; }
    public void setHasCriticalBlocker(boolean hasCriticalBlocker) { this.hasCriticalBlocker = hasCriticalBlocker; }
    public RiskLevel getOverallRiskLevel() { return overallRiskLevel; }
    public void setOverallRiskLevel(RiskLevel overallRiskLevel) { this.overallRiskLevel = overallRiskLevel; }
    public User getAssignedAnalyst() { return assignedAnalyst; }
    public void setAssignedAnalyst(User assignedAnalyst) { this.assignedAnalyst = assignedAnalyst; }
    public User getAssignedOfficer() { return assignedOfficer; }
    public void setAssignedOfficer(User assignedOfficer) { this.assignedOfficer = assignedOfficer; }
    public Instant getLastEvaluatedAt() { return lastEvaluatedAt; }
    public void setLastEvaluatedAt(Instant lastEvaluatedAt) { this.lastEvaluatedAt = lastEvaluatedAt; }
    public User getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
