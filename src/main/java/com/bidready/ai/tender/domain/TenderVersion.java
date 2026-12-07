package com.bidready.ai.tender.domain;

import com.bidready.ai.auth.domain.User;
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
@Table(name = "tender_versions")
public class TenderVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tender_id", nullable = false)
    private Tender tender;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "submission_deadline")
    private Instant submissionDeadline;

    @Column(name = "mse_exemption_allowed", nullable = false)
    private boolean mseExemptionAllowed = false;

    @Column(name = "startup_exemption_allowed", nullable = false)
    private boolean startupExemptionAllowed = false;

    @Column(name = "mii_preference_applicable", nullable = false)
    private boolean miiPreferenceApplicable = false;

    @Column(name = "source_document_id")
    private UUID sourceDocumentId;

    @Column(name = "change_summary", columnDefinition = "TEXT")
    private String changeSummary;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TenderVersion() {
    }

    public TenderVersion(
            Tender tender,
            int versionNumber,
            Instant submissionDeadline,
            boolean mseExemptionAllowed,
            boolean startupExemptionAllowed,
            boolean miiPreferenceApplicable,
            String changeSummary,
            User createdBy) {
        this.tender = tender;
        this.versionNumber = versionNumber;
        this.submissionDeadline = submissionDeadline;
        this.mseExemptionAllowed = mseExemptionAllowed;
        this.startupExemptionAllowed = startupExemptionAllowed;
        this.miiPreferenceApplicable = miiPreferenceApplicable;
        this.changeSummary = changeSummary;
        this.active = true;
        this.createdBy = createdBy;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Tender getTender() { return tender; }
    public int getVersionNumber() { return versionNumber; }
    public Instant getSubmissionDeadline() { return submissionDeadline; }
    public boolean isMseExemptionAllowed() { return mseExemptionAllowed; }
    public boolean isStartupExemptionAllowed() { return startupExemptionAllowed; }
    public boolean isMiiPreferenceApplicable() { return miiPreferenceApplicable; }
    public UUID getSourceDocumentId() { return sourceDocumentId; }
    public void setSourceDocumentId(UUID sourceDocumentId) { this.sourceDocumentId = sourceDocumentId; }
    public String getChangeSummary() { return changeSummary; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
