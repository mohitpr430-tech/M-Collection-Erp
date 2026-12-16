package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Accounting voucher (JV/PV/RV/CV/OB/EX/DEP). Posted vouchers are immutable —
 * corrections go through a linked reversal voucher (reversal_of_id).
 */
@Entity
@Table(name = "journal_vouchers")
public class JournalVoucher extends VersionedEntity {

    public static final String T_JV = "JV";
    public static final String T_PV = "PV";
    public static final String T_RV = "RV";
    public static final String T_CV = "CV";
    public static final String T_OB = "OB";
    public static final String T_EX = "EX";
    public static final String T_DEP = "DEP";

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_PENDING = "PENDING_APPROVAL";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_REVERSED = "REVERSED";
    public static final String ST_REJECTED = "REJECTED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "voucher_no", nullable = false, length = 30)
    private String voucherNo;

    @Column(name = "voucher_type", nullable = false, length = 5)
    private String voucherType;

    @Column(name = "voucher_date", nullable = false)
    private LocalDate voucherDate;

    @Column(name = "reference_no", length = 60)
    private String referenceNo;

    @Column(columnDefinition = "text")
    private String narration;

    @Column(nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "reversal_of_id")
    private UUID reversalOfId;

    @Column(name = "source_type", length = 40)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "total_debit", nullable = false, precision = 18, scale = 4)
    private BigDecimal totalDebit = BigDecimal.ZERO;

    @Column(name = "total_credit", nullable = false, precision = 18, scale = 4)
    private BigDecimal totalCredit = BigDecimal.ZERO;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "submitted_by")
    private UUID submittedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    @Column(name = "reversed_at")
    private OffsetDateTime reversedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getVoucherNo() { return voucherNo; }
    public void setVoucherNo(String v) { this.voucherNo = v; }
    public String getVoucherType() { return voucherType; }
    public void setVoucherType(String v) { this.voucherType = v; }
    public LocalDate getVoucherDate() { return voucherDate; }
    public void setVoucherDate(LocalDate v) { this.voucherDate = v; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String v) { this.referenceNo = v; }
    public String getNarration() { return narration; }
    public void setNarration(String v) { this.narration = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getReversalOfId() { return reversalOfId; }
    public void setReversalOfId(UUID v) { this.reversalOfId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public BigDecimal getTotalDebit() { return totalDebit; }
    public void setTotalDebit(BigDecimal v) { this.totalDebit = v; }
    public BigDecimal getTotalCredit() { return totalCredit; }
    public void setTotalCredit(BigDecimal v) { this.totalCredit = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
    public UUID getSubmittedBy() { return submittedBy; }
    public void setSubmittedBy(UUID v) { this.submittedBy = v; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID v) { this.approvedBy = v; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID v) { this.postedBy = v; }
    public UUID getReversedBy() { return reversedBy; }
    public void setReversedBy(UUID v) { this.reversedBy = v; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime v) { this.postedAt = v; }
    public OffsetDateTime getReversedAt() { return reversedAt; }
    public void setReversedAt(OffsetDateTime v) { this.reversedAt = v; }
}
