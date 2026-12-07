package com.bidready.ai.verification.domain;

import com.bidready.ai.auth.domain.User;
import com.bidready.ai.tender.domain.TenderRequirement;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "officer_comments")
public class OfficerComment {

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
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(name = "comment_text", nullable = false, columnDefinition = "TEXT")
    private String commentText;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OfficerComment() {
    }

    public OfficerComment(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            User author,
            String commentText) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.author = author;
        this.commentText = commentText;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public User getAuthor() { return author; }
    public String getCommentText() { return commentText; }
    public Instant getCreatedAt() { return createdAt; }
}
