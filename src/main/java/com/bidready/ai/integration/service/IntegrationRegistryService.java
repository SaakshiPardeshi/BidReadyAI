package com.bidready.ai.integration.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.integration.domain.IntegrationConfig;
import com.bidready.ai.integration.domain.IntegrationLog;
import com.bidready.ai.integration.domain.IntegrationMode;
import com.bidready.ai.integration.repository.IntegrationConfigRepository;
import com.bidready.ai.integration.repository.IntegrationLogRepository;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationRequest;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Registry & orchestration service for all 14 Layer-3 integration connectors.
 */
@Service
public class IntegrationRegistryService {

    private final IntegrationConfigRepository configRepository;
    private final IntegrationLogRepository logRepository;
    private final VerificationCaseRepository caseRepository;
    private final ResilientIntegrationExecutor executor;
    private final AuditEventService auditEventService;
    private final AccessGuardService accessGuard;
    private final Map<String, ExternalVerificationAdapter> adaptersByCode;

    public IntegrationRegistryService(
            IntegrationConfigRepository configRepository,
            IntegrationLogRepository logRepository,
            VerificationCaseRepository caseRepository,
            ResilientIntegrationExecutor executor,
            AuditEventService auditEventService,
            AccessGuardService accessGuard,
            List<ExternalVerificationAdapter> adapters) {
        this.configRepository = configRepository;
        this.logRepository = logRepository;
        this.caseRepository = caseRepository;
        this.executor = executor;
        this.auditEventService = auditEventService;
        this.accessGuard = accessGuard;
        this.adaptersByCode = adapters.stream()
                .collect(Collectors.toMap(a -> a.providerCode().toUpperCase(Locale.ROOT), Function.identity()));
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public List<IntegrationConfigDto> listConfigs() {
        return configRepository.findAllByOrderByProviderCodeAsc().stream().map(this::toConfigDto).toList();
    }

    @PreAuthorize("hasRole('SYSTEM_ADMIN')")
    @Transactional
    public IntegrationConfigDto updateConfig(String providerCode, UpdateConfigRequest req) {
        IntegrationConfig cfg = configRepository.findByProviderCodeIgnoreCase(providerCode)
                .orElseThrow(() -> new ResourceNotFoundException("Integration provider not found: " + providerCode));
        IntegrationMode prevMode = cfg.getMode();
        if (req.mode() != null) {
            cfg.setMode(req.mode());
        }
        if (req.endpointUrl() != null) {
            cfg.setEndpointUrl(req.endpointUrl().isBlank() ? null : req.endpointUrl().trim());
        }
        if (req.timeoutMs() != null) {
            cfg.setTimeoutMs(req.timeoutMs());
        }
        if (req.maxRetries() != null) {
            cfg.setMaxRetries(req.maxRetries());
        }
        if (req.rateLimitRpm() != null) {
            cfg.setRateLimitRpm(req.rateLimitRpm());
        }
        IntegrationConfig saved = configRepository.save(cfg);

        auditEventService.record("INTEGRATION_CONFIG_UPDATED", "IntegrationConfig", saved.getId(), null,
                Map.of("mode", prevMode.name()),
                Map.of("providerCode", saved.getProviderCode(), "mode", saved.getMode().name(),
                        "timeoutMs", saved.getTimeoutMs(), "maxRetries", saved.getMaxRetries()),
                "Updated integration configuration for " + saved.getProviderCode(), null, null);
        return toConfigDto(saved);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST')")
    @Transactional
    public IntegrationExecutionDto runVerification(String providerCode, RunVerificationRequest req) {
        IntegrationConfig cfg = configRepository.findByProviderCodeIgnoreCase(providerCode)
                .orElseThrow(() -> new ResourceNotFoundException("Integration provider not found: " + providerCode));
        if (req.caseId() != null) {
            VerificationCase vCase = caseRepository.findWithGraphById(req.caseId())
                    .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + req.caseId()));
            accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());
        }

