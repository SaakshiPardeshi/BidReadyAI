package com.bidready.ai.risk.domain;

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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "recommendations")
public class Recommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @Column(name = "problem_summary", nullable = false, columnDefinition = "TEXT")
    private String problemSummary;

    @Column(name = "action_text", nullable = false, columnDefinition = "TEXT")
    private String actionText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActionPriority priority;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "owner_role", length = 40)
    private String ownerRole;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "progress_status", nullable = false, length = 25)
    private RecommendationStatus progressStatus = RecommendationStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Recommendation() {
    }

    public Recommendation(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            String problemSummary,
            String actionText,
            ActionPriority priority,
            String explanation,
            String ownerRole,
            LocalDate dueDate) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.problemSummary = problemSummary;
        this.actionText = actionText;
        this.priority = priority;
        this.explanation = explanation;
        this.ownerRole = ownerRole;
        this.dueDate = dueDate;
        this.progressStatus = RecommendationStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public String getProblemSummary() { return problemSummary; }
    public String getActionText() { return actionText; }
    public ActionPriority getPriority() { return priority; }
    public String getExplanation() { return explanation; }
    public String getOwnerRole() { return ownerRole; }
    public LocalDate getDueDate() { return dueDate; }
    public RecommendationStatus getProgressStatus() { return progressStatus; }
    public void setProgressStatus(RecommendationStatus progressStatus) { this.progressStatus = progressStatus; }
    public Instant getCreatedAt() { return createdAt; }
}
