package com.bidready.ai.integration.web;

import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.integration.service.IntegrationRegistryService;
import com.bidready.ai.integration.service.IntegrationRegistryService.IntegrationConfigDto;
import com.bidready.ai.integration.service.IntegrationRegistryService.IntegrationExecutionDto;
import com.bidready.ai.integration.service.IntegrationRegistryService.IntegrationLogDto;
import com.bidready.ai.integration.service.IntegrationRegistryService.RunVerificationRequest;
import com.bidready.ai.integration.service.IntegrationRegistryService.UpdateConfigRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/integrations")
public class IntegrationController {

    private final IntegrationRegistryService registryService;

    public IntegrationController(IntegrationRegistryService registryService) {
        this.registryService = registryService;
    }

    @GetMapping
    public ApiResponse<List<IntegrationConfigDto>> listConfigs() {
        return ApiResponse.ok(registryService.listConfigs());
    }

    @PatchMapping("/{providerCode}")
    public ApiResponse<IntegrationConfigDto> updateConfig(
            @PathVariable String providerCode,
            @RequestBody UpdateConfigRequest req) {
        return ApiResponse.ok(registryService.updateConfig(providerCode, req));
    }

    @PostMapping("/{providerCode}/verify")
    public ApiResponse<IntegrationExecutionDto> verify(
            @PathVariable String providerCode,
            @RequestBody RunVerificationRequest req) {
        return ApiResponse.ok(registryService.runVerification(providerCode, req));
    }

    @GetMapping("/logs")
    public ApiResponse<List<IntegrationLogDto>> listLogs(@RequestParam(required = false) UUID caseId) {
        return ApiResponse.ok(registryService.listLogs(caseId));
    }
}
