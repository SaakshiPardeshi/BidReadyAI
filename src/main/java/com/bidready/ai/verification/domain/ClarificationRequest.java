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
@Table(name = "clarification_requests")
public class ClarificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private User requestedBy;

    @Column(nullable = false, length = 255)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(name = "due_at")
    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private ClarificationStatus status = ClarificationStatus.OPEN;

    @Column(name = "bidder_response", columnDefinition = "TEXT")
    private String bidderResponse;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ClarificationRequest() {
    }

    public ClarificationRequest(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            User requestedBy,
            String subject,
            String message,
            Instant dueAt) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.requestedBy = requestedBy;
        this.subject = subject;
        this.message = message;
        this.dueAt = dueAt;
        this.status = ClarificationStatus.OPEN;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public User getRequestedBy() { return requestedBy; }
    public String getSubject() { return subject; }
    public String getMessage() { return message; }
    public Instant getDueAt() { return dueAt; }
    public ClarificationStatus getStatus() { return status; }
    public void setStatus(ClarificationStatus status) { this.status = status; }
    public String getBidderResponse() { return bidderResponse; }
    public void setBidderResponse(String bidderResponse) { this.bidderResponse = bidderResponse; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
