package com.bidready.ai.audit.web;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.audit.service.AuditEventService.AuditEventDto;
import com.bidready.ai.audit.service.AuditEventService.AuditIntegrityReport;
import com.bidready.ai.audit.service.EvidenceLineageService;
import com.bidready.ai.audit.service.EvidenceLineageService.EvidenceLineageDto;
import com.bidready.ai.common.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditEventService auditEventService;
    private final EvidenceLineageService lineageService;

    public AuditController(AuditEventService auditEventService, EvidenceLineageService lineageService) {
        this.auditEventService = auditEventService;
        this.lineageService = lineageService;
    }

    @GetMapping
    public ApiResponse<Page<AuditEventDto>> listAll(@PageableDefault(size = 50) Pageable pageable) {
        return ApiResponse.ok(auditEventService.listAll(pageable));
    }

    @GetMapping("/verify-integrity")
    public ApiResponse<AuditIntegrityReport> verifyIntegrity() {
        return ApiResponse.ok(auditEventService.verifyChainIntegrity());
    }

    @GetMapping("/{caseId}")
    public ApiResponse<List<AuditEventDto>> listForCase(@PathVariable UUID caseId) {
        return ApiResponse.ok(auditEventService.listForCase(caseId));
    }

    @GetMapping("/{caseId}/lineage")
    public ApiResponse<List<EvidenceLineageDto>> getLineage(@PathVariable UUID caseId) {
        return ApiResponse.ok(lineageService.getLineageForCase(caseId));
    }
}
