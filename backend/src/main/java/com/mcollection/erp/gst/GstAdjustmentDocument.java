package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** GST credit/debit-note capture referencing the original document. */
@Entity
@Table(name = "gst_adjustment_documents")
public class GstAdjustmentDocument extends BaseEntity {

    public static final String SALES_CREDIT_NOTE = "SALES_CREDIT_NOTE";
    public static final String SALES_DEBIT_NOTE = "SALES_DEBIT_NOTE";
    public static final String PURCHASE_CREDIT_NOTE = "PURCHASE_CREDIT_NOTE";
    public static final String PURCHASE_DEBIT_NOTE = "PURCHASE_DEBIT_NOTE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "doc_kind", nullable = false, length = 20)
    private String docKind;

    @Column(name = "doc_no", nullable = false, length = 40)
    private String docNo;

    @Column(name = "doc_date", nullable = false)
    private LocalDate docDate;

    @Column(name = "source_type", nullable = false, length = 40)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "original_document_no", length = 40)
    private String originalDocumentNo;

    @Column(name = "original_document_date")
    private LocalDate originalDocumentDate;

    @Column(length = 300)
    private String reason;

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

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal total;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "return_period", nullable = false, length = 10)
    private String returnPeriod;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getDocKind() { return docKind; }
    public void setDocKind(String v) { this.docKind = v; }
    public String getDocNo() { return docNo; }
    public void setDocNo(String v) { this.docNo = v; }
    public LocalDate getDocDate() { return docDate; }
    public void setDocDate(LocalDate v) { this.docDate = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getOriginalDocumentNo() { return originalDocumentNo; }
    public void setOriginalDocumentNo(String v) { this.originalDocumentNo = v; }
    public LocalDate getOriginalDocumentDate() { return originalDocumentDate; }
    public void setOriginalDocumentDate(LocalDate v) { this.originalDocumentDate = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { this.reason = v; }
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
    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal v) { this.total = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public String getReturnPeriod() { return returnPeriod; }
    public void setReturnPeriod(String v) { this.returnPeriod = v; }
}
