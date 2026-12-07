package com.bidready.ai.report.web;

import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.report.domain.ReportType;
import com.bidready.ai.report.service.ReportService;
import com.bidready.ai.report.service.ReportService.ReportDto;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping("/{caseId}/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReportDto> generate(
            @PathVariable UUID caseId,
            @RequestParam(defaultValue = "BIDDER_COMPLIANCE") ReportType type) {
        return ApiResponse.created(reportService.generatePdfReport(caseId, type), "PDF report generated");
    }

    @GetMapping("/{caseId}")
    public ApiResponse<List<ReportDto>> list(@PathVariable UUID caseId) {
        return ApiResponse.ok(reportService.listReports(caseId));
    }

    @GetMapping("/{reportId}/download")
    public ResponseEntity<byte[]> download(@PathVariable UUID reportId) {
        var payload = reportService.downloadReport(reportId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename() + "\"")
                .header("X-Report-Sha256", payload.sha256Hash())
                .body(payload.pdfBytes());
    }
}
