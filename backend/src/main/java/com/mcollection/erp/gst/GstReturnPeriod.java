package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One return workflow per registration/type/period. Status stops at EXPORTED
 * unless an operator attests an official filing confirmation (audited).
 */
@Entity
@Table(name = "gst_return_periods")
public class GstReturnPeriod extends VersionedEntity {

    public static final String T_GSTR1 = "GSTR1";
    public static final String T_GSTR3B = "GSTR3B";
    public static final String T_GSTR9 = "GSTR9";
    public static final String T_GSTR2B = "GSTR2B";

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_AGGREGATED = "DATA_AGGREGATED";
    public static final String ST_VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String ST_READY = "READY_FOR_REVIEW";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_EXPORTED = "EXPORTED";
    public static final String ST_FILING_PENDING = "FILING_PENDING";
    public static final String ST_FILED = "FILED";
    public static final String ST_FILED_WITH_ERROR = "FILED_WITH_ERROR";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "registration_id")
    private UUID registrationId;

    @Column(name = "return_type", nullable = false, length = 10)
    private String returnType;

    @Column(nullable = false, length = 10)
    private String period;

    @Column(nullable = false, length = 30)
    private String status = ST_DRAFT;

    @Column(name = "prepared_at")
    private OffsetDateTime preparedAt;

    @Column(name = "prepared_by")
    private UUID preparedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "exported_at")
    private OffsetDateTime exportedAt;

    @Column(name = "filing_confirmation_ref", length = 100)
    private String filingConfirmationRef;

    @Column(name = "filed_at")
    private OffsetDateTime filedAt;

    @Column(name = "filed_by")
    private UUID filedBy;

    @Column(length = 300)
    private String notes;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getRegistrationId() { return registrationId; }
    public void setRegistrationId(UUID v) { this.registrationId = v; }
    public String getReturnType() { return returnType; }
    public void setReturnType(String v) { this.returnType = v; }
    public String getPeriod() { return period; }
    public void setPeriod(String v) { this.period = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public OffsetDateTime getPreparedAt() { return preparedAt; }
    public void setPreparedAt(OffsetDateTime v) { this.preparedAt = v; }
    public UUID getPreparedBy() { return preparedBy; }
    public void setPreparedBy(UUID v) { this.preparedBy = v; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID v) { this.approvedBy = v; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime v) { this.approvedAt = v; }
    public OffsetDateTime getExportedAt() { return exportedAt; }
    public void setExportedAt(OffsetDateTime v) { this.exportedAt = v; }
    public String getFilingConfirmationRef() { return filingConfirmationRef; }
    public void setFilingConfirmationRef(String v) { this.filingConfirmationRef = v; }
    public OffsetDateTime getFiledAt() { return filedAt; }
    public void setFiledAt(OffsetDateTime v) { this.filedAt = v; }
    public UUID getFiledBy() { return filedBy; }
    public void setFiledBy(UUID v) { this.filedBy = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
}
