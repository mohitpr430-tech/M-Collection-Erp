package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Fixed asset (never inventory products): straight-line depreciation foundation. */
@Entity
@Table(name = "fixed_assets")
public class FixedAsset extends VersionedEntity {

    public static final String ST_ACTIVE = "ACTIVE";
    public static final String ST_DISPOSED = "DISPOSED";
    public static final String M_STRAIGHT_LINE = "STRAIGHT_LINE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "asset_code", nullable = false, length = 30)
    private String assetCode;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 60)
    private String category;

    @Column(name = "gl_account_id", nullable = false)
    private UUID glAccountId;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(name = "purchase_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal purchaseValue;

    @Column(name = "residual_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal residualValue = BigDecimal.ZERO;

    @Column(name = "useful_life_months", nullable = false)
    private Integer usefulLifeMonths;

    @Column(nullable = false, length = 20)
    private String method = M_STRAIGHT_LINE;

    @Column(length = 120)
    private String location;

    @Column(nullable = false, length = 20)
    private String status = ST_ACTIVE;

    @Column(name = "disposed_at")
    private LocalDate disposedAt;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getAssetCode() { return assetCode; }
    public void setAssetCode(String v) { this.assetCode = v; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getCategory() { return category; }
    public void setCategory(String v) { this.category = v; }
    public UUID getGlAccountId() { return glAccountId; }
    public void setGlAccountId(UUID v) { this.glAccountId = v; }
    public LocalDate getPurchaseDate() { return purchaseDate; }
    public void setPurchaseDate(LocalDate v) { this.purchaseDate = v; }
    public BigDecimal getPurchaseValue() { return purchaseValue; }
    public void setPurchaseValue(BigDecimal v) { this.purchaseValue = v; }
    public BigDecimal getResidualValue() { return residualValue; }
    public void setResidualValue(BigDecimal v) { this.residualValue = v; }
    public Integer getUsefulLifeMonths() { return usefulLifeMonths; }
    public void setUsefulLifeMonths(Integer v) { this.usefulLifeMonths = v; }
    public String getMethod() { return method; }
    public void setMethod(String v) { this.method = v; }
    public String getLocation() { return location; }
    public void setLocation(String v) { this.location = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public LocalDate getDisposedAt() { return disposedAt; }
    public void setDisposedAt(LocalDate v) { this.disposedAt = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
