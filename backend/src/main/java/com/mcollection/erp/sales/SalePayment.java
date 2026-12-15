package com.mcollection.erp.sales;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Payment against a sale. CASH is collected at creation; UPI/CARD are PENDING
 * until verified (POS_VERIFY_UPI). Card data: reference/terminal id only.
 */
@Entity
@Table(name = "sale_payments")
public class SalePayment extends BaseEntity {

    public static final String M_CASH = "CASH";
    public static final String M_UPI = "UPI";
    public static final String M_CARD = "CARD";

    public static final String ST_PENDING = "PENDING";
    public static final String ST_PAID = "PAID";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_CANCELLED = "CANCELLED";
    public static final String ST_REFUND_PROCESSING = "REFUND_PROCESSING";
    public static final String ST_REFUNDED = "REFUNDED";

    @Column(name = "sale_id", nullable = false)
    private UUID saleId;

    @Column(name = "method", nullable = false, length = 10)
    private String method;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "tendered_amount", precision = 19, scale = 4)
    private BigDecimal tenderedAmount;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_PENDING;

    @Column(name = "reference_no", length = 80)
    private String referenceNo;

    @Column(name = "txn_id", length = 120)
    private String txnId;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getSaleId() { return saleId; }
    public void setSaleId(UUID saleId) { this.saleId = saleId; }
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getTenderedAmount() { return tenderedAmount; }
    public void setTenderedAmount(BigDecimal v) { this.tenderedAmount = v; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public String getTxnId() { return txnId; }
    public void setTxnId(String txnId) { this.txnId = txnId; }
    public UUID getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(UUID verifiedBy) { this.verifiedBy = verifiedBy; }
    public OffsetDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(OffsetDateTime verifiedAt) { this.verifiedAt = verifiedAt; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
}