        ExternalVerificationAdapter adapter = adaptersByCode.get(cfg.getProviderCode().toUpperCase(Locale.ROOT));
        var outcome = executor.execute(adapter, cfg, new AdapterVerificationRequest(
                req.caseId(), req.identifier(), req.legalName(),
                req.parameters() != null ? req.parameters() : Map.of()));

        String reqSummary = cfg.getProviderCode() + " verify [" + (req.identifier() != null ? req.identifier() : "-") + "]";
        IntegrationLog savedLog = logRepository.save(new IntegrationLog(
                cfg.getProviderCode(),
                req.caseId(),
                reqSummary.length() > 250 ? reqSummary.substring(0, 250) : reqSummary,
                outcome.verificationLabel(),
                outcome.httpStatus(),
                outcome.latencyMs(),
                outcome.verified(),
                outcome.errorMessage()
        ));

        auditEventService.record("EXTERNAL_INTEGRATION_ATTEMPT", "IntegrationLog", savedLog.getId(), req.caseId(),
                null, Map.of("providerCode", cfg.getProviderCode(), "label", outcome.verificationLabel().name(),
                        "verified", outcome.verified(), "attemptsUsed", outcome.attemptsUsed(), "httpStatus", outcome.httpStatus()),
                outcome.summary(), null, null);

        return new IntegrationExecutionDto(
                savedLog.getId(),
                cfg.getProviderCode(),
                cfg.getDisplayName(),
                outcome.verificationLabel(),
                outcome.verified(),
                outcome.httpStatus(),
                outcome.latencyMs(),
                outcome.attemptsUsed(),
                outcome.summary(),
                outcome.details(),
                savedLog.getExecutedAt()
        );
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR')")
    @Transactional(readOnly = true)
    public List<IntegrationLogDto> listLogs(UUID caseId) {
        List<IntegrationLog> logs = caseId != null
                ? logRepository.findByCaseIdOrderByExecutedAtDesc(caseId)
                : logRepository.findTop50ByOrderByExecutedAtDesc();
        return logs.stream().map(this::toLogDto).toList();
    }

    private IntegrationConfigDto toConfigDto(IntegrationConfig c) {
        return new IntegrationConfigDto(
                c.getId(), c.getProviderCode(), c.getDisplayName(), c.getMode(),
                c.getEndpointUrl(), c.getTimeoutMs(), c.getMaxRetries(), c.getRateLimitRpm(), c.getUpdatedAt());
    }

    private IntegrationLogDto toLogDto(IntegrationLog l) {
        return new IntegrationLogDto(
                l.getId(), l.getProviderCode(), l.getCaseId(), l.getRequestSummary(),
                l.getVerificationLabel(), l.getHttpStatus(), l.getLatencyMs(), l.isSuccess(),
                l.getErrorMessage(), l.getExecutedAt());
    }

    public record UpdateConfigRequest(
            IntegrationMode mode,
            String endpointUrl,
            Integer timeoutMs,
            Integer maxRetries,
            Integer rateLimitRpm
    ) {
    }

    public record RunVerificationRequest(
            UUID caseId,
            String identifier,
            String legalName,
            Map<String, String> parameters
    ) {
    }

    public record IntegrationConfigDto(
            UUID id, String providerCode, String displayName, IntegrationMode mode,
            String endpointUrl, int timeoutMs, int maxRetries, int rateLimitRpm, Instant updatedAt
    ) {
    }

    public record IntegrationExecutionDto(
            UUID logId, String providerCode, String displayName, VerificationLabel verificationLabel,
            boolean verified, int httpStatus, long latencyMs, int attemptsUsed,
            String summary, Map<String, Object> details, Instant executedAt
    ) {
    }

    public record IntegrationLogDto(
            UUID id, String providerCode, UUID caseId, String requestSummary,
            VerificationLabel verificationLabel, Integer httpStatus, Long latencyMs,
            boolean success, String errorMessage, Instant executedAt
    ) {
    }
}
