package com.bidready.ai.bidder.domain;

import com.bidready.ai.common.VerificationLabel;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "bidder_registrations")
public class BidderRegistration {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidder_profile_id", nullable = false)
    private BidderProfile bidderProfile;

    @Column(name = "registration_type", nullable = false, length = 50)
    private String registrationType;

    @Column(name = "registration_num", nullable = false, length = 100)
    private String registrationNum;

    @Column(name = "issuing_authority", length = 150)
    private String issuingAuthority;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_label", nullable = false, length = 30)
    private VerificationLabel verificationLabel = VerificationLabel.MANUAL_VERIFICATION;

    @Column(name = "source_document_id")
    private UUID sourceDocumentId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BidderRegistration() {
    }

    public BidderRegistration(
            BidderProfile bidderProfile,
            String registrationType,
            String registrationNum,
            String issuingAuthority,
            LocalDate issueDate,
            LocalDate expiryDate,
            VerificationLabel verificationLabel) {
        this.bidderProfile = bidderProfile;
        this.registrationType = registrationType.trim().toUpperCase();
        this.registrationNum = registrationNum.trim();
        this.issuingAuthority = issuingAuthority;
        this.issueDate = issueDate;
        this.expiryDate = expiryDate;
        this.verificationLabel = verificationLabel != null ? verificationLabel : VerificationLabel.MANUAL_VERIFICATION;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public BidderProfile getBidderProfile() { return bidderProfile; }
    public String getRegistrationType() { return registrationType; }
    public String getRegistrationNum() { return registrationNum; }
    public String getIssuingAuthority() { return issuingAuthority; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public VerificationLabel getVerificationLabel() { return verificationLabel; }
    public UUID getSourceDocumentId() { return sourceDocumentId; }
    public void setSourceDocumentId(UUID sourceDocumentId) { this.sourceDocumentId = sourceDocumentId; }
    public Instant getCreatedAt() { return createdAt; }
}
