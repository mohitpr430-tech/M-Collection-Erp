package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Match between a statement line and a GL entry of the bank account. */
@Entity
@Table(name = "bank_reconciliations")
public class BankReconciliation extends BaseEntity {

    public static final String ST_SUGGESTED = "SUGGESTED";
    public static final String ST_MATCHED = "MATCHED";
    public static final String ST_RECONCILED = "RECONCILED";
    public static final String ST_IGNORED = "IGNORED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "bank_account_id", nullable = false)
    private UUID bankAccountId;

    @Column(name = "statement_line_id", nullable = false)
    private UUID statementLineId;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "gl_entry_id")
    private UUID glEntryId;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(length = 300)
    private String note;

    @Column(name = "matched_by")
    private UUID matchedBy;

    @Column(name = "matched_at", nullable = false)
    private OffsetDateTime matchedAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(UUID v) { this.bankAccountId = v; }
    public UUID getStatementLineId() { return statementLineId; }
    public void setStatementLineId(UUID v) { this.statementLineId = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public UUID getGlEntryId() { return glEntryId; }
    public void setGlEntryId(UUID v) { this.glEntryId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getNote() { return note; }
    public void setNote(String v) { this.note = v; }
    public UUID getMatchedBy() { return matchedBy; }
    public void setMatchedBy(UUID v) { this.matchedBy = v; }
    public OffsetDateTime getMatchedAt() { return matchedAt; }
    public void setMatchedAt(OffsetDateTime v) { this.matchedAt = v; }
}
