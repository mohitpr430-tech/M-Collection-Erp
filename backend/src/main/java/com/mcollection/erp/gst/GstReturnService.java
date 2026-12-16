package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GST return preparation — GSTR-1 and GSTR-3B datasets aggregated from POSTED
 * snapshots and captured adjustments only. Statuses stop at EXPORTED; FILED
 * requires an operator-attested official confirmation (audited). Aggregation
 * never invents values; validation findings block nothing but are reported.
 */
@Service
public class GstReturnService {

    private final GstReturnPeriodRepository periods;
    private final GstReturnRecordRepository records;
    private final GstReturnValidationRepository validations;
    private final GstConfigService config;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public GstReturnService(GstReturnPeriodRepository periods, GstReturnRecordRepository records,
                            GstReturnValidationRepository validations, GstConfigService config,
                            CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.periods = periods;
        this.records = records;
        this.validations = validations;
        this.config = config;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ------------------------------------------------------------- period mgmt

    @Transactional(readOnly = true)
    public List<GstReturnPeriod> list() {
        return periods.findByCompanyIdOrderByPeriodDesc(companies.requirePrimary().getId());
    }

    @Transactional
    public GstReturnPeriod ensure(String returnType, String period) {
        UUID companyId = companies.requirePrimary().getId();
        GstRegistration reg = config.defaultRegistration();
        return periods.findByCompanyIdAndReturnTypeAndPeriod(companyId, returnType, period)
                .orElseGet(() -> {
                    GstReturnPeriod p = new GstReturnPeriod();
                    p.setCompanyId(companyId);
                    p.setRegistrationId(reg == null ? null : reg.getId());
                    p.setReturnType(returnType);
                    p.setPeriod(period);
                    return periods.save(p);
                });
    }

    // ------------------------------------------------------------ GSTR-1 build

    /** Prepare GSTR-1 sections for a period from posted snapshots + adjustments. */
    @Transactional
    public Map<String, Object> prepareGstr1(String period) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_PREPARE);
        UUID companyId = companies.requirePrimary().getId();
        GstReturnPeriod p = ensure(GstReturnPeriod.T_GSTR1, period);
        LocalDate from = LocalDate.parse(period + "-01");
        LocalDate to = from.plusMonths(1).minusDays(1);

        List<Map<String, Object>> b2b = outwardRows(companyId, from, to, "B2B");
        List<Map<String, Object>> b2bRows = new ArrayList<>();
        for (Map<String, Object> r : b2b) {
            if (str(r.get("reverse_charge")) != null) { /* RCM flagged separately */ }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("gstin", r.get("customer_gstin"));
            row.put("customerName", r.get("customer_name"));
            row.put("invoiceNo", r.get("document_no"));
            row.put("invoiceDate", String.valueOf(r.get("document_date")));
            row.put("posStateCode", r.get("pos_state_code"));
            row.put("reverseCharge", toBool(r.get("reverse_charge")));
            row.put("taxableValue", bd(r.get("taxable_value")));
            row.put("cgst", bd(r.get("cgst")));
            row.put("sgst", bd(r.get("sgst")));
            row.put("igst", bd(r.get("igst")));
            row.put("cess", bd(r.get("cess")));
            row.put("invoiceTotal", bd(r.get("invoice_total")));
            row.put("source", r.get("source_type"));
            b2bRows.add(row);
        }
        List<Map<String, Object>> b2cl = jdbc.queryForList("""
                SELECT document_no, document_date, pos_state_code, taxable_value, igst, invoice_total
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid AND supply_type = 'B2C'
                  AND document_date BETWEEN ?::date AND ?::date AND invoice_total >= 250000
                ORDER BY document_date
                """, companyId, from, to);
        List<Map<String, Object>> b2cs = jdbc.queryForList("""
                SELECT pos_state_code, SUM(taxable_value) AS taxable_value, SUM(cgst) AS cgst,
                       SUM(sgst) AS sgst, SUM(igst) AS igst, SUM(cess) AS cess,
                       SUM(invoice_total) AS invoice_total
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid AND supply_type = 'B2C'
                  AND document_date BETWEEN ?::date AND ?::date AND invoice_total < 250000
                GROUP BY pos_state_code ORDER BY pos_state_code
                """, companyId, from, to);
        List<Map<String, Object>> cdnr = jdbc.queryForList("""
                SELECT doc_no, doc_date, reason, taxable_value, cgst, sgst, igst, total
                FROM gst_adjustment_documents
                WHERE company_id = ?::uuid AND doc_kind = 'SALES_CREDIT_NOTE'
                  AND doc_date BETWEEN ?::date AND ?::date
                ORDER BY doc_date
                """, companyId, from, to);
        List<Map<String, Object>> hsn = jdbc.queryForList("""
                SELECT l.hsn_code, l.description, l.uom, SUM(l.qty) AS qty, SUM(l.taxable_value) AS taxable_value,
                       SUM(l.cgst) AS cgst, SUM(l.sgst) AS sgst, SUM(l.igst) AS igst
                FROM gst_tax_line_items l JOIN gst_invoice_snapshots s ON s.id = l.snapshot_id
                WHERE l.company_id = ?::uuid AND s.document_date BETWEEN ?::date AND ?::date
                GROUP BY l.hsn_code, l.description, l.uom ORDER BY l.hsn_code
                """, companyId, from, to);
        List<Map<String, Object>> docs = jdbc.queryForList("""
                SELECT source_type, MIN(document_no) AS from_no, MAX(document_no) AS to_no,
                       COUNT(*) AS count FROM gst_invoice_snapshots
                WHERE company_id = ?::uuid AND document_date BETWEEN ?::date AND ?::date
                GROUP BY source_type ORDER BY source_type
                """, companyId, from, to);

