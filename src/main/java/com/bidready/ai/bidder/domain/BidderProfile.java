package com.bidready.ai.bidder.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Reusable Bidder Compliance Digital Twin storing normalized statutory identifiers,
 * MSME/Startup/MII status, and operational track record.
 */
@Entity
@Table(name = "bidder_profiles")
public class BidderProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidder_id", nullable = false, unique = true)
    private Bidder bidder;

    @Column(name = "pan_normalized", length = 10)
    private String panNormalized;

    @Column(name = "gstin_normalized", length = 15)
    private String gstinNormalized;

    @Column(name = "udyam_number", length = 30)
    private String udyamNumber;

    @Column(name = "cin_number", length = 25)
    private String cinNumber;

    @Column(name = "dpiit_number", length = 50)
    private String dpiitNumber;

    @Column(name = "registered_address", columnDefinition = "TEXT")
    private String registeredAddress;

    @Column(name = "state_code", length = 10)
    private String stateCode;

    @Column(name = "is_mse", nullable = false)
    private boolean mse = false;

    @Column(name = "is_startup", nullable = false)
    private boolean startup = false;

    @Column(name = "is_mii_local_vendor", nullable = false)
    private boolean miiLocalVendor = false;

    @Column(name = "local_content_pct", precision = 5, scale = 2)
    private BigDecimal localContentPct;

    @Column(name = "years_in_operation")
    private Integer yearsInOperation;

    @Column(name = "debarment_declared", nullable = false)
    private boolean debarmentDeclared = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BidderProfile() {
    }

    public BidderProfile(Bidder bidder) {
        this.bidder = bidder;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Bidder getBidder() { return bidder; }
    public String getPanNormalized() { return panNormalized; }
    public void setPanNormalized(String panNormalized) { this.panNormalized = panNormalized; }
    public String getGstinNormalized() { return gstinNormalized; }
    public void setGstinNormalized(String gstinNormalized) { this.gstinNormalized = gstinNormalized; }
    public String getUdyamNumber() { return udyamNumber; }
    public void setUdyamNumber(String udyamNumber) { this.udyamNumber = udyamNumber; }
    public String getCinNumber() { return cinNumber; }
    public void setCinNumber(String cinNumber) { this.cinNumber = cinNumber; }
    public String getDpiitNumber() { return dpiitNumber; }
    public void setDpiitNumber(String dpiitNumber) { this.dpiitNumber = dpiitNumber; }
    public String getRegisteredAddress() { return registeredAddress; }
    public void setRegisteredAddress(String registeredAddress) { this.registeredAddress = registeredAddress; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String stateCode) { this.stateCode = stateCode; }
    public boolean isMse() { return mse; }
    public void setMse(boolean mse) { this.mse = mse; }
    public boolean isStartup() { return startup; }
    public void setStartup(boolean startup) { this.startup = startup; }
    public boolean isMiiLocalVendor() { return miiLocalVendor; }
    public void setMiiLocalVendor(boolean miiLocalVendor) { this.miiLocalVendor = miiLocalVendor; }
    public BigDecimal getLocalContentPct() { return localContentPct; }
    public void setLocalContentPct(BigDecimal localContentPct) { this.localContentPct = localContentPct; }
    public Integer getYearsInOperation() { return yearsInOperation; }
    public void setYearsInOperation(Integer yearsInOperation) { this.yearsInOperation = yearsInOperation; }
    public boolean isDebarmentDeclared() { return debarmentDeclared; }
    public void setDebarmentDeclared(boolean debarmentDeclared) { this.debarmentDeclared = debarmentDeclared; }
    public Instant getUpdatedAt() { return updatedAt; }
}
