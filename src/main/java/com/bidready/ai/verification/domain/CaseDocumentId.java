package com.bidready.ai.verification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class CaseDocumentId implements Serializable {

    @Column(name = "case_id")
    private UUID caseId;

    @Column(name = "document_version_id")
    private UUID documentVersionId;

    protected CaseDocumentId() {
    }

    public CaseDocumentId(UUID caseId, UUID documentVersionId) {
        this.caseId = caseId;
        this.documentVersionId = documentVersionId;
    }

    public UUID getCaseId() { return caseId; }
    public UUID getDocumentVersionId() { return documentVersionId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CaseDocumentId that)) return false;
        return Objects.equals(caseId, that.caseId) && Objects.equals(documentVersionId, that.documentVersionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(caseId, documentVersionId);
    }
}
