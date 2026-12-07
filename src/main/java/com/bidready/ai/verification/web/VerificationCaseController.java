package com.bidready.ai.verification.web;

import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.copilot.service.GroundedCopilotService;
import com.bidready.ai.copilot.service.GroundedCopilotService.CopilotAnswer;
import com.bidready.ai.risk.domain.GapClosureStatus;
import com.bidready.ai.risk.service.RiskAndGapService;
import com.bidready.ai.risk.service.RiskAndGapService.GapClosureDto;
import com.bidready.ai.risk.service.RiskAndGapService.RiskAndGapBundle;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService.CrossDocumentCheckDto;
import com.bidready.ai.verification.service.VerificationCaseService;
import com.bidready.ai.verification.web.VerificationDtos.CaseDocumentDto;
import com.bidready.ai.verification.web.VerificationDtos.CaseSummaryDto;
import com.bidready.ai.verification.web.VerificationDtos.ComplianceDashboardDto;
import com.bidready.ai.verification.web.VerificationDtos.CreateCaseRequest;
import com.bidready.ai.verification.web.VerificationDtos.LinkDocumentRequest;
import com.bidready.ai.verification.web.VerificationDtos.VerificationResultDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class VerificationCaseController {

    private final VerificationCaseService caseService;
    private final CrossDocumentCheckService crossDocService;
    private final RiskAndGapService riskAndGapService;
    private final GroundedCopilotService copilotService;

    public VerificationCaseController(
            VerificationCaseService caseService,
            CrossDocumentCheckService crossDocService,
            RiskAndGapService riskAndGapService,
            GroundedCopilotService copilotService) {
        this.caseService = caseService;
        this.crossDocService = crossDocService;
        this.riskAndGapService = riskAndGapService;
        this.copilotService = copilotService;
    }

    @GetMapping("/verification-cases")
    public ApiResponse<Page<CaseSummaryDto>> listCases(@PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(caseService.listCases(pageable));
    }

    @PostMapping("/verification-cases")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CaseSummaryDto> createCase(@Valid @RequestBody CreateCaseRequest req) {
        return ApiResponse.created(caseService.createCase(req), "Verification case created");
    }

    @PostMapping("/verification-cases/{id}/documents")
    public ApiResponse<CaseDocumentDto> linkDocument(
            @PathVariable UUID id,
            @Valid @RequestBody LinkDocumentRequest req) {
        return ApiResponse.ok(caseService.linkDocument(id, req));
    }

    @PostMapping("/verification-cases/{id}/run")
    public ApiResponse<ComplianceDashboardDto> runEvaluation(@PathVariable UUID id) {
        return ApiResponse.ok(caseService.runComplianceEvaluation(id));
    }

    @GetMapping("/verification-cases/{id}")
    public ApiResponse<ComplianceDashboardDto> getCase(@PathVariable UUID id) {
        return ApiResponse.ok(caseService.getDashboard(id));
    }

    @GetMapping("/compliance/{caseId}/dashboard")
    public ApiResponse<ComplianceDashboardDto> getComplianceDashboard(@PathVariable UUID caseId) {
        return ApiResponse.ok(caseService.getDashboard(caseId));
    }

    @GetMapping("/compliance/{caseId}/results")
    public ApiResponse<List<VerificationResultDto>> getResults(@PathVariable UUID caseId) {
        return ApiResponse.ok(caseService.getDashboard(caseId).results());
    }

    @PostMapping("/verification-cases/{id}/cross-checks/run")
    public ApiResponse<List<CrossDocumentCheckDto>> runCrossChecks(@PathVariable UUID id) {
        return ApiResponse.ok(crossDocService.runChecksForCase(id));
    }

    @GetMapping("/compliance/{caseId}/cross-checks")
    public ApiResponse<List<CrossDocumentCheckDto>> listCrossChecks(@PathVariable UUID caseId) {
        return ApiResponse.ok(crossDocService.listChecksForCase(caseId));
    }

    @PatchMapping("/verification-cases/cross-checks/{checkId}/resolve")
    public ApiResponse<CrossDocumentCheckDto> resolveCrossCheck(
            @PathVariable UUID checkId,
            @RequestParam(defaultValue = "true") boolean resolved,
            @RequestParam(required = false) String note) {
        return ApiResponse.ok(crossDocService.resolveCheck(checkId, resolved, note));
    }

    @GetMapping("/compliance/{caseId}/risks")
    public ApiResponse<RiskAndGapBundle> getRisksAndGaps(@PathVariable UUID caseId) {
        return ApiResponse.ok(riskAndGapService.getBundle(caseId));
    }

    @GetMapping("/compliance/{caseId}/gaps")
    public ApiResponse<List<GapClosureDto>> getGaps(@PathVariable UUID caseId) {
        return ApiResponse.ok(riskAndGapService.getBundle(caseId).gapClosureItems());
    }

    @PatchMapping("/compliance/gaps/{gapId}/status")
    public ApiResponse<GapClosureDto> updateGapStatus(
            @PathVariable UUID gapId,
            @RequestParam GapClosureStatus status) {
        return ApiResponse.ok(riskAndGapService.updateGapStatus(gapId, status));
    }

    @PostMapping("/verification-cases/{id}/copilot/ask")
    public ApiResponse<CopilotAnswer> askCopilot(
            @PathVariable UUID id,
            @RequestBody CopilotQuestionRequest req) {
        return ApiResponse.ok(copilotService.askQuestion(id, req.question()));
    }

    public record CopilotQuestionRequest(@jakarta.validation.constraints.NotBlank String question) {
    }
}
