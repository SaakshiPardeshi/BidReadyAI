package com.bidready.ai.verification.web;

import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.verification.service.VerificationWorkspaceService;
import com.bidready.ai.verification.web.WorkspaceDtos.AddCommentRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationCreateRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationDto;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationRespondRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.FinalDecisionRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.HumanDecisionDto;
import com.bidready.ai.verification.web.WorkspaceDtos.OfficerCommentDto;
import com.bidready.ai.verification.web.WorkspaceDtos.OverrideRequirementRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceSnapshotDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
public class VerificationWorkspaceController {

    private final VerificationWorkspaceService workspaceService;

    public VerificationWorkspaceController(VerificationWorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @GetMapping("/verification-cases/{id}/workspace")
    public ApiResponse<WorkspaceSnapshotDto> getWorkspace(@PathVariable UUID id) {
        return ApiResponse.ok(workspaceService.getWorkspace(id));
    }

    @PostMapping("/verification-cases/{id}/requirements/{reqId}/override")
    public ApiResponse<HumanDecisionDto> overrideRequirement(
            @PathVariable UUID id,
            @PathVariable UUID reqId,
            @Valid @RequestBody OverrideRequirementRequest req) {
        return ApiResponse.ok(workspaceService.overrideRequirement(id, reqId, req));
    }

    @PostMapping("/verification-cases/{id}/decision")
    public ApiResponse<HumanDecisionDto> recordFinalDecision(
            @PathVariable UUID id,
            @Valid @RequestBody FinalDecisionRequest req) {
        return ApiResponse.ok(workspaceService.recordFinalDecision(id, req));
    }

    @PostMapping("/verification-cases/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OfficerCommentDto> addComment(
            @PathVariable UUID id,
            @Valid @RequestBody AddCommentRequest req) {
        return ApiResponse.created(workspaceService.addComment(id, req), "Officer comment recorded");
    }

    @PostMapping("/verification-cases/{id}/clarifications")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ClarificationDto> requestClarification(
            @PathVariable UUID id,
            @Valid @RequestBody ClarificationCreateRequest req) {
        return ApiResponse.created(workspaceService.requestClarification(id, req), "Clarification requested");
    }

    @PostMapping("/clarifications/{clarificationId}/respond")
    public ApiResponse<ClarificationDto> respondToClarification(
            @PathVariable UUID clarificationId,
            @Valid @RequestBody ClarificationRespondRequest req) {
        return ApiResponse.ok(workspaceService.respondToClarification(clarificationId, req));
    }
}
