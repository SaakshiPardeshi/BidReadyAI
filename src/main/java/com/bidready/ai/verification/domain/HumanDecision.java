package com.bidready.ai.verification.domain;

import com.bidready.ai.auth.domain.User;
import com.bidready.ai.tender.domain.TenderRequirement;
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
@Table(name = "human_decisions")
public class HumanDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision_scope", nullable = false, length = 25)
    private DecisionScope decisionScope;

    @Column(name = "previous_status", length = 40)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 40)
    private String newStatus;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "decided_by", nullable = false)
    private User decidedBy;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    protected HumanDecision() {
    }

    public HumanDecision(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            DecisionScope decisionScope,
            String previousStatus,
            String newStatus,
            String reason,
            User decidedBy) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.decisionScope = decisionScope;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.reason = reason;
        this.decidedBy = decidedBy;
    }

    @PrePersist
    void onCreate() {
        this.decidedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public DecisionScope getDecisionScope() { return decisionScope; }
    public String getPreviousStatus() { return previousStatus; }
    public String getNewStatus() { return newStatus; }
    public String getReason() { return reason; }
    public User getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
}
