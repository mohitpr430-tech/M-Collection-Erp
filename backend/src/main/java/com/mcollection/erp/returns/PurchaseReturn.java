package com.mcollection.erp.returns;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Supplier purchase return against an original GRN. Posted returns are immutable. */
@Entity
@Table(name = "purchase_returns")
public class PurchaseReturn extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_CANCELLED = "CANCELLED";

    public static final List<String> REASONS = List.of(
            "DAMAGED_PRODUCT", "WRONG_PRODUCT", "WRONG_SIZE", "INCORRECT_QUANTITY",
            "QUALITY_ISSUE", "SUPPLIER_AGREEMENT", "OTHER");

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "return_no", nullable = false, length = 40)
    private String returnNo;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "grn_id", nullable = false)
    private UUID grnId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "reason_code", nullable = false, length = 30)
    private String reasonCode;

    @Column(name = "reason_note", length = 500)
    private String reasonNote;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getReturnNo() { return returnNo; }
    public void setReturnNo(String returnNo) { this.returnNo = returnNo; }
    public UUID getSupplierId() { return supplierId; }
    public void setSupplierId(UUID supplierId) { this.supplierId = supplierId; }
    public UUID getGrnId() { return grnId; }
    public void setGrnId(UUID grnId) { this.grnId = grnId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getReasonNote() { return reasonNote; }
    public void setReasonNote(String reasonNote) { this.reasonNote = reasonNote; }
    public UUID getRequestedBy() { return requestedBy; }
    public void setRequestedBy(UUID requestedBy) { this.requestedBy = requestedBy; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID approvedBy) { this.approvedBy = approvedBy; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime approvedAt) { this.approvedAt = approvedAt; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID postedBy) { this.postedBy = postedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime postedAt) { this.postedAt = postedAt; }
}
