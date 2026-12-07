package com.bidready.ai.document.web;

import com.bidready.ai.ai.service.AiDocumentExtractorService;
import com.bidready.ai.ai.service.AiDocumentExtractorService.DocumentFieldExtractionSummary;
import com.bidready.ai.common.ApiResponse;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.service.DocumentFreshnessService;
import com.bidready.ai.document.service.DocumentFreshnessService.FreshnessAlertDto;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.document.web.DocumentDtos.DocumentDetailDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentSummaryDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentTextDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentVersionDto;
import com.bidready.ai.document.web.DocumentDtos.DownloadPayload;
import com.bidready.ai.document.web.DocumentDtos.ExtractedFieldDto;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;
    private final DocumentProcessingService processingService;
    private final AiDocumentExtractorService aiExtractorService;
    private final DocumentFreshnessService freshnessService;

    public DocumentController(
            DocumentService documentService,
            DocumentProcessingService processingService,
            AiDocumentExtractorService aiExtractorService,
            DocumentFreshnessService freshnessService) {
        this.documentService = documentService;
        this.processingService = processingService;
        this.aiExtractorService = aiExtractorService;
        this.freshnessService = freshnessService;
    }

    @GetMapping
    public ApiResponse<Page<DocumentSummaryDto>> listDocuments(
            @RequestParam(required = false) String documentType,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(documentService.searchDocuments(documentType, search, pageable));
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentDetailDto> uploadDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam("documentType") String documentType,
            @RequestParam("title") String title,
            @RequestParam(value = "ownerScope", required = false) OwnerScope ownerScope,
            @RequestParam(value = "issueDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
            @RequestParam(value = "expiryDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
            @RequestParam(value = "financialYear", required = false) String financialYear) throws IOException {
        DocumentDetailDto created = documentService.uploadNewDocument(
                documentType,
                title,
                ownerScope,
                file.getOriginalFilename(),
                file.getBytes(),
                issueDate,
                expiryDate,
                financialYear);
        return ApiResponse.created(created, "Document uploaded securely to vault");
    }

    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentVersionDto> uploadNewVersion(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "issueDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
            @RequestParam(value = "expiryDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
            @RequestParam(value = "financialYear", required = false) String financialYear) throws IOException {
        DocumentVersionDto ver = documentService.uploadNewVersion(
                id, file.getOriginalFilename(), file.getBytes(), issueDate, expiryDate, financialYear);
        return ApiResponse.created(ver, "New document version uploaded");
    }

    @GetMapping("/freshness")
    public ApiResponse<List<FreshnessAlertDto>> freshnessAlerts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate referenceDate) {
        return ApiResponse.ok(freshnessService.evaluateFreshness(referenceDate));
    }

    @GetMapping("/{id}")
    public ApiResponse<DocumentDetailDto> getDocument(@PathVariable UUID id) {
        return ApiResponse.ok(documentService.getDocumentDetail(id));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> downloadDocument(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {
        DownloadPayload payload = documentService.downloadVersion(id, version);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(payload.originalFilename(), StandardCharsets.UTF_8)
                .build());
        headers.add("X-Content-Type-Options", "nosniff");
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .contentLength(payload.content().length)
                .body(new ByteArrayResource(payload.content()));
    }

    @PostMapping("/{id}/extract")
    public ApiResponse<DocumentTextDto> extractText(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {
        return ApiResponse.ok(processingService.extractForDocument(id, version));
    }

    @GetMapping("/{id}/text")
    public ApiResponse<DocumentTextDto> getExtractedText(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {
        return ApiResponse.ok(processingService.getExtractedText(id, version));
    }

    @PostMapping("/{id}/extract-fields")
    public ApiResponse<DocumentFieldExtractionSummary> extractFields(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {
        return ApiResponse.ok(aiExtractorService.extractFields(id, version));
    }

    @PatchMapping("/fields/{fieldId}/verify")
    public ApiResponse<ExtractedFieldDto> verifyExtractedField(
            @PathVariable UUID fieldId,
            @RequestParam(defaultValue = "true") boolean confirmed,
            @RequestParam(required = false) String correctedValue,
            @RequestParam(required = false) String normalizedValue) {
        return ApiResponse.ok(aiExtractorService.verifyField(fieldId, correctedValue, confirmed, normalizedValue));
    }

    @GetMapping("/{id}/extracted-data")
    public ApiResponse<List<ExtractedFieldDto>> getExtractedData(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer version) {
        return ApiResponse.ok(documentService.getExtractedFields(id, version));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<String> archiveDocument(@PathVariable UUID id) {
        documentService.archiveDocument(id);
        return ApiResponse.ok("Document archived");
    }
}
