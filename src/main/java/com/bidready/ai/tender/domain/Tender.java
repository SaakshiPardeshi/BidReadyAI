package com.bidready.ai.tender.domain;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.User;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenders")
public class Tender {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "procuring_org_id", nullable = false)
    private Organization procuringOrg;

    @Column(name = "tender_reference_no", nullable = false, unique = true, length = 100)
    private String tenderReferenceNo;

    @Column(nullable = false, length = 350)
    private String title;

    @Column(name = "department_name", length = 200)
    private String departmentName;

    @Enumerated(EnumType.STRING)
    @Column(name = "procurement_category", nullable = false, length = 50)
    private ProcurementCategory procurementCategory;

    @Column(name = "estimated_value_inr", precision = 19, scale = 2)
    private BigDecimal estimatedValueInr;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TenderStatus status = TenderStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Tender() {
    }

    public Tender(
            Organization procuringOrg,
            String tenderReferenceNo,
            String title,
            String departmentName,
            ProcurementCategory procurementCategory,
            BigDecimal estimatedValueInr,
            User createdBy) {
        this.procuringOrg = procuringOrg;
        this.tenderReferenceNo = tenderReferenceNo.trim();
        this.title = title.trim();
        this.departmentName = departmentName;
        this.procurementCategory = procurementCategory;
        this.estimatedValueInr = estimatedValueInr;
        this.status = TenderStatus.DRAFT;
        this.createdBy = createdBy;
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
    public Organization getProcuringOrg() { return procuringOrg; }
    public String getTenderReferenceNo() { return tenderReferenceNo; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDepartmentName() { return departmentName; }
    public ProcurementCategory getProcurementCategory() { return procurementCategory; }
    public BigDecimal getEstimatedValueInr() { return estimatedValueInr; }
    public TenderStatus getStatus() { return status; }
    public void setStatus(TenderStatus status) { this.status = status; }
    public User getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
