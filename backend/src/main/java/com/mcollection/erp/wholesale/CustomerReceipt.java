package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Customer payment receipt — immutable after posting; reversal is a status transition. */
@Entity
@Table(name = "customer_receipts")
public class CustomerReceipt extends VersionedEntity {

    public static final String ST_PENDING = "PENDING";
    public static final String ST_VERIFIED = "VERIFIED";
    public static final String ST_PARTIALLY_ALLOCATED = "PARTIALLY_ALLOCATED";
    public static final String ST_FULLY_ALLOCATED = "FULLY_ALLOCATED";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_REVERSED = "REVERSED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "receipt_no", nullable = false, length = 40)
    private String receiptNo;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "receipt_date", nullable = false)
    private LocalDate receiptDate;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "method", nullable = false, length = 20)
    private String method;

    @Column(name = "reference_no", length = 120)
    private String referenceNo;

    @Column(name = "txn_id", length = 120)
    private String txnId;

    @Column(name = "status", nullable = false, length = 30)
    private String status = ST_PENDING;

    @Column(name = "allocated_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal allocatedAmount = BigDecimal.ZERO;

    @Column(name = "notes", length = 400)
    private String notes;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reversed_at")
    private OffsetDateTime reversedAt;

    @Column(name = "reversal_reason", length = 400)
    private String reversalReason;

    public BigDecimal unallocatedAmount() {
        BigDecimal u = amount.subtract(allocatedAmount);
        return u.signum() < 0 ? BigDecimal.ZERO : u;
    }

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getReceiptNo() { return receiptNo; }
    public void setReceiptNo(String v) { this.receiptNo = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public LocalDate getReceiptDate() { return receiptDate; }
    public void setReceiptDate(LocalDate v) { this.receiptDate = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public String getMethod() { return method; }
    public void setMethod(String v) { this.method = v; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String v) { this.referenceNo = v; }
    public String getTxnId() { return txnId; }
    public void setTxnId(String v) { this.txnId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public BigDecimal getAllocatedAmount() { return allocatedAmount; }
    public void setAllocatedAmount(BigDecimal v) { this.allocatedAmount = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public UUID getRecordedBy() { return recordedBy; }
    public void setRecordedBy(UUID v) { this.recordedBy = v; }
    public UUID getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(UUID v) { this.verifiedBy = v; }
    public OffsetDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(OffsetDateTime v) { this.verifiedAt = v; }
    public UUID getReversedBy() { return reversedBy; }
    public void setReversedBy(UUID v) { this.reversedBy = v; }
    public OffsetDateTime getReversedAt() { return reversedAt; }
    public void setReversedAt(OffsetDateTime v) { this.reversedAt = v; }
    public String getReversalReason() { return reversalReason; }
    public void setReversalReason(String v) { this.reversalReason = v; }
}
