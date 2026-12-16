package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * E-invoice and e-way bill integration frameworks. No IRP/GSP credentials are
 * configured in this deployment: generation endpoints record eligibility and
 * fail with a precise configuration error — IRN/EWB numbers are NEVER
 * fabricated, and status only advances on a stored official response.
 */
@Service
public class GstPortalService {

    private final GstEinvoiceRecordRepository einvoices;
    private final GstEwaybillRecordRepository ewaybills;
    private final GstInvoiceSnapshotRepository snapshots;
    private final GstConfigService config;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public GstPortalService(GstEinvoiceRecordRepository einvoices, GstEwaybillRecordRepository ewaybills,
                            GstInvoiceSnapshotRepository snapshots, GstConfigService config,
                            CompanyRepository companies, AuditService audit,
                            org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.einvoices = einvoices;
        this.ewaybills = ewaybills;
        this.snapshots = snapshots;
        this.config = config;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // -------------------------------------------------------------- e-invoice

    @Transactional
    public Map<String, Object> requestEinvoice(UUID snapshotId) {
        SecurityUtils.requirePermission(Permissions.GST_EINVOICE_MANAGE);
        GstInvoiceSnapshot s = snapshots.findByIdAndCompanyId(snapshotId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GST snapshot not found"));
        if (!"B2B".equals(s.getSupplyType())) {
            throw new ApiExceptions.ValidationException("E-invoicing applies to B2B supplies only");
        }
        GstCompanyProfile profile = config.profile();
        if (!profile.isEinvoiceApplicable()) {
            throw new ApiExceptions.ValidationException(
                    "E-invoicing is not marked applicable in the company GST profile");
        }
        GstEinvoiceRecord rec = einvoices.findBySnapshotId(snapshotId).orElseGet(() -> {
            GstEinvoiceRecord n = new GstEinvoiceRecord();
            n.setCompanyId(companies.requirePrimary().getId());
            n.setSnapshotId(snapshotId);
            return n;
        });
        rec.setStatus(GstEinvoiceRecord.ST_REQUESTED);
        rec.setRequestedBy(SecurityUtils.currentUser().userId());
        rec.setRequestedAt(OffsetDateTime.now());
        rec.setErrorMessage(null);
        // Connector step (authorized IRP only): no credentials configured →
        // honest failure; the record keeps REQUESTED for retry once configured.
        rec.setStatus(GstEinvoiceRecord.ST_FAILED);
        rec.setErrorMessage("IRP connector NOT_CONFIGURED — no authorized credentials in this deployment; "
                + "IRN/ACK can only be stored from a real IRP response");
        einvoices.save(rec);
        s.setEInvoiceStatus(GstEinvoiceRecord.ST_FAILED);
        snapshots.save(s);
        audit.record("GST_EINVOICE_REQUESTED", "GST_EINVOICE_RECORD", rec.getId(),
                Map.of("snapshotId", snapshotId, "outcome", "NOT_CONFIGURED"));
        return Map.of("snapshotId", snapshotId, "status", rec.getStatus(),
                "message", rec.getErrorMessage());
    }

    /** Store an official IRP response (operator-provided; IRN never fabricated). */
    @Transactional
    public Map<String, Object> recordIrpResponse(UUID snapshotId, Map<String, Object> response) {
        SecurityUtils.requirePermission(Permissions.GST_EINVOICE_MANAGE);
        String irn = str(response.get("irn"));
        String ackNo = str(response.get("ackNo"));
        if (irn == null || irn.isBlank() || ackNo == null || ackNo.isBlank()) {
            throw new ApiExceptions.ValidationException(
                    "An official IRN and acknowledgement number from the IRP are required");
        }
        GstInvoiceSnapshot s = snapshots.findByIdAndCompanyId(snapshotId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GST snapshot not found"));
        GstEinvoiceRecord rec = einvoices.findBySnapshotId(snapshotId).orElseGet(() -> {
            GstEinvoiceRecord n = new GstEinvoiceRecord();
            n.setCompanyId(companies.requirePrimary().getId());
            n.setSnapshotId(snapshotId);
            return n;
        });
        rec.setStatus(GstEinvoiceRecord.ST_GENERATED);
        rec.setIrn(irn);
        rec.setAckNo(ackNo);
        rec.setAckDate(OffsetDateTime.now());
        rec.setSignedQr(str(response.get("signedQr")));
        rec.setSignedInvoice(str(response.get("signedInvoice")));
        rec.setIrpResponse(response);
        rec.setErrorMessage(null);
        einvoices.save(rec);
        s.setEInvoiceStatus(GstEinvoiceRecord.ST_GENERATED);
        snapshots.save(s);
        audit.record("GST_EINVOICE_GENERATED", "GST_EINVOICE_RECORD", rec.getId(),
                Map.of("irn", irn, "ackNo", ackNo, "source", "operator-attested IRP response"));
        return Map.of("status", rec.getStatus(), "irn", irn);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> einvoiceForSnapshot(UUID snapshotId) {
        return einvoices.findBySnapshotId(snapshotId)
                .map(r -> Map.<String, Object>of("status", r.getStatus(), "irn", String.valueOf(r.getIrn()),
                        "ackNo", String.valueOf(r.getAckNo()), "error", String.valueOf(r.getErrorMessage())))
                .orElse(Map.of("status", "NOT_REQUESTED"));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> einvoiceRegister() {
        return jdbcList("""
                SELECT s.document_no, s.document_date::text AS document_date, s.supply_type,
                       s.invoice_total, e.status, e.irn, e.ack_no, e.error_message
                FROM gst_einvoice_records e JOIN gst_invoice_snapshots s ON s.id = e.snapshot_id
                WHERE e.company_id = ?::uuid ORDER BY e.created_at DESC LIMIT 200
                """);
    }

    // -------------------------------------------------------------- e-way bill

    @Transactional
    public Map<String, Object> generateEwayBill(Map<String, Object> req) {
        SecurityUtils.requirePermission(Permissions.GST_EWAYBILL_MANAGE);
        GstCompanyProfile profile = config.profile();
        BigDecimal value = bd(req.get("value"));
        boolean applicable = profile.isEwaybillApplicable()
                && value.compareTo(profile.getEwaybillThreshold()) >= 0;
        GstEwaybillRecord rec = new GstEwaybillRecord();
        rec.setCompanyId(companies.requirePrimary().getId());
        rec.setSourceType(str(req.get("sourceType")));
        rec.setSourceId(req.get("sourceId") == null ? null : UUID.fromString(str(req.get("sourceId"))));
        rec.setDocType(str(req.get("docType")));
        rec.setDocNo(str(req.get("docNo")));
        rec.setDocDate(req.get("docDate") == null ? LocalDate.now() : LocalDate.parse(str(req.get("docDate"))));
        rec.setFromGstin(str(req.get("fromGstin")));
        rec.setFromLocation(str(req.get("fromLocation")));
        rec.setToGstin(str(req.get("toGstin")));
        rec.setToLocation(str(req.get("toLocation")));
        rec.setGoodsDescription(str(req.get("goodsDescription")));
        rec.setHsn(str(req.get("hsn")));
        rec.setQty(bd(req.get("qty")));
        rec.setValue(value);
        rec.setTransporterId(str(req.get("transporterId")));
        rec.setTransportMode(str(req.get("transportMode")));
        rec.setVehicleNo(str(req.get("vehicleNo")));
        rec.setDistanceKm(req.get("distanceKm") == null ? null : Integer.valueOf(str(req.get("distanceKm"))));
        rec.setCreatedBy(SecurityUtils.currentUser().userId());
        if (!applicable) {
            rec.setStatus(GstEwaybillRecord.ST_ELIGIBLE);
            rec.setErrorMessage("Not applicable under the configured e-way bill rules "
                    + "(applicability " + profile.isEwaybillApplicable() + ", value " + value + ")");
        } else {
            // Portal connector step: no credentials → honest failure, never a fake EWB
            rec.setStatus(GstEwaybillRecord.ST_FAILED);
            rec.setErrorMessage("E-way bill portal connector NOT_CONFIGURED — no authorized credentials "
                    + "in this deployment; EWB numbers can only be stored from a real portal response");
        }
        rec = ewaybills.save(rec);
        audit.record("GST_EWAYBILL_REQUESTED", "GST_EWAYBILL_RECORD", rec.getId(),
                Map.of("status", rec.getStatus(), "applicable", String.valueOf(applicable)));
        return Map.of("id", rec.getId(), "status", rec.getStatus(), "message", rec.getErrorMessage());
    }

    /** Store an official portal response (operator-provided; EWB number never fabricated). */
    @Transactional
    public Map<String, Object> recordEwbResponse(UUID id, Map<String, Object> response) {
        SecurityUtils.requirePermission(Permissions.GST_EWAYBILL_MANAGE);
        String ewbNo = str(response.get("ewbNo"));
        if (ewbNo == null || ewbNo.isBlank()) {
            throw new ApiExceptions.ValidationException("An official e-way bill number is required");
        }
        GstEwaybillRecord rec = ewaybills.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("E-way bill record not found"));
        rec.setStatus(GstEwaybillRecord.ST_GENERATED);
        rec.setEwbNo(ewbNo);
        rec.setGeneratedAt(OffsetDateTime.now());
        rec.setPortalResponse(response);
        rec.setErrorMessage(null);
        ewaybills.save(rec);
        audit.record("GST_EWAYBILL_GENERATED", "GST_EWAYBILL_RECORD", id,
                Map.of("ewbNo", ewbNo, "source", "operator-attested portal response"));
        return Map.of("status", rec.getStatus(), "ewbNo", ewbNo);
    }

    @Transactional
    public Map<String, Object> cancelEwayBill(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.GST_EWAYBILL_MANAGE);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A cancellation reason is required");
        }
        GstEwaybillRecord rec = ewaybills.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("E-way bill record not found"));
        rec.setStatus(GstEwaybillRecord.ST_CANCELLED);
        rec.setErrorMessage("Cancelled: " + reason);
        ewaybills.save(rec);
        audit.record("GST_EWAYBILL_CANCELLED", "GST_EWAYBILL_RECORD", id, Map.of("reason", reason));
        return Map.of("status", rec.getStatus());
    }

    @Transactional(readOnly = true)
    public GstEwaybillRecord ewaybillRecord(UUID id) {
        return ewaybills.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("E-way bill record not found"));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> ewaybillRegister() {
        return jdbcList("""
                SELECT id::text, doc_no, doc_date::text AS doc_date, status, ewb_no, value, error_message
                FROM gst_ewaybill_records WHERE company_id = ?::uuid
                ORDER BY created_at DESC LIMIT 200
                """);
    }

    private List<Map<String, Object>> jdbcList(String sql) {
        return jdbc.queryForList(sql, companies.requirePrimary().getId());
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