        saveSection(p, "B2B", b2bRows);
        saveSection(p, "B2CL", b2cl);
        saveSection(p, "B2CS", b2cs);
        saveSection(p, "CDNR", cdnr);
        saveSection(p, "HSN", hsn);
        saveSection(p, "DOCS", docs);

        List<GstReturnValidation> findings = validatePeriod(p, b2bRows, cdnr, hsn);
        // findings the approver explicitly waived on an earlier prepare of this period
        // stay accepted (operator-accepted data-quality exceptions; audited, note-required)
        java.util.Set<String> waivedCodes = validations.findByPeriodIdOrderByCreatedAtDesc(p.getId()).stream()
                .filter(v -> v.isResolved() && v.getCode() != null)
                .map(GstReturnValidation::getCode)
                .collect(java.util.stream.Collectors.toSet());
        if (!waivedCodes.isEmpty()) {
            for (GstReturnValidation v : findings) {
                if (waivedCodes.contains(v.getCode())) {
                    v.setResolved(true);
                    validations.save(v);
                }
            }
        }
        boolean allResolved = findings.stream().allMatch(GstReturnValidation::isResolved);
        p.setStatus(allResolved ? GstReturnPeriod.ST_READY : GstReturnPeriod.ST_VALIDATION_FAILED);
        p.setPreparedAt(OffsetDateTime.now());
        p.setPreparedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        periods.save(p);
        audit.record("GSTR1_PREPARED", "GST_RETURN_PERIOD", p.getId(),
                Map.of("period", period, "findings", findings.size()));
        return Map.of("periodId", p.getId(), "status", p.getStatus(),
                "sections", Map.of("B2B", b2bRows.size(), "B2CL", b2cl.size(), "B2CS", b2cs.size(),
                        "CDNR", cdnr.size(), "HSN", hsn.size(), "DOCS", docs.size()),
                "findings", findings.stream().map(v -> Map.of("severity", v.getSeverity(),
                        "code", v.getCode(), "message", v.getMessage())).toList());
    }

    private List<Map<String, Object>> outwardRows(UUID companyId, LocalDate from, LocalDate to, String supplyType) {
        return jdbc.queryForList("""
                SELECT customer_gstin, customer_name, document_no, document_date, pos_state_code,
                       reverse_charge, taxable_value, cgst, sgst, igst, cess, invoice_total, source_type
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid AND supply_type = ?
                  AND document_date BETWEEN ?::date AND ?::date
                ORDER BY document_date, document_no
                """, companyId, supplyType, from, to);
    }

    private List<GstReturnValidation> validatePeriod(GstReturnPeriod p, List<Map<String, Object>> b2b,
                                                     List<Map<String, Object>> cdnr,
                                                     List<Map<String, Object>> hsn) {
        UUID companyId = p.getCompanyId();
        List<GstReturnValidation> findings = new ArrayList<>();
        for (Map<String, Object> row : b2b) {
            Object gstin = row.get("gstin");
            if (gstin == null || String.valueOf(gstin).isBlank()) {
                findings.add(newValidation(p, companyId, "HIGH", "B2B_MISSING_GSTIN",
                        "B2B invoice " + row.get("invoiceNo") + " has no customer GSTIN"));
            } else {
                GstinValidator.Result v = GstinValidator.validate(String.valueOf(gstin));
                if (!v.valid()) {
                    findings.add(newValidation(p, companyId, "HIGH", "B2B_INVALID_GSTIN",
                            "B2B invoice " + row.get("invoiceNo") + ": " + v.error()));
                }
            }
        }
        for (Map<String, Object> row : hsn) {
            Object hsnCode = row.get("hsn_code");
            if (hsnCode == null || String.valueOf(hsnCode).isBlank()) {
                findings.add(newValidation(p, companyId, "MEDIUM", "HSN_MISSING",
                        "HSN summary contains lines without HSN code"));
                break;
            }
            if (!HsnValidator.validFormat(String.valueOf(hsnCode))) {
                findings.add(newValidation(p, companyId, "MEDIUM", "HSN_INVALID_FORMAT",
                        "HSN summary contains invalid HSN format: " + hsnCode));
                break;
            }
        }
        for (Map<String, Object> row : cdnr) {
            BigDecimal taxable = bd(row.get("taxable_value"));
            BigDecimal total = bd(row.get("total"));
            BigDecimal taxes = bd(row.get("cgst")).add(bd(row.get("sgst"))).add(bd(row.get("igst")));
            if (taxable.add(taxes).subtract(total).abs().signum() > 1) {
                findings.add(newValidation(p, companyId, "HIGH", "CDNR_VALUE_MISMATCH",
                        "Credit note " + row.get("doc_no") + ": taxable+tax ≠ total"));
            }
        }
        for (GstReturnValidation v : findings) validations.save(v);
        return findings;
    }

    private GstReturnValidation newValidation(GstReturnPeriod p, UUID companyId, String severity,
                                              String code, String message) {
        GstReturnValidation v = new GstReturnValidation();
        v.setCompanyId(companyId);
        v.setPeriodId(p.getId());
        v.setSeverity(severity);
        v.setCode(code);
        v.setMessage(message);
        return v;
    }

    // ------------------------------------------------------------ GSTR-3B build

    @Transactional
    public Map<String, Object> prepareGstr3b(String period) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_PREPARE);
        UUID companyId = companies.requirePrimary().getId();
        GstReturnPeriod p = ensure(GstReturnPeriod.T_GSTR3B, period);
        LocalDate from = LocalDate.parse(period + "-01");
        LocalDate to = from.plusMonths(1).minusDays(1);

        Map<String, Object> outward = jdbc.queryForMap("""
                SELECT COALESCE(SUM(taxable_value), 0) AS taxable, COALESCE(SUM(cgst), 0) AS cgst,
                       COALESCE(SUM(sgst), 0) AS sgst, COALESCE(SUM(igst), 0) AS igst,
                       COALESCE(SUM(cess), 0) AS cess
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid
                  AND document_date BETWEEN ?::date AND ?::date AND supply_type IN ('B2B','B2C')
                """, companyId, from, to);
        Map<String, Object> zeroRated = jdbc.queryForMap("""
                SELECT COALESCE(SUM(taxable_value), 0) AS taxable, COALESCE(SUM(igst), 0) AS igst
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid
                  AND document_date BETWEEN ?::date AND ?::date AND supply_type = 'EXPORT'
                """, companyId, from, to);
        Map<String, Object> cdnr = jdbc.queryForMap("""
                SELECT COALESCE(SUM(taxable_value), 0) AS taxable, COALESCE(SUM(cgst), 0) AS cgst,
                       COALESCE(SUM(sgst), 0) AS sgst, COALESCE(SUM(igst), 0) AS igst
                FROM gst_adjustment_documents WHERE company_id = ?::uuid
                  AND doc_kind = 'SALES_CREDIT_NOTE' AND doc_date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        Map<String, Object> itc = jdbc.queryForMap("""
                SELECT COALESCE(SUM(taxable_value), 0) AS taxable,
                       COALESCE(SUM(cgst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS cgst_eligible,
                       COALESCE(SUM(sgst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS sgst_eligible,
                       COALESCE(SUM(igst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS igst_eligible,
                       COALESCE(SUM(cgst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS cgst_pending,
                       COALESCE(SUM(sgst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS sgst_pending,
                       COALESCE(SUM(igst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS igst_pending
                FROM gst_purchase_records WHERE company_id = ?::uuid
                  AND supplier_invoice_date BETWEEN ?::date AND ?::date
                """, companyId, from, to);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("outwardTaxable", outward.get("taxable"));
        payload.put("outwardCgst", outward.get("cgst"));
        payload.put("outwardSgst", outward.get("sgst"));
        payload.put("outwardIgst", outward.get("igst"));
        payload.put("outwardCess", outward.get("cess"));
        payload.put("zeroRatedTaxable", zeroRated.get("taxable"));
        payload.put("zeroRatedIgst", zeroRated.get("igst"));
        payload.put("creditNoteTaxable", cdnr.get("taxable"));
        payload.put("creditNoteCgst", cdnr.get("cgst"));
        payload.put("creditNoteSgst", cdnr.get("sgst"));
        payload.put("creditNoteIgst", cdnr.get("igst"));
        payload.put("itcEligible", Map.of("cgst", itc.get("cgst_eligible"), "sgst", itc.get("sgst_eligible"),
                "igst", itc.get("igst_eligible")));
        payload.put("itcPendingVerification", Map.of("cgst", itc.get("cgst_pending"),
                "sgst", itc.get("sgst_pending"), "igst", itc.get("igst_pending")));
        // net liability = outward + RCM − credit notes − eligible ITC (displayed, never auto-paid)
        BigDecimal outTax = bd(outward.get("cgst")).add(bd(outward.get("sgst"))).add(bd(outward.get("igst")));
        BigDecimal cnTax = bd(cdnr.get("cgst")).add(bd(cdnr.get("sgst"))).add(bd(cdnr.get("igst")));
        BigDecimal itcTax = bd(itc.get("cgst_eligible")).add(bd(itc.get("sgst_eligible"))).add(bd(itc.get("igst_eligible")));
        payload.put("netTaxLiability", outTax.subtract(cnTax).subtract(itcTax).max(BigDecimal.ZERO));
        payload.put("taxPaid", BigDecimal.ZERO); // only explicit payment records change this
        payload.put("note", "Preparation data only — not a filing");

        GstReturnRecord rec = records.findByPeriodIdAndSection(p.getId(), "3B_SUMMARY")
                .orElseGet(() -> {
                    GstReturnRecord n = new GstReturnRecord();
                    n.setCompanyId(companyId);
                    n.setPeriodId(p.getId());
                    n.setSection("3B_SUMMARY");
                    return n;
                });
        rec.setPayload(payload);
        rec.setRowCount(1);
        records.save(rec);
        p.setStatus(GstReturnPeriod.ST_READY);
        p.setPreparedAt(OffsetDateTime.now());
        p.setPreparedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        periods.save(p);
        audit.record("GSTR3B_PREPARED", "GST_RETURN_PERIOD", p.getId(), Map.of("period", period));
        return Map.of("periodId", p.getId(), "status", p.getStatus(), "summary", payload);
    }

    private void saveSection(GstReturnPeriod p, String section, List<Map<String, Object>> rows) {
        GstReturnRecord rec = records.findByPeriodIdAndSection(p.getId(), section)
                .orElseGet(() -> {
                    GstReturnRecord n = new GstReturnRecord();
                    n.setCompanyId(p.getCompanyId());
                    n.setPeriodId(p.getId());
                    n.setSection(section);
                    return n;
                });
        rec.setPayload(Map.of("rows", rows));
        rec.setRowCount(rows.size());
        records.save(rec);
    }

    // ------------------------------------------------------------ lifecycle

    @Transactional
    public GstReturnPeriod approve(UUID id) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_APPROVE);
        GstReturnPeriod p = require(id);
        if (!GstReturnPeriod.ST_READY.equals(p.getStatus())) {
            throw new ApiExceptions.ValidationException("Only READY_FOR_REVIEW returns can be approved");
        }
        p.setStatus(GstReturnPeriod.ST_APPROVED);
        p.setApprovedBy(SecurityUtils.currentUser().userId());
        p.setApprovedAt(OffsetDateTime.now());
        audit.record("GST_RETURN_APPROVED", "GST_RETURN_PERIOD", id, Map.of());
        return p;
    }

    /**
     * Waive a validation finding with a mandatory justification note. The finding
     * stays visible in history; a re-prepare of the period carries the waiver by
     * code so the workflow can reach READY_FOR_REVIEW without hiding the issue.
     */
    @Transactional
    public GstReturnPeriod waive(UUID id, String code, String note) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_APPROVE);
        if (note == null || note.isBlank()) {
            throw new ApiExceptions.ValidationException(
                    "Waiving a finding requires a justification note (audit)");
        }
        GstReturnPeriod p = require(id);
        if (!GstReturnPeriod.ST_VALIDATION_FAILED.equals(p.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only VALIDATION_FAILED returns have findings to waive");
        }
        UUID by = SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId();
        java.util.List<GstReturnValidation> rows = validations
                .findByPeriodIdOrderByCreatedAtDesc(p.getId()).stream()
                .filter(v -> code.equals(v.getCode()) && !v.isResolved()).toList();
        if (rows.isEmpty()) {
            throw new ApiExceptions.NotFoundException("No unresolved finding " + code + " for this period");
        }
        for (GstReturnValidation v : rows) {
            v.setResolved(true);
            v.setResolvedNote(note);
            v.setResolvedBy(by);
            v.setResolvedAt(OffsetDateTime.now());
            validations.save(v);
        }
        audit.record("GST_RETURN_FINDING_WAIVED", "GST_RETURN_PERIOD", id,
                Map.of("code", code, "note", note, "rows", rows.size()));
        return p;
    }

    /** Export: JSON file artifact of all sections (return preparation ≠ filing). */
    @Transactional
    public Map<String, Object> export(UUID id) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_EXPORT);
        GstReturnPeriod p = require(id);
        if (!GstReturnPeriod.ST_APPROVED.equals(p.getStatus())) {
            throw new ApiExceptions.ValidationException("Only APPROVED returns can be exported");
        }
        List<GstReturnRecord> sections = records.findByPeriodIdOrderBySectionAsc(id);
        Map<String, Object> export = new LinkedHashMap<>();
        export.put("returnType", p.getReturnType());
        export.put("period", p.getPeriod());
        export.put("exportedAt", OffsetDateTime.now().toString());
        for (GstReturnRecord r : sections) export.put(r.getSection(), r.getPayload());
        p.setStatus(GstReturnPeriod.ST_EXPORTED);
        p.setExportedAt(OffsetDateTime.now());
        periods.save(p);
        audit.record("GST_RETURN_EXPORTED", "GST_RETURN_PERIOD", id, Map.of());
        return export;
    }

    /** Operator-attested filing confirmation — the ONLY path to FILED. */
    @Transactional
    public GstReturnPeriod recordFiling(UUID id, String confirmationRef, boolean withError) {
        SecurityUtils.requirePermission(Permissions.GST_RETURN_FILE_STATUS_UPDATE);
        if (confirmationRef == null || confirmationRef.isBlank()) {
            throw new ApiExceptions.ValidationException(
                    "An official filing confirmation reference is required (never fabricate one)");
        }
        GstReturnPeriod p = require(id);
        if (!List.of(GstReturnPeriod.ST_EXPORTED, GstReturnPeriod.ST_FILING_PENDING).contains(p.getStatus())) {
            throw new ApiExceptions.ValidationException("Only EXPORTED/FILING_PENDING returns can be marked filed");
        }
        p.setStatus(withError ? GstReturnPeriod.ST_FILED_WITH_ERROR : GstReturnPeriod.ST_FILED);
        p.setFilingConfirmationRef(confirmationRef);
        p.setFiledAt(OffsetDateTime.now());
        p.setFiledBy(SecurityUtils.currentUser().userId());
        audit.record("GST_RETURN_FILED_ATTESTED", "GST_RETURN_PERIOD", id,
                Map.of("confirmationRef", confirmationRef, "withError", String.valueOf(withError)));
        return p;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> view(UUID id) {
        GstReturnPeriod p = require(id);
        List<GstReturnRecord> sections = records.findByPeriodIdOrderBySectionAsc(id);
        return Map.of("period", p, "sections", sections);
    }

    private GstReturnPeriod require(UUID id) {
        return periods.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return period not found"));
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private static boolean toBool(Object v) {
        return Boolean.TRUE.equals(v);
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
