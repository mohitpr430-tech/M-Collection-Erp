package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** IMMUTABLE tax snapshot of a completed supply — never rewritten by later rate changes. */
@Entity
@Table(name = "gst_invoice_snapshots")
public class GstInvoiceSnapshot extends BaseEntity {

    public static final String SRC_POS_SALE = "POS_SALE";
    public static final String SRC_WHOLESALE_INVOICE = "WHOLESALE_INVOICE";
    public static final String SRC_ECOMMERCE = "ECOMMERCE";
    public static final String SRC_SALES_CREDIT_NOTE = "SALES_CREDIT_NOTE";
    public static final String SRC_SALES_DEBIT_NOTE = "SALES_DEBIT_NOTE";
    public static final String SRC_PURCHASE = "PURCHASE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source_type", nullable = false, length = 30)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "document_no", nullable = false, length = 40)
    private String documentNo;

    @Column(name = "document_date", nullable = false)
    private LocalDate documentDate;

    @Column(name = "registration_id")
    private UUID registrationId;

    @Column(name = "supplier_gstin", length = 15)
    private String supplierGstin;

    @Column(name = "customer_gstin", length = 15)
    private String customerGstin;

    @Column(name = "customer_name", length = 160)
    private String customerName;

    @Column(name = "supply_type", nullable = false, length = 10)
    private String supplyType;

    @Column(name = "pos_state_code", nullable = false, length = 2)
    private String posStateCode;

    @Column(name = "home_state_code", length = 2)
    private String homeStateCode;

    @Column(name = "reverse_charge", nullable = false)
    private boolean reverseCharge;

    @Column(name = "taxable_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal taxableValue;

    @Column(name = "discount_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal discountValue = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal sgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal igst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cess = BigDecimal.ZERO;

    @Column(name = "invoice_total", nullable = false, precision = 18, scale = 4)
    private BigDecimal invoiceTotal;

    @Column(name = "round_off", nullable = false, precision = 18, scale = 4)
    private BigDecimal roundOff = BigDecimal.ZERO;

    @Column(name = "e_invoice_status", nullable = false, length = 20)
    private String eInvoiceStatus = "NOT_REQUIRED";

    @Column(name = "return_period", nullable = false, length = 10)
    private String returnPeriod;

    @Column(name = "voucher_id")
    private UUID voucherId;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getDocumentNo() { return documentNo; }
    public void setDocumentNo(String v) { this.documentNo = v; }
    public LocalDate getDocumentDate() { return documentDate; }
    public void setDocumentDate(LocalDate v) { this.documentDate = v; }
    public UUID getRegistrationId() { return registrationId; }
    public void setRegistrationId(UUID v) { this.registrationId = v; }
    public String getSupplierGstin() { return supplierGstin; }
    public void setSupplierGstin(String v) { this.supplierGstin = v; }
    public String getCustomerGstin() { return customerGstin; }
    public void setCustomerGstin(String v) { this.customerGstin = v; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String v) { this.customerName = v; }
    public String getSupplyType() { return supplyType; }
    public void setSupplyType(String v) { this.supplyType = v; }
    public String getPosStateCode() { return posStateCode; }
    public void setPosStateCode(String v) { this.posStateCode = v; }
    public String getHomeStateCode() { return homeStateCode; }
    public void setHomeStateCode(String v) { this.homeStateCode = v; }
    public boolean isReverseCharge() { return reverseCharge; }
    public void setReverseCharge(boolean v) { this.reverseCharge = v; }
    public BigDecimal getTaxableValue() { return taxableValue; }
    public void setTaxableValue(BigDecimal v) { this.taxableValue = v; }
    public BigDecimal getDiscountValue() { return discountValue; }
    public void setDiscountValue(BigDecimal v) { this.discountValue = v; }
    public BigDecimal getCgst() { return cgst; }
    public void setCgst(BigDecimal v) { this.cgst = v; }
    public BigDecimal getSgst() { return sgst; }
    public void setSgst(BigDecimal v) { this.sgst = v; }
    public BigDecimal getIgst() { return igst; }
    public void setIgst(BigDecimal v) { this.igst = v; }
    public BigDecimal getCess() { return cess; }
    public void setCess(BigDecimal v) { this.cess = v; }
    public BigDecimal getInvoiceTotal() { return invoiceTotal; }
    public void setInvoiceTotal(BigDecimal v) { this.invoiceTotal = v; }
    public BigDecimal getRoundOff() { return roundOff; }
    public void setRoundOff(BigDecimal v) { this.roundOff = v; }
    public String getEInvoiceStatus() { return eInvoiceStatus; }
    public void setEInvoiceStatus(String v) { this.eInvoiceStatus = v; }
    public String getReturnPeriod() { return returnPeriod; }
    public void setReturnPeriod(String v) { this.returnPeriod = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
}
