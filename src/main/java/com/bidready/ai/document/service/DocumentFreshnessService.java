package com.bidready.ai.document.service;

import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.document.domain.Document;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.repository.DocumentRepository;
import com.bidready.ai.document.repository.DocumentVersionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Evaluates vault documents for expiry, upcoming renewal windows, outdated financial years,
 * and unconfirmed validity on expiry-sensitive certificates.
 */
@Service
public class DocumentFreshnessService {

    private static final Set<String> EXPIRY_SENSITIVE_TYPES = Set.of(
            "ISO_CERT", "BIS_CERT", "OEM_AUTH", "EPFO_CERT", "ESIC_CERT", "NSIC_CERT");

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final AccessGuardService accessGuard;

    public DocumentFreshnessService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            AccessGuardService accessGuard) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<FreshnessAlertDto> evaluateFreshness(LocalDate referenceDate) {
        LocalDate ref = referenceDate != null ? referenceDate : LocalDate.now();
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        UUID orgScope = accessGuard.isPrivilegedEvaluatorOrAdmin(principal) ? null : principal.getOrganizationId();

        List<Document> docs = documentRepository.searchDocuments(orgScope, null, null, PageRequest.of(0, 200)).getContent();
        List<FreshnessAlertDto> alerts = new ArrayList<>();

        for (Document doc : docs) {
            DocumentVersion latest = versionRepository
                    .findByDocumentIdAndVersionNumber(doc.getId(), doc.getCurrentVersion())
                    .orElse(null);
            if (latest == null) {
                continue;
            }
            FreshnessState state = classify(doc.getDocumentType(), latest, ref);
            alerts.add(new FreshnessAlertDto(
                    doc.getId(), doc.getTitle(), doc.getDocumentType(), latest.getVersionNumber(),
                    latest.getExpiryDate(), latest.getFinancialYear(), state.status(), state.message()));
        }
        return alerts;
    }

    private FreshnessState classify(String docType, DocumentVersion dv, LocalDate ref) {
        if (dv.getExpiryDate() != null) {
            long daysRemaining = ChronoUnit.DAYS.between(ref, dv.getExpiryDate());
            if (daysRemaining < 0) {
                return new FreshnessState(FreshnessStatus.EXPIRED,
                        "Expired " + Math.abs(daysRemaining) + " day(s) ago on " + dv.getExpiryDate() + ". Renewal required.");
            }
            if (daysRemaining <= 30) {
                return new FreshnessState(FreshnessStatus.EXPIRING_SOON_30D,
                        "Expires in " + daysRemaining + " day(s) on " + dv.getExpiryDate() + ". Plan immediate renewal.");
            }
            if (daysRemaining <= 60) {
                return new FreshnessState(FreshnessStatus.EXPIRING_60D,
                        "Expires in " + daysRemaining + " day(s) on " + dv.getExpiryDate() + ".");
            }
            return new FreshnessState(FreshnessStatus.FRESH, "Valid until " + dv.getExpiryDate() + ".");
        }

        if (dv.getFinancialYear() != null && dv.getFinancialYear().length() >= 4) {
            try {
                int startYear = Integer.parseInt(dv.getFinancialYear().substring(0, 4));
                if (startYear < ref.getYear() - 3) {
                    return new FreshnessState(FreshnessStatus.OUTDATED_FY,
                            "Financial year " + dv.getFinancialYear() + " is older than 3 years; recent FY evidence may be required.");
                }
            } catch (NumberFormatException ignored) {
            }
        }

        if (EXPIRY_SENSITIVE_TYPES.contains(docType.toUpperCase())) {
            return new FreshnessState(FreshnessStatus.UNCONFIRMED_VALIDITY,
                    "Certificate type " + docType + " has no recorded expiry date; validity cannot be confirmed.");
        }
        return new FreshnessState(FreshnessStatus.FRESH, "No expiry issues detected.");
    }

    public enum FreshnessStatus {
        EXPIRED,
        EXPIRING_SOON_30D,
        EXPIRING_60D,
        OUTDATED_FY,
        UNCONFIRMED_VALIDITY,
        FRESH
    }

    private record FreshnessState(FreshnessStatus status, String message) {
    }

    public record FreshnessAlertDto(
            UUID documentId, String title, String documentType, int versionNumber,
            LocalDate expiryDate, String financialYear, FreshnessStatus status, String message
    ) {
    }
}
