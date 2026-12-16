package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Wholesale sales order — bulk B2B order with reservation/fulfillment/invoicing progress. */
@Entity
@Table(name = "wholesale_sales_orders")
public class WholesaleSalesOrder extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_PENDING = "PENDING_APPROVAL";
    public static final String ST_CONFIRMED = "CONFIRMED";
    public static final String ST_PARTIALLY_RESERVED = "PARTIALLY_RESERVED";
    public static final String ST_RESERVED = "RESERVED";
    public static final String ST_PARTIALLY_FULFILLED = "PARTIALLY_FULFILLED";
    public static final String ST_FULFILLED = "FULFILLED";
    public static final String ST_PARTIALLY_INVOICED = "PARTIALLY_INVOICED";
    public static final String ST_INVOICED = "INVOICED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "order_no", nullable = false, length = 40)
    private String orderNo;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "status", nullable = false, length = 30)
    private String status = ST_DRAFT;

    @Column(name = "quotation_id")
    private UUID quotationId;

    @Column(name = "salesperson_id")
    private UUID salespersonId;

    @Column(name = "delivery_address", length = 400)
    private String deliveryAddress;

    @Column(name = "delivery_notes", length = 400)
    private String deliveryNotes;

    @Column(name = "payment_terms", length = 200)
    private String paymentTerms;

    @Column(name = "credit_exception", nullable = false)
    private boolean creditException;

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

    @Column(name = "cancel_reason", length = 400)
    private String cancelReason;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @Column(name = "confirmed_at")
    private OffsetDateTime confirmedAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String v) { this.orderNo = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID v) { this.warehouseId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getQuotationId() { return quotationId; }
    public void setQuotationId(UUID v) { this.quotationId = v; }
    public UUID getSalespersonId() { return salespersonId; }
    public void setSalespersonId(UUID v) { this.salespersonId = v; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public void setDeliveryAddress(String v) { this.deliveryAddress = v; }
    public String getDeliveryNotes() { return deliveryNotes; }
    public void setDeliveryNotes(String v) { this.deliveryNotes = v; }
    public String getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(String v) { this.paymentTerms = v; }
    public boolean isCreditException() { return creditException; }
    public void setCreditException(boolean v) { this.creditException = v; }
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
    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String v) { this.cancelReason = v; }
    public UUID getConfirmedBy() { return confirmedBy; }
    public void setConfirmedBy(UUID v) { this.confirmedBy = v; }
    public OffsetDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(OffsetDateTime v) { this.confirmedAt = v; }
    public UUID getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(UUID v) { this.cancelledBy = v; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(OffsetDateTime v) { this.cancelledAt = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
