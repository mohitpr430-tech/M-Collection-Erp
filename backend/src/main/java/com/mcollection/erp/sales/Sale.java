package com.mcollection.erp.sales;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Completed retail invoice. Lines carry full price/discount/tax snapshots so
 * the invoice stays historically accurate. Mutable only for payment-status
 * progress and explicit cancellation (which reverses stock via REVERSAL).
 */
@Entity
@Table(name = "sales")
public class Sale extends VersionedEntity {

    public static final String ST_COMPLETED = "COMPLETED";
    public static final String ST_CANCELLED = "CANCELLED";
    public static final String PAY_PENDING = "PENDING";
    public static final String PAY_PARTIALLY_PAID = "PARTIALLY_PAID";
    public static final String PAY_PAID = "PAID";
    public static final String PAY_UNPAID = "UNPAID";
    public static final String PAY_COD_DUE = "COD_DUE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "invoice_no", nullable = false, length = 40)
    private String invoiceNo;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_COMPLETED;

    @Column(name = "payment_status", nullable = false, length = 20)
    private String paymentStatus = PAY_PENDING;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "terminal_id")
    private UUID terminalId;

    @Column(name = "shift_id")
    private UUID shiftId;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "cashier_id", nullable = false)
    private UUID cashierId;

    @Column(name = "customer_name", length = 160)
    private String customerName;

    @Column(name = "customer_mobile", length = 40)
    private String customerMobile;

    @Column(name = "customer_gstin", length = 20)
    private String customerGstin;

    @Column(name = "customer_state", length = 80)
    private String customerState;

    @Column(name = "sales_channel", nullable = false, length = 40)
    private String salesChannel = "PHYSICAL_SHOP";

    @Column(name = "customer_address", length = 300)
    private String customerAddress;

    @Column(name = "customer_city", length = 100)
    private String customerCity;

    @Column(name = "customer_village", length = 100)
    private String customerVillage;

    @Column(name = "customer_pincode", length = 20)
    private String customerPincode;

    @Column(name = "due_date")
    private java.time.LocalDate dueDate;

    @Column(name = "subtotal", nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "item_discount_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal itemDiscountTotal = BigDecimal.ZERO;

    @Column(name = "invoice_discount", nullable = false, precision = 19, scale = 4)
    private BigDecimal invoiceDiscount = BigDecimal.ZERO;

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

    @Column(name = "balance_due", nullable = false, precision = 19, scale = 4)
    private BigDecimal balanceDue = BigDecimal.ZERO;

    @Column(name = "change_due", nullable = false, precision = 19, scale = 4)
    private BigDecimal changeDue = BigDecimal.ZERO;

    @Column(name = "notes", length = 500)
    private String notes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "stock_allocations", nullable = false, columnDefinition = "jsonb")
    private String stockAllocations = "[]";

    @Column(name = "cancelled_reason", length = 400)
    private String cancelledReason;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getInvoiceNo() { return invoiceNo; }
    public void setInvoiceNo(String invoiceNo) { this.invoiceNo = invoiceNo; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }
    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID warehouseId) { this.warehouseId = warehouseId; }
    public UUID getTerminalId() { return terminalId; }
    public void setTerminalId(UUID terminalId) { this.terminalId = terminalId; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID shiftId) { this.shiftId = shiftId; }
    public UUID getCartId() { return cartId; }
    public void setCartId(UUID cartId) { this.cartId = cartId; }
    public UUID getCashierId() { return cashierId; }
    public void setCashierId(UUID cashierId) { this.cashierId = cashierId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String v) { this.customerName = v; }
    public String getCustomerMobile() { return customerMobile; }
    public void setCustomerMobile(String v) { this.customerMobile = v; }
    public String getCustomerGstin() { return customerGstin; }
    public void setCustomerGstin(String v) { this.customerGstin = v; }
    public String getCustomerState() { return customerState; }
    public void setCustomerState(String v) { this.customerState = v; }
    public String getSalesChannel() { return salesChannel; }
    public void setSalesChannel(String v) { this.salesChannel = v; }
    public String getCustomerAddress() { return customerAddress; }
    public void setCustomerAddress(String v) { this.customerAddress = v; }
    public String getCustomerCity() { return customerCity; }
    public void setCustomerCity(String v) { this.customerCity = v; }
    public String getCustomerVillage() { return customerVillage; }
    public void setCustomerVillage(String v) { this.customerVillage = v; }
    public String getCustomerPincode() { return customerPincode; }
    public void setCustomerPincode(String v) { this.customerPincode = v; }
    public java.time.LocalDate getDueDate() { return dueDate; }
    public void setDueDate(java.time.LocalDate v) { this.dueDate = v; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal v) { this.subtotal = v; }
    public BigDecimal getItemDiscountTotal() { return itemDiscountTotal; }
    public void setItemDiscountTotal(BigDecimal v) { this.itemDiscountTotal = v; }
    public BigDecimal getInvoiceDiscount() { return invoiceDiscount; }
    public void setInvoiceDiscount(BigDecimal v) { this.invoiceDiscount = v; }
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
    public BigDecimal getBalanceDue() { return balanceDue; }
    public void setBalanceDue(BigDecimal v) { this.balanceDue = v; }
    public BigDecimal getChangeDue() { return changeDue; }
    public void setChangeDue(BigDecimal v) { this.changeDue = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public String getStockAllocations() { return stockAllocations; }
    public void setStockAllocations(String v) { this.stockAllocations = v; }
    public String getCancelledReason() { return cancelledReason; }
    public void setCancelledReason(String v) { this.cancelledReason = v; }
    public UUID getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(UUID cancelledBy) { this.cancelledBy = cancelledBy; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(OffsetDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
}
