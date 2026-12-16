package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "customer_payment_allocations")
public class CustomerPaymentAllocation extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "receipt_id", nullable = false)
    private UUID receiptId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "allocated_by", nullable = false)
    private UUID allocatedBy;

    @Column(name = "allocated_at", nullable = false)
    private OffsetDateTime allocatedAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getReceiptId() { return receiptId; }
    public void setReceiptId(UUID v) { this.receiptId = v; }
    public UUID getInvoiceId() { return invoiceId; }
    public void setInvoiceId(UUID v) { this.invoiceId = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public UUID getAllocatedBy() { return allocatedBy; }
    public void setAllocatedBy(UUID v) { this.allocatedBy = v; }
    public OffsetDateTime getAllocatedAt() { return allocatedAt; }
}
