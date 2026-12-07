package com.bidready.ai.report.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.storage.SecureLocalVaultStorageService;
import com.bidready.ai.report.domain.ReportRecord;
import com.bidready.ai.report.domain.ReportType;
import com.bidready.ai.report.repository.ReportRepository;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CaseDocumentRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import com.bidready.ai.verification.service.VerificationWorkspaceService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates OpenPDF report generation, vault persistence with SHA-256 integrity,
 * RBAC enforcement, and report downloads.
 */
@Service
public class ReportService {

    private final VerificationCaseRepository caseRepository;
    private final VerificationWorkspaceService workspaceService;
    private final CaseDocumentRepository caseDocumentRepository;
    private final ReportRepository reportRepository;
    private final OpenPdfReportGenerator pdfGenerator;
    private final SecureLocalVaultStorageService storageService;
    private final UserRepository userRepository;
    private final AuditEventService auditEventService;
    private final AccessGuardService accessGuard;
    private final JdbcTemplate jdbcTemplate;

    public ReportService(
            VerificationCaseRepository caseRepository,
            VerificationWorkspaceService workspaceService,
            CaseDocumentRepository caseDocumentRepository,
            ReportRepository reportRepository,
            OpenPdfReportGenerator pdfGenerator,
            SecureLocalVaultStorageService storageService,
            UserRepository userRepository,
            AuditEventService auditEventService,
            AccessGuardService accessGuard,
            JdbcTemplate jdbcTemplate) {
        this.caseRepository = caseRepository;
        this.workspaceService = workspaceService;
        this.caseDocumentRepository = caseDocumentRepository;
        this.reportRepository = reportRepository;
        this.pdfGenerator = pdfGenerator;
        this.storageService = storageService;
        this.userRepository = userRepository;
        this.auditEventService = auditEventService;
        this.accessGuard = accessGuard;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional
    public ReportDto generatePdfReport(UUID caseId, ReportType reportType) {
        if (reportType == null || reportType == ReportType.AUDIT_PACKAGE_ZIP) {
            throw new BusinessConflictException("Select BIDDER_COMPLIANCE, PROCUREMENT_OFFICER, AUDIT_REPORT, or GAP_CLOSURE.");
        }
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        var workspace = workspaceService.getWorkspace(caseId);
        Map<UUID, String> docShaHashes = new HashMap<>();
        for (CaseDocument cd : caseDocumentRepository.findByVerificationCaseId(caseId)) {
            docShaHashes.put(cd.getDocumentVersion().getId(), cd.getDocumentVersion().getSha256Hash());
        }

        List<String> auditSummaries = jdbcTemplate.query(
                "SELECT action_type, entity_type, reason, event_timestamp FROM audit_events WHERE case_id = ? ORDER BY sequence_num DESC LIMIT 50",
                (rs, rowNum) -> rs.getString("action_type") + " [" + rs.getString("entity_type") + "] "
                        + (rs.getString("reason") != null ? rs.getString("reason") : "") + " @ " + rs.getObject("event_timestamp"),
                caseId
        );

        byte[] pdfBytes = pdfGenerator.generatePdf(reportType, workspace, docShaHashes, auditSummaries);
        var stored = storageService.storeReport(caseId, "pdf", pdfBytes);

        User actor = userRepository.findById(accessGuard.requireCurrentPrincipal().getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
        ReportRecord saved = reportRepository.save(new ReportRecord(
                vCase, reportType, stored.storageKey(), stored.sha256Hex(), actor));
        auditEventService.record("REPORT_GENERATED", "Report", saved.getId(), caseId,
                null, Map.of("reportType", reportType.name(), "sha256", stored.sha256Hex()),
                "Generated OpenPDF " + reportType + " report", null, null);
        return toDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<ReportDto> listReports(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());
        return reportRepository.findByVerificationCaseIdOrderByGeneratedAtDesc(caseId).stream().map(this::toDto).toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public ReportDownload downloadReport(UUID reportId) {
        ReportRecord rec = reportRepository.findWithGraphById(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Report not found: " + reportId));
        accessGuard.assertCanAccessOrganization(rec.getVerificationCase().getBidder().getOrganization().getId());

        byte[] bytes = storageService.read(rec.getStorageKey());
        String filename = rec.getVerificationCase().getCaseCode() + "_" + rec.getReportType().name().toLowerCase() + ".pdf";
        return new ReportDownload(bytes, filename, rec.getSha256Hash());
    }

    private ReportDto toDto(ReportRecord r) {
        return new ReportDto(
                r.getId(),
                r.getVerificationCase().getId(),
                r.getVerificationCase().getCaseCode(),
                r.getReportType(),
                r.getSha256Hash(),
                r.getGeneratedBy().getFullName(),
                r.getGeneratedAt()
        );
    }

    public record ReportDto(
            UUID id,
            UUID caseId,
            String caseCode,
            ReportType reportType,
            String sha256Hash,
            String generatedByName,
            Instant generatedAt
    ) {
    }

    public record ReportDownload(byte[] pdfBytes, String filename, String sha256Hash) {
    }
}
