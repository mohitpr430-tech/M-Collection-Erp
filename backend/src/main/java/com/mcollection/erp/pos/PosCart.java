package com.mcollection.erp.pos;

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
 * Server-side POS cart. Items are a JSONB draft — pricing and stock are
 * validated at checkout against master data; carts never touch stock.
 */
@Entity
@Table(name = "pos_carts")
public class PosCart extends VersionedEntity {

    public static final String ST_ACTIVE = "ACTIVE";
    public static final String ST_HELD = "HELD";
    public static final String ST_CONVERTED = "CONVERTED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "cashier_id", nullable = false)
    private UUID cashierId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "terminal_id")
    private UUID terminalId;

    @Column(name = "shift_id")
    private UUID shiftId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_ACTIVE;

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

    @Column(name = "invoice_discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal invoiceDiscountPercent = BigDecimal.ZERO;

    @Column(name = "invoice_discount_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal invoiceDiscountAmount = BigDecimal.ZERO;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "items", nullable = false, columnDefinition = "jsonb")
    private String items = "[]";

    @Column(name = "notes", length = 500)
    private String notes;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getCashierId() { return cashierId; }
    public void setCashierId(UUID cashierId) { this.cashierId = cashierId; }
    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID warehouseId) { this.warehouseId = warehouseId; }
    public UUID getTerminalId() { return terminalId; }
    public void setTerminalId(UUID terminalId) { this.terminalId = terminalId; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID shiftId) { this.shiftId = shiftId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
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
    public BigDecimal getInvoiceDiscountPercent() { return invoiceDiscountPercent; }
    public void setInvoiceDiscountPercent(BigDecimal v) { this.invoiceDiscountPercent = v; }
    public BigDecimal getInvoiceDiscountAmount() { return invoiceDiscountAmount; }
    public void setInvoiceDiscountAmount(BigDecimal v) { this.invoiceDiscountAmount = v; }
    public String getItems() { return items; }
    public void setItems(String items) { this.items = items; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public OffsetDateTime getUpdatedAt() { return super.getUpdatedAt(); }
}
