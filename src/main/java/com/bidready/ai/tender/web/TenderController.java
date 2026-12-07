package com.bidready.ai.tender.web;

import com.bidready.ai.ai.service.AiTenderAnalyzerService;
import com.bidready.ai.ai.service.AiTenderAnalyzerService.TenderAnalysisSummary;
import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.ReviewAction;
import com.bidready.ai.tender.service.RequirementReviewService;
import com.bidready.ai.tender.service.RequirementReviewService.RequirementReviewLogDto;
import com.bidready.ai.tender.service.RequirementReviewService.ReviewRequirementCommand;
import com.bidready.ai.tender.service.TenderChangeImpactService;
import com.bidready.ai.tender.service.TenderChangeImpactService.TenderDiffReport;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.AddManualRequirementRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateTenderRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateVersionRequest;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import com.bidready.ai.tender.web.TenderDtos.TenderDetailDto;
import com.bidready.ai.tender.web.TenderDtos.TenderSummaryDto;
import com.bidready.ai.tender.web.TenderDtos.TenderVersionDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/tenders")
public class TenderController {

    private final TenderService tenderService;
    private final AiTenderAnalyzerService analyzerService;
    private final RequirementReviewService reviewService;
    private final TenderChangeImpactService changeImpactService;

    public TenderController(
            TenderService tenderService,
            AiTenderAnalyzerService analyzerService,
            RequirementReviewService reviewService,
            TenderChangeImpactService changeImpactService) {
        this.tenderService = tenderService;
        this.analyzerService = analyzerService;
        this.reviewService = reviewService;
        this.changeImpactService = changeImpactService;
    }

    @GetMapping
    public ApiResponse<Page<TenderSummaryDto>> listTenders(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ProcurementCategory category,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(tenderService.searchTenders(search, category, pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<TenderDetailDto> createTender(@Valid @RequestBody CreateTenderRequest req) {
        return ApiResponse.created(tenderService.createTender(req), "Tender created with v1");
    }

    @GetMapping("/{id}")
    public ApiResponse<TenderDetailDto> getTender(@PathVariable UUID id) {
        return ApiResponse.ok(tenderService.getTenderDetail(id));
    }

    @PostMapping("/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<TenderVersionDto> createVersion(
            @PathVariable UUID id,
            @Valid @RequestBody CreateVersionRequest req) {
        return ApiResponse.created(tenderService.createCorrigendumVersion(id, req), "Corrigendum version created");
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<TenderSummaryDto> publishTender(@PathVariable UUID id) {
        return ApiResponse.ok(tenderService.publishTender(id));
    }

    @GetMapping("/{id}/requirements")
    public ApiResponse<List<RequirementDto>> getActiveRequirements(@PathVariable UUID id) {
        return ApiResponse.ok(tenderService.getActiveRequirements(id));
    }

    @PostMapping("/versions/{versionId}/requirements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<RequirementDto> addRequirement(
            @PathVariable UUID versionId,
            @Valid @RequestBody AddManualRequirementRequest req) {
        return ApiResponse.created(tenderService.addManualRequirement(versionId, req), "Requirement added");
    }

    @PostMapping("/{id}/analyze")
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<TenderAnalysisSummary> analyzeTender(
            @PathVariable UUID id,
            @RequestParam UUID documentId) {
        return ApiResponse.ok(analyzerService.analyzeTenderWithDocument(id, documentId));
    }

    @PostMapping("/requirements/{requirementId}/review")
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    public ApiResponse<RequirementDto> reviewRequirement(
            @PathVariable UUID requirementId,
            @Valid @RequestBody ReviewRequestPayload body) {
        return ApiResponse.ok(reviewService.reviewRequirement(requirementId, new ReviewRequirementCommand(
                body.action(), body.title(), body.description(), body.category(), body.criticality(),
                body.ruleCode(), body.thresholdNumeric(), body.thresholdUnit(), body.requiredDocType(),
                body.comment())));
    }

    @GetMapping("/requirements/{requirementId}/history")
    public ApiResponse<List<RequirementReviewLogDto>> requirementHistory(@PathVariable UUID requirementId) {
        return ApiResponse.ok(reviewService.getHistory(requirementId));
    }

    @GetMapping("/{id}/diff")
    public ApiResponse<TenderDiffReport> diffVersions(
            @PathVariable UUID id,
            @RequestParam int fromVersion,
            @RequestParam int toVersion) {
        return ApiResponse.ok(changeImpactService.analyzeDiff(id, fromVersion, toVersion));
    }

    public record ReviewRequestPayload(
            @jakarta.validation.constraints.NotNull ReviewAction action,
            String title,
            String description,
            RequirementCategory category,
            RequirementCriticality criticality,
            String ruleCode,
            BigDecimal thresholdNumeric,
            String thresholdUnit,
            String requiredDocType,
            String comment
    ) {
    }
}
