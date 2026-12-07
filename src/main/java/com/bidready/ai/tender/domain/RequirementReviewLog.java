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
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "requirement_review_logs")
public class RequirementReviewLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requirement_id", nullable = false)
    private TenderRequirement requirement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private User reviewer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReviewAction action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_json", columnDefinition = "jsonb")
    private Map<String, Object> previousJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "updated_json", columnDefinition = "jsonb")
    private Map<String, Object> updatedJson;

    @Column(columnDefinition = "TEXT")
    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RequirementReviewLog() {
    }

    public RequirementReviewLog(
            TenderRequirement requirement,
            User reviewer,
            ReviewAction action,
            Map<String, Object> previousJson,
            Map<String, Object> updatedJson,
            String comment) {
        this.requirement = requirement;
        this.reviewer = reviewer;
        this.action = action;
        this.previousJson = previousJson;
        this.updatedJson = updatedJson;
        this.comment = comment;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public TenderRequirement getRequirement() { return requirement; }
    public User getReviewer() { return reviewer; }
    public ReviewAction getAction() { return action; }
    public Map<String, Object> getPreviousJson() { return previousJson; }
    public Map<String, Object> getUpdatedJson() { return updatedJson; }
    public String getComment() { return comment; }
    public Instant getCreatedAt() { return createdAt; }
}
