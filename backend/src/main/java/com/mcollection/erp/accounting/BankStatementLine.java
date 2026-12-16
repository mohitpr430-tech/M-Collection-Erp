package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Parsed statement row; signed amount (+ inflow, − outflow); never auto-posted. */
@Entity
@Table(name = "bank_statement_lines")
public class BankStatementLine extends BaseEntity {

    public static final String ST_UNMATCHED = "UNMATCHED";
    public static final String ST_SUGGESTED = "SUGGESTED";
    public static final String ST_MATCHED = "MATCHED";
    public static final String ST_RECONCILED = "RECONCILED";
    public static final String ST_IGNORED = "IGNORED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "import_id", nullable = false)
    private UUID importId;

    @Column(name = "bank_account_id", nullable = false)
    private UUID bankAccountId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(length = 300)
    private String description;

    @Column(name = "ref_no", length = 60)
    private String refNo;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 20)
    private String status = ST_UNMATCHED;

    @Column(name = "ignore_reason", length = 300)
    private String ignoreReason;

    @Column(name = "line_hash", nullable = false, length = 64)
    private String lineHash;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getImportId() { return importId; }
    public void setImportId(UUID v) { this.importId = v; }
    public UUID getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(UUID v) { this.bankAccountId = v; }
    public Integer getLineNo() { return lineNo; }
    public void setLineNo(Integer v) { this.lineNo = v; }
    public LocalDate getTxnDate() { return txnDate; }
    public void setTxnDate(LocalDate v) { this.txnDate = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getRefNo() { return refNo; }
    public void setRefNo(String v) { this.refNo = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getIgnoreReason() { return ignoreReason; }
    public void setIgnoreReason(String v) { this.ignoreReason = v; }
    public String getLineHash() { return lineHash; }
    public void setLineHash(String v) { this.lineHash = v; }
}
