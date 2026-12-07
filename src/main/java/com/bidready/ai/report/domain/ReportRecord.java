package com.bidready.ai.report.domain;

import com.bidready.ai.auth.domain.User;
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
@Table(name = "reports")
public class ReportRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @Enumerated(EnumType.STRING)
    @Column(name = "report_type", nullable = false, length = 30)
    private ReportType reportType;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "sha256_hash", nullable = false, length = 64)
    private String sha256Hash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "generated_by", nullable = false)
    private User generatedBy;

    @Column(name = "generated_at", nullable = false, updatable = false)
    private Instant generatedAt;

    protected ReportRecord() {
    }

    public ReportRecord(
            VerificationCase verificationCase,
            ReportType reportType,
            String storageKey,
            String sha256Hash,
            User generatedBy) {
        this.verificationCase = verificationCase;
        this.reportType = reportType;
        this.storageKey = storageKey;
        this.sha256Hash = sha256Hash;
        this.generatedBy = generatedBy;
    }

    @PrePersist
    void onCreate() {
        this.generatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public ReportType getReportType() { return reportType; }
    public String getStorageKey() { return storageKey; }
    public String getSha256Hash() { return sha256Hash; }
    public User getGeneratedBy() { return generatedBy; }
    public Instant getGeneratedAt() { return generatedAt; }
}
