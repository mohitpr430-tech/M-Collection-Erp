package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Match between a book purchase record and a GSTR-2B record for one period. */
@Entity
@Table(name = "gst_reconciliation_records")
public class GstReconciliationRecord extends VersionedEntity {

    public static final String MATCHED = "MATCHED";
    public static final String PARTIALLY_MATCHED = "PARTIALLY_MATCHED";
    public static final String MISSING_IN_BOOKS = "MISSING_IN_BOOKS";
    public static final String MISSING_IN_2B = "MISSING_IN_2B";
    public static final String VALUE_MISMATCH = "VALUE_MISMATCH";
    public static final String TAX_MISMATCH = "TAX_MISMATCH";
    public static final String DUPLICATE = "DUPLICATE";
    public static final String PENDING_REVIEW = "PENDING_REVIEW";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 10)
    private String period;

    @Column(name = "purchase_record_id")
    private UUID purchaseRecordId;

    @Column(name = "b2b_record_id")
    private UUID b2bRecordId;

    @Column(name = "match_status", nullable = false, length = 30)
    private String matchStatus;

    @Column(name = "value_diff", nullable = false, precision = 18, scale = 4)
    private BigDecimal valueDiff = BigDecimal.ZERO;

    @Column(name = "tax_diff", nullable = false, precision = 18, scale = 4)
    private BigDecimal taxDiff = BigDecimal.ZERO;

    @Column(length = 300)
    private String notes;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "resolution_note", length = 300)
    private String resolutionNote;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getPeriod() { return period; }
    public void setPeriod(String v) { this.period = v; }
    public UUID getPurchaseRecordId() { return purchaseRecordId; }
    public void setPurchaseRecordId(UUID v) { this.purchaseRecordId = v; }
    public UUID getB2bRecordId() { return b2bRecordId; }
    public void setB2bRecordId(UUID v) { this.b2bRecordId = v; }
    public String getMatchStatus() { return matchStatus; }
    public void setMatchStatus(String v) { this.matchStatus = v; }
    public BigDecimal getValueDiff() { return valueDiff; }
    public void setValueDiff(BigDecimal v) { this.valueDiff = v; }
    public BigDecimal getTaxDiff() { return taxDiff; }
    public void setTaxDiff(BigDecimal v) { this.taxDiff = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID v) { this.resolvedBy = v; }
    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime v) { this.resolvedAt = v; }
    public String getResolutionNote() { return resolutionNote; }
    public void setResolutionNote(String v) { this.resolutionNote = v; }
}
