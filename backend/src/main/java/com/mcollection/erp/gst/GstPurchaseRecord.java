package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Supplier invoice / ITC record. Eligibility defaults to PENDING_VERIFICATION. */
@Entity
@Table(name = "gst_purchase_records")
public class GstPurchaseRecord extends VersionedEntity {

    public static final String ITC_ELIGIBLE = "ELIGIBLE";
    public static final String ITC_INELIGIBLE = "INELIGIBLE";
    public static final String ITC_BLOCKED = "BLOCKED";
    public static final String ITC_REVERSAL_REQUIRED = "REVERSAL_REQUIRED";
    public static final String ITC_PENDING_VERIFICATION = "PENDING_VERIFICATION";
    public static final String ITC_NOT_APPLICABLE = "NOT_APPLICABLE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "supplier_id")
    private UUID supplierId;

    @Column(name = "supplier_gstin", length = 15)
    private String supplierGstin;

    @Column(name = "supplier_invoice_no", nullable = false, length = 60)
    private String supplierInvoiceNo;

    @Column(name = "supplier_invoice_date", nullable = false)
    private LocalDate supplierInvoiceDate;

    @Column(name = "grn_id")
    private UUID grnId;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "hsn_summary", length = 200)
    private String hsnSummary;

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

    @Column(name = "reverse_charge", nullable = false)
    private boolean reverseCharge;

    @Column(name = "itc_eligibility", nullable = false, length = 30)
    private String itcEligibility = ITC_PENDING_VERIFICATION;

    @Column(name = "itc_reviewed_by")
    private UUID itcReviewedBy;

    @Column(name = "itc_reviewed_at")
    private OffsetDateTime itcReviewedAt;

    @Column(name = "itc_review_note", length = 300)
    private String itcReviewNote;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "recon_status", nullable = false, length = 30)
    private String reconStatus = "NOT_RECONCILED";

    @Column(name = "return_period", nullable = false, length = 10)
    private String returnPeriod;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getSupplierId() { return supplierId; }
    public void setSupplierId(UUID v) { this.supplierId = v; }
    public String getSupplierGstin() { return supplierGstin; }
    public void setSupplierGstin(String v) { this.supplierGstin = v; }
    public String getSupplierInvoiceNo() { return supplierInvoiceNo; }
    public void setSupplierInvoiceNo(String v) { this.supplierInvoiceNo = v; }
    public LocalDate getSupplierInvoiceDate() { return supplierInvoiceDate; }
    public void setSupplierInvoiceDate(LocalDate v) { this.supplierInvoiceDate = v; }
    public UUID getGrnId() { return grnId; }
    public void setGrnId(UUID v) { this.grnId = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getHsnSummary() { return hsnSummary; }
    public void setHsnSummary(String v) { this.hsnSummary = v; }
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
    public boolean isReverseCharge() { return reverseCharge; }
    public void setReverseCharge(boolean v) { this.reverseCharge = v; }
    public String getItcEligibility() { return itcEligibility; }
    public void setItcEligibility(String v) { this.itcEligibility = v; }
    public UUID getItcReviewedBy() { return itcReviewedBy; }
    public void setItcReviewedBy(UUID v) { this.itcReviewedBy = v; }
    public OffsetDateTime getItcReviewedAt() { return itcReviewedAt; }
    public void setItcReviewedAt(OffsetDateTime v) { this.itcReviewedAt = v; }
    public String getItcReviewNote() { return itcReviewNote; }
    public void setItcReviewNote(String v) { this.itcReviewNote = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public String getReconStatus() { return reconStatus; }
    public void setReconStatus(String v) { this.reconStatus = v; }
    public String getReturnPeriod() { return returnPeriod; }
    public void setReturnPeriod(String v) { this.returnPeriod = v; }
}
