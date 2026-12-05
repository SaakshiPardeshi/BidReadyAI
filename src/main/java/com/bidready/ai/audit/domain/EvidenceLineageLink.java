package com.bidready.ai.audit.domain;

import com.bidready.ai.compliance.domain.VerificationResult;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.verification.domain.VerificationCase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "evidence_lineage_links")
public class EvidenceLineageLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "case_id", nullable = false)
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requirement_id")
    private TenderRequirement requirement;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "result_id")
    private VerificationResult verificationResult;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_version_id")
    private DocumentVersion documentVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "extracted_field_id")
    private ExtractedDocumentField extractedField;

    @Column(name = "source_label", nullable = false, length = 30)
    private String sourceLabel;

    @Column(name = "rule_code", length = 60)
    private String ruleCode;

    @Column(name = "summary_note", columnDefinition = "TEXT")
    private String summaryNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EvidenceLineageLink() {
    }

    public EvidenceLineageLink(
            VerificationCase verificationCase,
            TenderRequirement requirement,
            VerificationResult verificationResult,
            DocumentVersion documentVersion,
            ExtractedDocumentField extractedField,
            String sourceLabel,
            String ruleCode,
            String summaryNote) {
        this.verificationCase = verificationCase;
        this.requirement = requirement;
        this.verificationResult = verificationResult;
        this.documentVersion = documentVersion;
        this.extractedField = extractedField;
        this.sourceLabel = sourceLabel;
        this.ruleCode = ruleCode;
        this.summaryNote = summaryNote;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public TenderRequirement getRequirement() { return requirement; }
    public VerificationResult getVerificationResult() { return verificationResult; }
    public DocumentVersion getDocumentVersion() { return documentVersion; }
    public ExtractedDocumentField getExtractedField() { return extractedField; }
    public String getSourceLabel() { return sourceLabel; }
    public String getRuleCode() { return ruleCode; }
    public String getSummaryNote() { return summaryNote; }
    public Instant getCreatedAt() { return createdAt; }
}
