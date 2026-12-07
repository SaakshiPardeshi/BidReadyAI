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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gap_closure_items")
public class GapClosureItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @Column(name = "missing_or_weak_item", nullable = false, length = 255)
    private String missingOrWeakItem;

    @Column(name = "clause_reference", length = 100)
    private String clauseReference;

    @Column(name = "why_required", nullable = false, columnDefinition = "TEXT")
    private String whyRequired;

    @Column(name = "action_required", nullable = false, columnDefinition = "TEXT")
    private String actionRequired;

    @Column(name = "where_to_obtain", length = 255)
    private String whereToObtain;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActionPriority priority;

    private Instant deadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "progress_status", nullable = false, length = 25)
    private GapClosureStatus progressStatus = GapClosureStatus.OPEN;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GapClosureItem() {
    }

    public GapClosureItem(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            String missingOrWeakItem,
            String clauseReference,
            String whyRequired,
            String actionRequired,
            String whereToObtain,
            ActionPriority priority,
            Instant deadline) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.missingOrWeakItem = missingOrWeakItem;
        this.clauseReference = clauseReference;
        this.whyRequired = whyRequired;
        this.actionRequired = actionRequired;
        this.whereToObtain = whereToObtain;
        this.priority = priority;
        this.deadline = deadline;
        this.progressStatus = GapClosureStatus.OPEN;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public String getMissingOrWeakItem() { return missingOrWeakItem; }
    public String getClauseReference() { return clauseReference; }
    public String getWhyRequired() { return whyRequired; }
    public String getActionRequired() { return actionRequired; }
    public String getWhereToObtain() { return whereToObtain; }
    public ActionPriority getPriority() { return priority; }
    public Instant getDeadline() { return deadline; }
    public GapClosureStatus getProgressStatus() { return progressStatus; }
    public void setProgressStatus(GapClosureStatus progressStatus) { this.progressStatus = progressStatus; }
    public Instant getUpdatedAt() { return updatedAt; }
}
