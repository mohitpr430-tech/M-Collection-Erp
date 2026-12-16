package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** One B2B row of an imported GSTR-2B statement. */
@Entity
@Table(name = "gst_2b_records")
public class Gst2bRecord extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "import_id", nullable = false)
    private UUID importId;

    @Column(name = "supplier_gstin", nullable = false, length = 15)
    private String supplierGstin;

    @Column(name = "supplier_name", length = 160)
    private String supplierName;

    @Column(name = "invoice_no", nullable = false, length = 60)
    private String invoiceNo;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "taxable_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal taxableValue;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal sgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal igst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cess = BigDecimal.ZERO;

    @Column(name = "itc_available", nullable = false)
    private boolean itcAvailable = true;

    @Column(name = "reverse_charge", nullable = false)
    private boolean reverseCharge;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> raw;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getImportId() { return importId; }
    public void setImportId(UUID v) { this.importId = v; }
    public String getSupplierGstin() { return supplierGstin; }
    public void setSupplierGstin(String v) { this.supplierGstin = v; }
    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String v) { this.supplierName = v; }
    public String getInvoiceNo() { return invoiceNo; }
    public void setInvoiceNo(String v) { this.invoiceNo = v; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate v) { this.invoiceDate = v; }
    public BigDecimal getTaxableValue() { return taxableValue; }
    public void setTaxableValue(BigDecimal v) { this.taxableValue = v; }
    public BigDecimal getCgst() { return cgst; }
    public void setCgst(BigDecimal v) { this.cgst = v; }
    public BigDecimal getSgst() { return sgst; }
    public void setSgst(BigDecimal v) { this.sgst = v; }
    public BigDecimal getIgst() { return igst; }
    public void setIgst(BigDecimal v) { this.igst = v; }
    public BigDecimal getCess() { return cess; }
    public void setCess(BigDecimal v) { this.cess = v; }
    public boolean isItcAvailable() { return itcAvailable; }
    public void setItcAvailable(boolean v) { this.itcAvailable = v; }
    public boolean isReverseCharge() { return reverseCharge; }
    public void setReverseCharge(boolean v) { this.reverseCharge = v; }
    public Map<String, Object> getRaw() { return raw; }
    public void setRaw(Map<String, Object> v) { this.raw = v; }
}
