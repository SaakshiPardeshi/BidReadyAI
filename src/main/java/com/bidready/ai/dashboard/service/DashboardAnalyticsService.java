package com.bidready.ai.dashboard.service;

import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.document.service.DocumentFreshnessService;
import com.bidready.ai.document.service.DocumentFreshnessService.FreshnessAlertDto;
import com.bidready.ai.document.service.DocumentFreshnessService.FreshnessStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Live PostgreSQL analytics service backing DashboardView and /api/dashboard/analytics.
 * Scopes metrics to the bidder's organization for BIDDER users and shows full workload
 * to procurement officers, analysts, auditors, and admins. Never fabricates figures.
 */
@Service
public class DashboardAnalyticsService {

    private final JdbcTemplate jdbcTemplate;
    private final DocumentFreshnessService freshnessService;
    private final AccessGuardService accessGuard;

    public DashboardAnalyticsService(
            JdbcTemplate jdbcTemplate,
            DocumentFreshnessService freshnessService,
            AccessGuardService accessGuard) {
        this.jdbcTemplate = jdbcTemplate;
        this.freshnessService = freshnessService;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public DashboardMetricsDto getLiveMetrics() {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        UUID orgScope = accessGuard.isPrivilegedEvaluatorOrAdmin(principal) ? null : principal.getOrganizationId();

        long totalTenders = count("SELECT COUNT(*) FROM tenders");
        long activeCases = orgScope == null
                ? count("SELECT COUNT(*) FROM verification_cases WHERE status <> 'ARCHIVED'")
                : count("SELECT COUNT(*) FROM verification_cases vc JOIN bidders b ON b.id = vc.bidder_id WHERE b.organization_id = ? AND vc.status <> 'ARCHIVED'", orgScope);

        long pendingReviews = orgScope == null
                ? count("SELECT COUNT(*) FROM verification_cases WHERE status IN ('REVIEW_REQUIRED','CLARIFICATION_REQUESTED')")
                : count("SELECT COUNT(*) FROM verification_cases vc JOIN bidders b ON b.id = vc.bidder_id WHERE b.organization_id = ? AND vc.status IN ('REVIEW_REQUIRED','CLARIFICATION_REQUESTED')", orgScope);

        Map<String, Long> complianceBreakdown = new LinkedHashMap<>();
        String compSql = orgScope == null
                ? "SELECT status, COUNT(*) AS cnt FROM verification_results GROUP BY status"
                : "SELECT vr.status, COUNT(*) AS cnt FROM verification_results vr JOIN verification_cases vc ON vc.id = vr.case_id JOIN bidders b ON b.id = vc.bidder_id WHERE b.organization_id = ? GROUP BY vr.status";
        if (orgScope == null) {
            jdbcTemplate.query(compSql, rs -> { complianceBreakdown.put(rs.getString("status"), rs.getLong("cnt")); });
        } else {
            jdbcTemplate.query(compSql, rs -> { complianceBreakdown.put(rs.getString("status"), rs.getLong("cnt")); }, orgScope);
        }

        long verifiedRequirements = complianceBreakdown.getOrDefault("VERIFIED_COMPLIANT", 0L);
        long missingEvidence = complianceBreakdown.getOrDefault("MISSING_EVIDENCE", 0L);

        Map<String, Long> riskSeverityBreakdown = new LinkedHashMap<>();
        String riskSql = orgScope == null
                ? "SELECT severity, COUNT(*) AS cnt FROM risk_assessments GROUP BY severity"
                : "SELECT ra.severity, COUNT(*) AS cnt FROM risk_assessments ra JOIN verification_cases vc ON vc.id = ra.case_id JOIN bidders b ON b.id = vc.bidder_id WHERE b.organization_id = ? GROUP BY ra.severity";
        if (orgScope == null) {
            jdbcTemplate.query(riskSql, rs -> { riskSeverityBreakdown.put(rs.getString("severity"), rs.getLong("cnt")); });
        } else {
            jdbcTemplate.query(riskSql, rs -> { riskSeverityBreakdown.put(rs.getString("severity"), rs.getLong("cnt")); }, orgScope);
        }

        long criticalRisks = riskSeverityBreakdown.getOrDefault("CRITICAL", 0L);
        BigDecimal avgScore = orgScope == null
                ? jdbcTemplate.queryForObject("SELECT COALESCE(AVG(overall_score), 0) FROM verification_cases WHERE overall_score IS NOT NULL", BigDecimal.class)
                : jdbcTemplate.queryForObject("SELECT COALESCE(AVG(vc.overall_score), 0) FROM verification_cases vc JOIN bidders b ON b.id = vc.bidder_id WHERE b.organization_id = ? AND vc.overall_score IS NOT NULL", BigDecimal.class, orgScope);
        BigDecimal avgRounded = avgScore != null ? avgScore.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;

        List<FreshnessAlertDto> freshnessAlerts = freshnessService.evaluateFreshness(LocalDate.now());
        long expiringOrExpiredDocs = freshnessAlerts.stream()
                .filter(a -> a.status() == FreshnessStatus.EXPIRED || a.status() == FreshnessStatus.EXPIRING_SOON_30D)
                .count();

        long simulatedIntegrations = count("SELECT COUNT(*) FROM integration_configs WHERE mode = 'DEMO_SIMULATED'");

        return new DashboardMetricsDto(
                totalTenders,
                activeCases,
                pendingReviews,
                verifiedRequirements,
                missingEvidence,
                criticalRisks,
                expiringOrExpiredDocs,
                avgRounded,
                simulatedIntegrations,
                complianceBreakdown,
                riskSeverityBreakdown,
                freshnessAlerts
        );
    }

    private long count(String sql, Object... args) {
        Long val = args.length == 0
                ? jdbcTemplate.queryForObject(sql, Long.class)
                : jdbcTemplate.queryForObject(sql, Long.class, args);
        return val != null ? val : 0L;
    }

    public record DashboardMetricsDto(
            long totalTenders,
            long activeCases,
            long pendingReviews,
            long verifiedRequirements,
            long missingEvidence,
            long criticalRisks,
            long expiringOrExpiredDocs,
            BigDecimal averageComplianceScore,
            long simulatedIntegrations,
            Map<String, Long> complianceStatusCounts,
            Map<String, Long> riskSeverityCounts,
            List<FreshnessAlertDto> documentFreshnessAlerts
    ) {
    }
}
