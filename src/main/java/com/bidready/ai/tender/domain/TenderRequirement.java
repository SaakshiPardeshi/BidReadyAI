package com.bidready.ai.tender.domain;

import com.bidready.ai.auth.domain.User;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tender_requirements")
public class TenderRequirement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tender_version_id", nullable = false)
    private TenderVersion tenderVersion;

    @Column(name = "requirement_code", nullable = false, length = 40)
    private String requirementCode;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "original_clause", nullable = false, columnDefinition = "TEXT")
    private String originalClause;

    @Column(name = "clause_reference", length = 100)
    private String clauseReference;

    @Column(name = "page_number")
    private Integer pageNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private RequirementCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RequirementCriticality criticality;

    @Column(name = "rule_code", length = 60)
    private String ruleCode;

    @Column(name = "threshold_numeric", precision = 19, scale = 2)
    private BigDecimal thresholdNumeric;

    @Column(name = "threshold_unit", length = 40)
    private String thresholdUnit;

    @Column(name = "required_doc_type", length = 60)
    private String requiredDocType;

    @Column(name = "applicable_bidder_type", length = 60)
    private String applicableBidderType = "ALL";

    @Column(name = "validity_days_min")
    private Integer validityDaysMin;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_source", nullable = false, length = 20)
    private ExtractionSource extractionSource = ExtractionSource.AI_EXTRACTED;

    @Column(name = "extraction_confidence", precision = 5, scale = 4)
    private BigDecimal extractionConfidence;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 30)
    private RequirementReviewStatus reviewStatus = RequirementReviewStatus.PENDING_REVIEW;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_comment", columnDefinition = "TEXT")
    private String reviewComment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenderRequirement() {
    }

    public TenderRequirement(
            TenderVersion tenderVersion,
            String requirementCode,
            String title,
            String description,
            String originalClause,
            String clauseReference,
            Integer pageNumber,
            RequirementCategory category,
            RequirementCriticality criticality,
            String ruleCode,
            BigDecimal thresholdNumeric,
            String thresholdUnit,
            String requiredDocType,
            ExtractionSource extractionSource,
            BigDecimal extractionConfidence,
            RequirementReviewStatus reviewStatus) {
        this.tenderVersion = tenderVersion;
        this.requirementCode = requirementCode.trim().toUpperCase();
        this.title = title.trim();
        this.description = description.trim();
        this.originalClause = originalClause.trim();
        this.clauseReference = clauseReference;
        this.pageNumber = pageNumber;
        this.category = category;
        this.criticality = criticality;
        this.ruleCode = ruleCode;
        this.thresholdNumeric = thresholdNumeric;
        this.thresholdUnit = thresholdUnit;
        this.requiredDocType = requiredDocType;
        this.extractionSource = extractionSource;
        this.extractionConfidence = extractionConfidence;
        this.reviewStatus = reviewStatus;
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
    public TenderVersion getTenderVersion() { return tenderVersion; }
    public String getRequirementCode() { return requirementCode; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getOriginalClause() { return originalClause; }
    public String getClauseReference() { return clauseReference; }
    public Integer getPageNumber() { return pageNumber; }
    public RequirementCategory getCategory() { return category; }
    public void setCategory(RequirementCategory category) { this.category = category; }
    public RequirementCriticality getCriticality() { return criticality; }
    public void setCriticality(RequirementCriticality criticality) { this.criticality = criticality; }
    public String getRuleCode() { return ruleCode; }
    public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }
    public BigDecimal getThresholdNumeric() { return thresholdNumeric; }
    public void setThresholdNumeric(BigDecimal thresholdNumeric) { this.thresholdNumeric = thresholdNumeric; }
    public String getThresholdUnit() { return thresholdUnit; }
    public void setThresholdUnit(String thresholdUnit) { this.thresholdUnit = thresholdUnit; }
    public String getRequiredDocType() { return requiredDocType; }
    public void setRequiredDocType(String requiredDocType) { this.requiredDocType = requiredDocType; }
    public String getApplicableBidderType() { return applicableBidderType; }
    public Integer getValidityDaysMin() { return validityDaysMin; }
    public ExtractionSource getExtractionSource() { return extractionSource; }
    public BigDecimal getExtractionConfidence() { return extractionConfidence; }
    public RequirementReviewStatus getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(RequirementReviewStatus reviewStatus) { this.reviewStatus = reviewStatus; }
    public User getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(User reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewComment() { return reviewComment; }
    public void setReviewComment(String reviewComment) { this.reviewComment = reviewComment; }
}
