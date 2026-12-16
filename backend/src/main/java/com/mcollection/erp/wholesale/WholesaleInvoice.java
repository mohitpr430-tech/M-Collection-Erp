package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Wholesale invoice. outstanding = grand_total − paid_total − credit_note_total. */
@Entity
@Table(name = "wholesale_invoices")
public class WholesaleInvoice extends VersionedEntity {

    public static final String ST_COMPLETED = "COMPLETED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "invoice_no", nullable = false, length = 40)
    private String invoiceNo;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "fulfillment_id")
    private UUID fulfillmentId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_COMPLETED;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "customer_name", nullable = false, length = 200)
    private String customerName;

    @Column(name = "customer_gstin", length = 20)
    private String customerGstin;

    @Column(name = "billing_address", length = 400)
    private String billingAddress;

    @Column(name = "shipping_address", length = 400)
    private String shippingAddress;

    @Column(name = "payment_terms", length = 200)
    private String paymentTerms;

    @Column(name = "subtotal", nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "discount_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "tax_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxTotal = BigDecimal.ZERO;

    @Column(name = "cgst_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal cgstTotal = BigDecimal.ZERO;

    @Column(name = "sgst_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal sgstTotal = BigDecimal.ZERO;

    @Column(name = "igst_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal igstTotal = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(name = "paid_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal paidTotal = BigDecimal.ZERO;

    @Column(name = "credit_note_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditNoteTotal = BigDecimal.ZERO;

    @Column(name = "cancelled_reason", length = 400)
    private String cancelledReason;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public BigDecimal outstanding() {
        BigDecimal out = grandTotal.subtract(paidTotal).subtract(creditNoteTotal);
        return out.signum() < 0 ? BigDecimal.ZERO : out;
    }

    public String paymentStatus() {
        BigDecimal out = outstanding();
        if (out.signum() == 0) return "PAID";
        return paidTotal.add(creditNoteTotal).signum() > 0 ? "PARTIALLY_PAID" : "UNPAID";
    }

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getInvoiceNo() { return invoiceNo; }
    public void setInvoiceNo(String v) { this.invoiceNo = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }
    public UUID getFulfillmentId() { return fulfillmentId; }
    public void setFulfillmentId(UUID v) { this.fulfillmentId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate v) { this.invoiceDate = v; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate v) { this.dueDate = v; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String v) { this.customerName = v; }
    public String getCustomerGstin() { return customerGstin; }
    public void setCustomerGstin(String v) { this.customerGstin = v; }
    public String getBillingAddress() { return billingAddress; }
    public void setBillingAddress(String v) { this.billingAddress = v; }
    public String getShippingAddress() { return shippingAddress; }
    public void setShippingAddress(String v) { this.shippingAddress = v; }
    public String getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(String v) { this.paymentTerms = v; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal v) { this.subtotal = v; }
    public BigDecimal getDiscountTotal() { return discountTotal; }
    public void setDiscountTotal(BigDecimal v) { this.discountTotal = v; }
    public BigDecimal getTaxTotal() { return taxTotal; }
    public void setTaxTotal(BigDecimal v) { this.taxTotal = v; }
    public BigDecimal getCgstTotal() { return cgstTotal; }
    public void setCgstTotal(BigDecimal v) { this.cgstTotal = v; }
    public BigDecimal getSgstTotal() { return sgstTotal; }
    public void setSgstTotal(BigDecimal v) { this.sgstTotal = v; }
    public BigDecimal getIgstTotal() { return igstTotal; }
    public void setIgstTotal(BigDecimal v) { this.igstTotal = v; }
    public BigDecimal getGrandTotal() { return grandTotal; }
    public void setGrandTotal(BigDecimal v) { this.grandTotal = v; }
    public BigDecimal getPaidTotal() { return paidTotal; }
    public void setPaidTotal(BigDecimal v) { this.paidTotal = v; }
    public BigDecimal getCreditNoteTotal() { return creditNoteTotal; }
    public void setCreditNoteTotal(BigDecimal v) { this.creditNoteTotal = v; }
    public String getCancelledReason() { return cancelledReason; }
    public void setCancelledReason(String v) { this.cancelledReason = v; }
    public UUID getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(UUID v) { this.cancelledBy = v; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(OffsetDateTime v) { this.cancelledAt = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
