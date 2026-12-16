package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Operating expense claim: draft → approval → posted voucher → payment. */
@Entity
@Table(name = "expense_records")
public class ExpenseRecord extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_PENDING = "PENDING_APPROVAL";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_PARTIALLY_PAID = "PARTIALLY_PAID";
    public static final String ST_PAID = "PAID";
    public static final String ST_REJECTED = "REJECTED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "expense_no", nullable = false, length = 30)
    private String expenseNo;

    @Column(length = 60)
    private String category;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(length = 120)
    private String payee;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    @Column(name = "payment_mode", nullable = false, length = 10)
    private String paymentMode = "CREDIT";

    @Column(name = "bank_account_id")
    private UUID bankAccountId;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "reference_no", length = 60)
    private String referenceNo;

    @Column(length = 300)
    private String description;

    @Column(nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getExpenseNo() { return expenseNo; }
    public void setExpenseNo(String v) { this.expenseNo = v; }
    public String getCategory() { return category; }
    public void setCategory(String v) { this.category = v; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID v) { this.accountId = v; }
    public String getPayee() { return payee; }
    public void setPayee(String v) { this.payee = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String v) { this.paymentMode = v; }
    public UUID getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(UUID v) { this.bankAccountId = v; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public void setExpenseDate(LocalDate v) { this.expenseDate = v; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate v) { this.dueDate = v; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String v) { this.referenceNo = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID v) { this.approvedBy = v; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID v) { this.postedBy = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
