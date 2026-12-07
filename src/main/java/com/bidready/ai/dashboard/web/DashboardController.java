package com.bidready.ai.dashboard.web;

import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.dashboard.service.DashboardAnalyticsService;
import com.bidready.ai.dashboard.service.DashboardAnalyticsService.DashboardMetricsDto;
import com.bidready.ai.dashboard.service.RoiMetricsService;
import com.bidready.ai.dashboard.service.RoiMetricsService.RoiSummaryDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardAnalyticsService analyticsService;
    private final RoiMetricsService roiMetricsService;

    public DashboardController(DashboardAnalyticsService analyticsService, RoiMetricsService roiMetricsService) {
        this.analyticsService = analyticsService;
        this.roiMetricsService = roiMetricsService;
    }

    @GetMapping("/analytics")
    public ApiResponse<DashboardMetricsDto> getAnalytics() {
        return ApiResponse.ok(analyticsService.getLiveMetrics());
    }

    @GetMapping("/roi")
    public ApiResponse<RoiSummaryDto> getRoiSummary() {
        return ApiResponse.ok(roiMetricsService.getSummary());
    }
}
