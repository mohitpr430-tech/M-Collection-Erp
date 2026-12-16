package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** One debit-or-credit line of a voucher (exactly one side positive — DB CHECK). */
@Entity
@Table(name = "journal_voucher_lines")
public class JournalVoucherLine extends BaseEntity {

    @Column(name = "voucher_id", nullable = false)
    private UUID voucherId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal credit = BigDecimal.ZERO;

    @Column(length = 200)
    private String description;

    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public Integer getLineNo() { return lineNo; }
    public void setLineNo(Integer v) { this.lineNo = v; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID v) { this.accountId = v; }
    public BigDecimal getDebit() { return debit; }
    public void setDebit(BigDecimal v) { this.debit = v; }
    public BigDecimal getCredit() { return credit; }
    public void setCredit(BigDecimal v) { this.credit = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
}
