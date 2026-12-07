package com.bidready.ai.document.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "extracted_document_fields")
public class ExtractedDocumentField {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_version_id", nullable = false)
    private DocumentVersion documentVersion;

    @Column(name = "field_key", nullable = false, length = 80)
    private String fieldKey;

    @Column(name = "field_value", columnDefinition = "TEXT")
    private String fieldValue;

    @Column(name = "normalized_value", columnDefinition = "TEXT")
    private String normalizedValue;

    @Column(name = "page_number")
    private Integer pageNumber;

    @Column(name = "source_snippet", columnDefinition = "TEXT")
    private String sourceSnippet;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_method", nullable = false, length = 30)
    private FieldExtractionMethod extractionMethod;

    @Column(precision = 5, scale = 4)
    private BigDecimal confidence;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 30)
    private FieldVerificationStatus verificationStatus = FieldVerificationStatus.UNVERIFIED;

    @Column(name = "extracted_at", nullable = false, updatable = false)
    private Instant extractedAt;

    protected ExtractedDocumentField() {
    }

    public ExtractedDocumentField(
            DocumentVersion documentVersion,
            String fieldKey,
            String fieldValue,
            String normalizedValue,
            Integer pageNumber,
            String sourceSnippet,
            FieldExtractionMethod extractionMethod,
            BigDecimal confidence) {
        this.documentVersion = documentVersion;
        this.fieldKey = fieldKey;
        this.fieldValue = fieldValue;
        this.normalizedValue = normalizedValue;
        this.pageNumber = pageNumber;
        this.sourceSnippet = sourceSnippet;
        this.extractionMethod = extractionMethod;
        this.confidence = confidence;
        this.verificationStatus = FieldVerificationStatus.UNVERIFIED;
    }

    @PrePersist
    void onCreate() {
        this.extractedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public DocumentVersion getDocumentVersion() { return documentVersion; }
    public String getFieldKey() { return fieldKey; }
    public String getFieldValue() { return fieldValue; }
    public void setFieldValue(String fieldValue) { this.fieldValue = fieldValue; }
    public String getNormalizedValue() { return normalizedValue; }
    public void setNormalizedValue(String normalizedValue) { this.normalizedValue = normalizedValue; }
    public Integer getPageNumber() { return pageNumber; }
    public String getSourceSnippet() { return sourceSnippet; }
    public FieldExtractionMethod getExtractionMethod() { return extractionMethod; }
    public BigDecimal getConfidence() { return confidence; }
    public FieldVerificationStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(FieldVerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }
    public Instant getExtractedAt() { return extractedAt; }
}
