package com.mcollection.erp.payable;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Supplier invoice REFERENCE record — reconciliation-ready. Remaining payable
 * is always COMPUTED (invoice − advance − credit notes − paid), never stored.
 * Payment settlement engine is Phase 7; paid_amount stays 0 until then.
 */
@Entity
@Table(name = "supplier_invoice_references")
public class SupplierInvoiceReference extends VersionedEntity {

    public static final String ST_OPEN = "OPEN";
    public static final String ST_PART_PAID = "PART_PAID";
    public static final String ST_CLOSED = "CLOSED";
    public static final String ST_VOID = "VOID";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "invoice_no", nullable = false, length = 80)
    private String invoiceNo;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "po_id")
    private UUID poId;

    @Column(name = "grn_id")
    private UUID grnId;

    @Column(name = "invoice_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal invoiceAmount;

    @Column(name = "advance_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal advanceAmount = BigDecimal.ZERO;

    @Column(name = "input_cgst", nullable = false, precision = 19, scale = 4)
    private BigDecimal inputCgst = BigDecimal.ZERO;

    @Column(name = "input_sgst", nullable = false, precision = 19, scale = 4)
    private BigDecimal inputSgst = BigDecimal.ZERO;

    @Column(name = "input_igst", nullable = false, precision = 19, scale = 4)
    private BigDecimal inputIgst = BigDecimal.ZERO;

    @Column(name = "credit_note_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditNoteAmount = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "payment_terms", length = 200)
    private String paymentTerms;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_OPEN;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getSupplierId() { return supplierId; }
    public void setSupplierId(UUID supplierId) { this.supplierId = supplierId; }
    public String getInvoiceNo() { return invoiceNo; }
    public void setInvoiceNo(String invoiceNo) { this.invoiceNo = invoiceNo; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public UUID getPoId() { return poId; }
    public void setPoId(UUID poId) { this.poId = poId; }
    public UUID getGrnId() { return grnId; }
    public void setGrnId(UUID grnId) { this.grnId = grnId; }
    public BigDecimal getInvoiceAmount() { return invoiceAmount; }
    public void setInvoiceAmount(BigDecimal invoiceAmount) { this.invoiceAmount = invoiceAmount; }
    public BigDecimal getAdvanceAmount() { return advanceAmount; }
    public void setAdvanceAmount(BigDecimal advanceAmount) { this.advanceAmount = advanceAmount; }
    public BigDecimal getInputCgst() { return inputCgst; }
    public void setInputCgst(BigDecimal v) { this.inputCgst = v; }
    public BigDecimal getInputSgst() { return inputSgst; }
    public void setInputSgst(BigDecimal v) { this.inputSgst = v; }
    public BigDecimal getInputIgst() { return inputIgst; }
    public void setInputIgst(BigDecimal v) { this.inputIgst = v; }
    public BigDecimal getCreditNoteAmount() { return creditNoteAmount; }
    public void setCreditNoteAmount(BigDecimal creditNoteAmount) { this.creditNoteAmount = creditNoteAmount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public String getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(String paymentTerms) { this.paymentTerms = paymentTerms; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }

    public BigDecimal remaining() {
        return invoiceAmount.subtract(advanceAmount).subtract(creditNoteAmount).subtract(paidAmount);
    }
}
