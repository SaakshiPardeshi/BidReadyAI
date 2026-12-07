package com.bidready.ai.dashboard.service;

import com.bidready.ai.dashboard.domain.RoiMeasurementType;
import com.bidready.ai.dashboard.domain.VerificationRoiMetric;
import com.bidready.ai.dashboard.repository.VerificationRoiMetricRepository;
import com.bidready.ai.verification.domain.VerificationCase;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Records actual measured system execution counts & latency for each verification run.
 * Never fabricates savings; manual baseline column stays NULL unless explicitly supplied.
 */
@Service
public class RoiMetricsService {

    private final VerificationRoiMetricRepository roiRepository;

    public RoiMetricsService(VerificationRoiMetricRepository roiRepository) {
        this.roiRepository = roiRepository;
    }

    @Transactional
    public VerificationRoiMetric recordMeasuredEvaluation(
            VerificationCase vCase,
            long assistedSeconds,
            int documentsProcessed,
            int requirementsChecked,
            int crossChecksRun,
            int discrepanciesDetected,
            int manualInterventions) {
        return roiRepository.save(new VerificationRoiMetric(
                vCase,
                RoiMeasurementType.MEASURED_ASSISTED,
                null,
                assistedSeconds,
                documentsProcessed,
                requirementsChecked,
                crossChecksRun,
                discrepanciesDetected,
                manualInterventions
        ));
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public RoiSummaryDto getSummary() {
        List<VerificationRoiMetric> rows = roiRepository.findTop50ByOrderByRecordedAtDesc();
        long totalReqs = rows.stream().mapToLong(VerificationRoiMetric::getRequirementsChecked).sum();
        long totalDocs = rows.stream().mapToLong(VerificationRoiMetric::getDocumentsProcessed).sum();
        long totalChecks = rows.stream().mapToLong(VerificationRoiMetric::getCrossChecksRun).sum();
        long totalDiscrepancies = rows.stream().mapToLong(VerificationRoiMetric::getDiscrepanciesDetected).sum();
        long totalManual = rows.stream().mapToLong(VerificationRoiMetric::getManualInterventions).sum();
        double avgSeconds = rows.stream()
                .filter(r -> r.getAssistedTotalSeconds() != null)
                .mapToLong(VerificationRoiMetric::getAssistedTotalSeconds)
                .average().orElse(0.0);

        List<RoiRecordDto> recent = rows.stream()
                .map(r -> new RoiRecordDto(
                        r.getId(),
                        r.getVerificationCase().getId(),
                        r.getVerificationCase().getCaseCode(),
                        r.getMeasurementType(),
                        r.getAssistedTotalSeconds(),
                        r.getDocumentsProcessed(),
                        r.getRequirementsChecked(),
                        r.getCrossChecksRun(),
                        r.getDiscrepanciesDetected(),
                        r.getManualInterventions(),
                        r.getRecordedAt()
                )).toList();

        return new RoiSummaryDto(
                rows.size(), totalDocs, totalReqs, totalChecks, totalDiscrepancies, totalManual, avgSeconds, recent);
    }

    public record RoiRecordDto(
            UUID id,
            UUID caseId,
            String caseCode,
            RoiMeasurementType measurementType,
            Long assistedTotalSeconds,
            int documentsProcessed,
            int requirementsChecked,
            int crossChecksRun,
            int discrepanciesDetected,
            int manualInterventions,
            Instant recordedAt
    ) {
    }

    public record RoiSummaryDto(
            int totalMeasuredRuns,
            long totalDocumentsProcessed,
            long totalRequirementsChecked,
            long totalCrossChecksRun,
            long totalDiscrepanciesDetected,
            long totalManualReviewItems,
            double averageAssistedSeconds,
            List<RoiRecordDto> recentRuns
    ) {
    }
}
