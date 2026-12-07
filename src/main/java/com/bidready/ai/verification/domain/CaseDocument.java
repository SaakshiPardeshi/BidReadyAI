package com.bidready.ai.verification.domain;

import com.bidready.ai.document.domain.DocumentVersion;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "case_documents")
public class CaseDocument {

    @EmbeddedId
    private CaseDocumentId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("caseId")
    @JoinColumn(name = "case_id")
    private VerificationCase verificationCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("documentVersionId")
    @JoinColumn(name = "document_version_id")
    private DocumentVersion documentVersion;

    @Column(name = "reused_from_vault", nullable = false)
    private boolean reusedFromVault = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "reuse_check_status", nullable = false, length = 30)
    private ReuseCheckStatus reuseCheckStatus = ReuseCheckStatus.VALID_FOR_TENDER;

    @Column(name = "linked_at", nullable = false, updatable = false)
    private Instant linkedAt;

    protected CaseDocument() {
    }

    public CaseDocument(
            VerificationCase verificationCase,
            DocumentVersion documentVersion,
            boolean reusedFromVault,
            ReuseCheckStatus reuseCheckStatus) {
        this.id = new CaseDocumentId(verificationCase.getId(), documentVersion.getId());
        this.verificationCase = verificationCase;
        this.documentVersion = documentVersion;
        this.reusedFromVault = reusedFromVault;
        this.reuseCheckStatus = reuseCheckStatus;
    }

    @PrePersist
    void onLink() {
        this.linkedAt = Instant.now();
    }

    public CaseDocumentId getId() { return id; }
    public VerificationCase getVerificationCase() { return verificationCase; }
    public DocumentVersion getDocumentVersion() { return documentVersion; }
    public boolean isReusedFromVault() { return reusedFromVault; }
    public ReuseCheckStatus getReuseCheckStatus() { return reuseCheckStatus; }
    public void setReuseCheckStatus(ReuseCheckStatus reuseCheckStatus) { this.reuseCheckStatus = reuseCheckStatus; }
    public Instant getLinkedAt() { return linkedAt; }
}
