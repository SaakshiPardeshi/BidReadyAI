package com.bidready.ai.dashboard.domain;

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
@Table(name = "verification_roi_metrics")
public class VerificationRoiMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @Enumerated(EnumType.STRING)
    @Column(name = "measurement_type", nullable = false, length = 30)
    private RoiMeasurementType measurementType = RoiMeasurementType.MEASURED_ASSISTED;

    @Column(name = "manual_baseline_seconds")
    private Long manualBaselineSeconds;

    @Column(name = "assisted_total_seconds")
    private Long assistedTotalSeconds;

    @Column(name = "documents_processed", nullable = false)
    private int documentsProcessed;

    @Column(name = "requirements_checked", nullable = false)
    private int requirementsChecked;

    @Column(name = "cross_checks_run", nullable = false)
    private int crossChecksRun;

    @Column(name = "discrepancies_detected", nullable = false)
    private int discrepanciesDetected;

    @Column(name = "manual_interventions", nullable = false)
    private int manualInterventions;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected VerificationRoiMetric() {
    }

    public VerificationRoiMetric(
            VerificationCase verificationCase,
            RoiMeasurementType measurementType,
            Long manualBaselineSeconds,
            Long assistedTotalSeconds,
            int documentsProcessed,
            int requirementsChecked,
            int crossChecksRun,
            int discrepanciesDetected,
            int manualInterventions) {
        this.verificationCase = verificationCase;
        this.measurementType = measurementType;
        this.manualBaselineSeconds = manualBaselineSeconds;
        this.assistedTotalSeconds = assistedTotalSeconds;
        this.documentsProcessed = documentsProcessed;
        this.requirementsChecked = requirementsChecked;
        this.crossChecksRun = crossChecksRun;
        this.discrepanciesDetected = discrepanciesDetected;
        this.manualInterventions = manualInterventions;
    }

    @PrePersist
    void onCreate() {
        this.recordedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public RoiMeasurementType getMeasurementType() { return measurementType; }
    public Long getManualBaselineSeconds() { return manualBaselineSeconds; }
    public Long getAssistedTotalSeconds() { return assistedTotalSeconds; }
    public int getDocumentsProcessed() { return documentsProcessed; }
    public int getRequirementsChecked() { return requirementsChecked; }
    public int getCrossChecksRun() { return crossChecksRun; }
    public int getDiscrepanciesDetected() { return discrepanciesDetected; }
    public int getManualInterventions() { return manualInterventions; }
    public Instant getRecordedAt() { return recordedAt; }
}
