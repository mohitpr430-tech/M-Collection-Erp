package com.mcollection.erp.returns;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Supplier credit-note REFERENCE record (created automatically from posted
 * purchase returns). Application against invoices is read-only here; the full
 * settlement engine is Phase 7.
 */
@Entity
@Table(name = "supplier_credit_notes")
public class SupplierCreditNote extends VersionedEntity {

    public static final String ST_ISSUED = "ISSUED";
    public static final String ST_APPLIED = "APPLIED";
    public static final String ST_VOID = "VOID";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "credit_note_no", nullable = false, length = 40)
    private String creditNoteNo;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "return_id")
    private UUID returnId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_ISSUED;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate = LocalDate.now();

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getCreditNoteNo() { return creditNoteNo; }
    public void setCreditNoteNo(String creditNoteNo) { this.creditNoteNo = creditNoteNo; }
    public UUID getSupplierId() { return supplierId; }
    public void setSupplierId(UUID supplierId) { this.supplierId = supplierId; }
    public UUID getReturnId() { return returnId; }
    public void setReturnId(UUID returnId) { this.returnId = returnId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDate getIssueDate() { return issueDate; }
    public void setIssueDate(LocalDate issueDate) { this.issueDate = issueDate; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
}
