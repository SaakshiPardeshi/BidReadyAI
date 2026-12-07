package com.bidready.ai.document.web;

import com.bidready.ai.document.domain.ExtractionMethod;
import com.bidready.ai.document.domain.FieldExtractionMethod;
import com.bidready.ai.document.domain.FieldVerificationStatus;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.domain.ProcessingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record DocumentSummaryDto(
            UUID id,
            UUID organizationId,
            String organizationName,
            OwnerScope ownerScope,
            String documentType,
            String title,
            int currentVersion,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record DocumentVersionDto(
            UUID id,
            int versionNumber,
            String originalFilename,
            String mimeType,
            long fileSizeBytes,
            String sha256Hash,
            Integer pageCount,
            ExtractionMethod extractionMethod,
            BigDecimal ocrConfidence,
            ProcessingStatus processingStatus,
            LocalDate issueDate,
            LocalDate expiryDate,
            String financialYear,
            Instant createdAt
    ) {
    }

    public record DocumentDetailDto(
            UUID id,
            UUID organizationId,
            String organizationName,
            OwnerScope ownerScope,
            String documentType,
            String title,
            int currentVersion,
            Instant createdAt,
            List<DocumentVersionDto> versions
    ) {
    }

    public record ExtractedFieldDto(
            UUID id,
            String fieldKey,
            String fieldValue,
            String normalizedValue,
            Integer pageNumber,
            String sourceSnippet,
            FieldExtractionMethod extractionMethod,
            BigDecimal confidence,
            FieldVerificationStatus verificationStatus,
            Instant extractedAt
    ) {
    }

    public record DownloadPayload(
            String originalFilename,
            String mimeType,
            byte[] content
    ) {
    }

    public record DocumentTextDto(
            UUID documentVersionId,
            int versionNumber,
            Integer pageCount,
            ExtractionMethod extractionMethod,
            BigDecimal ocrConfidence,
            ProcessingStatus processingStatus,
            String extractedFullText
    ) {
    }
}
