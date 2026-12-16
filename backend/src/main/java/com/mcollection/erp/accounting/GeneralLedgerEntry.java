package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Posted GL row. IMMUTABLE at the database level (V17 trigger forbids
 * UPDATE/DELETE) — corrections are reversal vouchers only. JPA is used for
 * inserts; all reporting reads go through JdbcTemplate aggregates.
 */
@Entity
@Table(name = "general_ledger_entries")
public class GeneralLedgerEntry extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "voucher_id", nullable = false)
    private UUID voucherId;

    @Column(name = "line_id", nullable = false)
    private UUID lineId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal credit = BigDecimal.ZERO;

    @Column(name = "source_type", length = 40)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "period_id")
    private UUID periodId;

    @Column(name = "posted_by")
    private UUID postedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public UUID getLineId() { return lineId; }
    public void setLineId(UUID v) { this.lineId = v; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID v) { this.accountId = v; }
    public LocalDate getEntryDate() { return entryDate; }
    public void setEntryDate(LocalDate v) { this.entryDate = v; }
    public BigDecimal getDebit() { return debit; }
    public void setDebit(BigDecimal v) { this.debit = v; }
    public BigDecimal getCredit() { return credit; }
    public void setCredit(BigDecimal v) { this.credit = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public UUID getPeriodId() { return periodId; }
    public void setPeriodId(UUID v) { this.periodId = v; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID v) { this.postedBy = v; }
}
