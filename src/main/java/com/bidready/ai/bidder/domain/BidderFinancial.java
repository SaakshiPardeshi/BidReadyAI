package com.bidready.ai.bidder.domain;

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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bidder_financials")
public class BidderFinancial {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidder_profile_id", nullable = false)
    private BidderProfile bidderProfile;

    @Column(name = "financial_year", nullable = false, length = 9)
    private String financialYear;

    @Column(name = "annual_turnover_inr", nullable = false, precision = 19, scale = 2)
    private BigDecimal annualTurnoverInr;

    @Column(name = "net_worth_inr", precision = 19, scale = 2)
    private BigDecimal netWorthInr;

    @Column(nullable = false)
    private boolean audited = false;

    @Column(name = "ca_certified", nullable = false)
    private boolean caCertified = false;

    @Column(name = "source_document_id")
    private UUID sourceDocumentId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BidderFinancial() {
    }

    public BidderFinancial(
            BidderProfile bidderProfile,
            String financialYear,
            BigDecimal annualTurnoverInr,
            BigDecimal netWorthInr,
            boolean audited,
            boolean caCertified) {
        this.bidderProfile = bidderProfile;
        this.financialYear = financialYear.trim();
        this.annualTurnoverInr = annualTurnoverInr;
        this.netWorthInr = netWorthInr;
        this.audited = audited;
        this.caCertified = caCertified;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public BidderProfile getBidderProfile() { return bidderProfile; }
    public String getFinancialYear() { return financialYear; }
    public BigDecimal getAnnualTurnoverInr() { return annualTurnoverInr; }
    public void setAnnualTurnoverInr(BigDecimal annualTurnoverInr) { this.annualTurnoverInr = annualTurnoverInr; }
    public BigDecimal getNetWorthInr() { return netWorthInr; }
    public void setNetWorthInr(BigDecimal netWorthInr) { this.netWorthInr = netWorthInr; }
    public boolean isAudited() { return audited; }
    public boolean isCaCertified() { return caCertified; }
    public UUID getSourceDocumentId() { return sourceDocumentId; }
    public Instant getCreatedAt() { return createdAt; }
}
