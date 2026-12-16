package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Credit note against an approved return; applying reduces the invoice outstanding. */
@Entity
@Table(name = "wholesale_credit_notes")
public class WholesaleCreditNote extends BaseEntity {

    public static final String ST_ISSUED = "ISSUED";
    public static final String ST_APPLIED = "APPLIED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "credit_no", nullable = false, length = 40)
    private String creditNo;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "return_id", nullable = false)
    private UUID returnId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "tax_adjustment", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxAdjustment = BigDecimal.ZERO;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_ISSUED;

    @Column(name = "reason", length = 400)
    private String reason;

    @Column(name = "issued_by", nullable = false)
    private UUID issuedBy;

    @Column(name = "issued_at", nullable = false)
    private OffsetDateTime issuedAt = OffsetDateTime.now();

    @Column(name = "applied_at")
    private OffsetDateTime appliedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getCreditNo() { return creditNo; }
    public void setCreditNo(String v) { this.creditNo = v; }
    public UUID getInvoiceId() { return invoiceId; }
    public void setInvoiceId(UUID v) { this.invoiceId = v; }
    public UUID getReturnId() { return returnId; }
    public void setReturnId(UUID v) { this.returnId = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public BigDecimal getTaxAdjustment() { return taxAdjustment; }
    public void setTaxAdjustment(BigDecimal v) { this.taxAdjustment = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { this.reason = v; }
    public UUID getIssuedBy() { return issuedBy; }
    public void setIssuedBy(UUID v) { this.issuedBy = v; }
    public OffsetDateTime getIssuedAt() { return issuedAt; }
    public OffsetDateTime getAppliedAt() { return appliedAt; }
    public void setAppliedAt(OffsetDateTime v) { this.appliedAt = v; }
}
