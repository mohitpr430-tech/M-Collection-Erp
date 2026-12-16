package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Draft depreciation rows per asset per month; posting requires authorization. */
@Entity
@Table(name = "depreciation_schedules")
public class DepreciationSchedule extends BaseEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_SKIPPED = "SKIPPED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "asset_id", nullable = false)
    private UUID assetId;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 10)
    private String status = ST_DRAFT;

    @Column(name = "voucher_id")
    private UUID voucherId;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getAssetId() { return assetId; }
    public void setAssetId(UUID v) { this.assetId = v; }
    public LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(LocalDate v) { this.periodStart = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
}
