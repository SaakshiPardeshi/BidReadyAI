package com.bidready.ai.risk.domain;

import com.bidready.ai.document.domain.DocumentVersion;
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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_assessments")
public class RiskAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_version_id")
    private DocumentVersion documentVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_category", nullable = false, length = 40)
    private RiskCategory riskCategory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RiskLevel severity;

    @Column(name = "risk_points", nullable = false)
    private int riskPoints = 0;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "business_impact", columnDefinition = "TEXT")
    private String businessImpact;

    @Column(name = "recommended_action", columnDefinition = "TEXT")
    private String recommendedAction;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 30)
    private RiskReviewStatus reviewStatus = RiskReviewStatus.OPEN;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RiskAssessment() {
    }

    public RiskAssessment(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            DocumentVersion documentVersion,
            RiskCategory riskCategory,
            RiskLevel severity,
            int riskPoints,
            String reason,
            String businessImpact,
            String recommendedAction) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.documentVersion = documentVersion;
        this.riskCategory = riskCategory;
        this.severity = severity;
        this.riskPoints = riskPoints;
        this.reason = reason;
        this.businessImpact = businessImpact;
        this.recommendedAction = recommendedAction;
        this.reviewStatus = RiskReviewStatus.OPEN;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public DocumentVersion getDocumentVersion() { return documentVersion; }
    public RiskCategory getRiskCategory() { return riskCategory; }
    public RiskLevel getSeverity() { return severity; }
    public int getRiskPoints() { return riskPoints; }
    public String getReason() { return reason; }
    public String getBusinessImpact() { return businessImpact; }
    public String getRecommendedAction() { return recommendedAction; }
    public RiskReviewStatus getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(RiskReviewStatus reviewStatus) { this.reviewStatus = reviewStatus; }
    public Instant getCreatedAt() { return createdAt; }
}
