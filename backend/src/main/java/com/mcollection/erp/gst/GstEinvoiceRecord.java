package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * E-invoice lifecycle per snapshot. IRN/ACK values ONLY from a stored IRP
 * response; status stays NOT_CONFIGURED until credentials exist.
 */
@Entity
@Table(name = "gst_einvoice_records")
public class GstEinvoiceRecord extends VersionedEntity {

    public static final String ST_NOT_CONFIGURED = "NOT_CONFIGURED";
    public static final String ST_ELIGIBLE = "ELIGIBLE";
    public static final String ST_REQUESTED = "REQUESTED";
    public static final String ST_GENERATED = "GENERATED";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @Column(nullable = false, length = 20)
    private String status = ST_NOT_CONFIGURED;

    @Column(length = 64)
    private String irn;

    @Column(name = "ack_no", length = 30)
    private String ackNo;

    @Column(name = "ack_date")
    private OffsetDateTime ackDate;

    @Column(name = "signed_qr", columnDefinition = "text")
    private String signedQr;

    @Column(name = "signed_invoice", columnDefinition = "text")
    private String signedInvoice;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "irp_response", columnDefinition = "jsonb")
    private Map<String, Object> irpResponse;

    @Column(name = "error_message", length = 400)
    private String errorMessage;

    @Column(name = "requested_by")
    private UUID requestedBy;

    @Column(name = "requested_at")
    private OffsetDateTime requestedAt;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getSnapshotId() { return snapshotId; }
    public void setSnapshotId(UUID v) { this.snapshotId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getIrn() { return irn; }
    public void setIrn(String v) { this.irn = v; }
    public String getAckNo() { return ackNo; }
    public void setAckNo(String v) { this.ackNo = v; }
    public OffsetDateTime getAckDate() { return ackDate; }
    public void setAckDate(OffsetDateTime v) { this.ackDate = v; }
    public String getSignedQr() { return signedQr; }
    public void setSignedQr(String v) { this.signedQr = v; }
    public String getSignedInvoice() { return signedInvoice; }
    public void setSignedInvoice(String v) { this.signedInvoice = v; }
    public Map<String, Object> getIrpResponse() { return irpResponse; }
    public void setIrpResponse(Map<String, Object> v) { this.irpResponse = v; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String v) { this.errorMessage = v; }
    public UUID getRequestedBy() { return requestedBy; }
    public void setRequestedBy(UUID v) { this.requestedBy = v; }
    public OffsetDateTime getRequestedAt() { return requestedAt; }
    public void setRequestedAt(OffsetDateTime v) { this.requestedAt = v; }
    public OffsetDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(OffsetDateTime v) { this.cancelledAt = v; }
    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String v) { this.cancelReason = v; }
}
