package com.bidready.ai.bidder.domain;

import com.bidready.ai.auth.domain.Organization;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bidders")
public class Bidder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false, unique = true)
    private Organization organization;

    @Column(name = "legal_name", nullable = false, length = 255)
    private String legalName;

    @Column(name = "trade_name", length = 255)
    private String tradeName;

    @Enumerated(EnumType.STRING)
    @Column(name = "bidder_type", nullable = false, length = 50)
    private BidderType bidderType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BidderStatus status = BidderStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Bidder() {
    }

    public Bidder(Organization organization, String legalName, String tradeName, BidderType bidderType) {
        this.organization = organization;
        this.legalName = legalName.trim();
        this.tradeName = tradeName != null ? tradeName.trim() : null;
        this.bidderType = bidderType;
        this.status = BidderStatus.ACTIVE;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Organization getOrganization() { return organization; }
    public String getLegalName() { return legalName; }
    public void setLegalName(String legalName) { this.legalName = legalName; }
    public String getTradeName() { return tradeName; }
    public void setTradeName(String tradeName) { this.tradeName = tradeName; }
    public BidderType getBidderType() { return bidderType; }
    public void setBidderType(BidderType bidderType) { this.bidderType = bidderType; }
    public BidderStatus getStatus() { return status; }
    public void setStatus(BidderStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}
