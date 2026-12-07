package com.bidready.ai.verification.domain;

import com.bidready.ai.document.domain.DocumentVersion;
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
@Table(name = "cross_document_checks")
public class CrossDocumentCheck {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @Column(name = "check_code", nullable = false, length = 60)
    private String checkCode;

    @Column(name = "field_name", nullable = false, length = 80)
    private String fieldName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "left_doc_ver_id")
    private DocumentVersion leftDocVersion;

    @Column(name = "left_value", columnDefinition = "TEXT")
    private String leftValue;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "right_doc_ver_id")
    private DocumentVersion rightDocVersion;

    @Column(name = "right_value", columnDefinition = "TEXT")
    private String rightValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_status", nullable = false, length = 30)
    private CrossDocMatchStatus matchStatus;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "resolved_by_human", nullable = false)
    private boolean resolvedByHuman = false;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    protected CrossDocumentCheck() {
    }

    public CrossDocumentCheck(
            VerificationCase verificationCase,
            String checkCode,
            String fieldName,
            DocumentVersion leftDocVersion,
            String leftValue,
            DocumentVersion rightDocVersion,
            String rightValue,
            CrossDocMatchStatus matchStatus,
            String explanation) {
        this.verificationCase = verificationCase;
        this.checkCode = checkCode;
        this.fieldName = fieldName;
        this.leftDocVersion = leftDocVersion;
        this.leftValue = leftValue;
        this.rightDocVersion = rightDocVersion;
        this.rightValue = rightValue;
        this.matchStatus = matchStatus;
        this.explanation = explanation;
        this.resolvedByHuman = false;
        this.checkedAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        if (this.checkedAt == null) {
            this.checkedAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public String getCheckCode() { return checkCode; }
    public String getFieldName() { return fieldName; }
    public DocumentVersion getLeftDocVersion() { return leftDocVersion; }
    public String getLeftValue() { return leftValue; }
    public DocumentVersion getRightDocVersion() { return rightDocVersion; }
    public String getRightValue() { return rightValue; }
    public CrossDocMatchStatus getMatchStatus() { return matchStatus; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public boolean isResolvedByHuman() { return resolvedByHuman; }
    public void setResolvedByHuman(boolean resolvedByHuman) { this.resolvedByHuman = resolvedByHuman; }
    public Instant getCheckedAt() { return checkedAt; }
}
