package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "wholesale_returns")
public class WholesaleReturn extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "return_no", nullable = false, length = 40)
    private String returnNo;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "reason", length = 400)
    private String reason;

    @Column(name = "refund_method", length = 20)
    private String refundMethod;

    @Column(name = "refund_reference", length = 120)
    private String refundReference;

    @Column(name = "refund_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    @Column(name = "credit_note_id")
    private UUID creditNoteId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getReturnNo() { return returnNo; }
    public void setReturnNo(String v) { this.returnNo = v; }
    public UUID getInvoiceId() { return invoiceId; }
    public void setInvoiceId(UUID v) { this.invoiceId = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID v) { this.warehouseId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { this.reason = v; }
    public String getRefundMethod() { return refundMethod; }
    public void setRefundMethod(String v) { this.refundMethod = v; }
    public String getRefundReference() { return refundReference; }
    public void setRefundReference(String v) { this.refundReference = v; }
    public BigDecimal getRefundAmount() { return refundAmount; }
    public void setRefundAmount(BigDecimal v) { this.refundAmount = v; }
    public UUID getCreditNoteId() { return creditNoteId; }
    public void setCreditNoteId(UUID v) { this.creditNoteId = v; }
    public UUID getRequestedBy() { return requestedBy; }
    public void setRequestedBy(UUID v) { this.requestedBy = v; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID v) { this.approvedBy = v; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime v) { this.approvedAt = v; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID v) { this.postedBy = v; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime v) { this.postedAt = v; }
}
