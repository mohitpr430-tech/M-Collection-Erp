package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Wholesale quotation. Conversion happens exactly once. */
@Entity
@Table(name = "wholesale_quotations")
public class WholesaleQuotation extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_SENT = "SENT";
    public static final String ST_ACCEPTED = "ACCEPTED";
    public static final String ST_REJECTED = "REJECTED";
    public static final String ST_EXPIRED = "EXPIRED";
    public static final String ST_CONVERTED = "CONVERTED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "quote_no", nullable = false, length = 40)
    private String quoteNo;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "delivery_notes", length = 400)
    private String deliveryNotes;

    @Column(name = "payment_terms", length = 200)
    private String paymentTerms;

    @Column(name = "internal_notes", length = 500)
    private String internalNotes;

    @Column(name = "salesperson_id")
    private UUID salespersonId;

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

    @Column(name = "converted_order_id")
    private UUID convertedOrderId;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getQuoteNo() { return quoteNo; }
    public void setQuoteNo(String v) { this.quoteNo = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public LocalDate getValidUntil() { return validUntil; }
    public void setValidUntil(LocalDate v) { this.validUntil = v; }
    public String getDeliveryNotes() { return deliveryNotes; }
    public void setDeliveryNotes(String v) { this.deliveryNotes = v; }
    public String getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(String v) { this.paymentTerms = v; }
    public String getInternalNotes() { return internalNotes; }
    public void setInternalNotes(String v) { this.internalNotes = v; }
    public UUID getSalespersonId() { return salespersonId; }
    public void setSalespersonId(UUID v) { this.salespersonId = v; }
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
    public UUID getConvertedOrderId() { return convertedOrderId; }
    public void setConvertedOrderId(UUID v) { this.convertedOrderId = v; }
    public OffsetDateTime getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(OffsetDateTime v) { this.acceptedAt = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }

    /** Lazy expiry: past valid_until and not yet decided → EXPIRED (persisted by caller). */
    public boolean isExpiredByDate(LocalDate today) {
        return validUntil != null && today.isAfter(validUntil)
                && (ST_DRAFT.equals(status) || ST_SENT.equals(status));
    }
}
