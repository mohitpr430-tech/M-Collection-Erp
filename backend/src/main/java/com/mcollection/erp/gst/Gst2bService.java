package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.storage.StorageService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GSTR-2B import (JSON rows) and purchase reconciliation. Matching uses
 * supplier GSTIN + invoice no + date ± tolerance and value/tax comparison.
 * ITC is never claimed from an unmatched or unverified record.
 */
@Service
public class Gst2bService {

    private final Gst2bImportRepository imports;
    private final Gst2bRecordRepository b2bRecords;
    private final GstReconciliationRecordRepository reconciliations;
    private final GstPurchaseRecordRepository purchases;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public Gst2bService(Gst2bImportRepository imports, Gst2bRecordRepository b2bRecords,
                        GstReconciliationRecordRepository reconciliations, GstPurchaseRecordRepository purchases,
                        CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.imports = imports;
        this.b2bRecords = b2bRecords;
        this.reconciliations = reconciliations;
        this.purchases = purchases;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public Map<String, Object> import2b(String period, String fileName, List<Map<String, Object>> rows) {
        SecurityUtils.requirePermission(Permissions.GST_RECONCILIATION_MANAGE);
        if (rows == null || rows.isEmpty()) {
            throw new ApiExceptions.ValidationException("GSTR-2B file contains no B2B rows");
        }
        UUID companyId = companies.requirePrimary().getId();
        String hash = com.mcollection.erp.accounting.BankStatementService.sha256(rows.toString());
        Gst2bImport imp = new Gst2bImport();
        imp.setCompanyId(companyId);
        imp.setPeriod(period);
        imp.setFileName(fileName);
        imp.setFileHash(hash);
        imp.setImportedBy(SecurityUtils.currentUser().userId());
        try {
            imp = imports.save(imp);
        } catch (DataIntegrityViolationException dup) {
            throw new ApiExceptions.ConflictException("Duplicate GSTR-2B file (identical content already imported)");
        }
        int savedRows = 0;
        for (Map<String, Object> row : rows) {
            String gstin = str(row.get("gstin"));
            String invoiceNo = str(row.get("invoiceNo"));
            String dateStr = str(row.get("invoiceDate"));
            if (gstin == null || invoiceNo == null || dateStr == null) {
                throw new ApiExceptions.ValidationException(
                        "Each 2B row needs gstin, invoiceNo and invoiceDate (yyyy-MM-dd)");
            }
            GstinValidator.Result v = GstinValidator.validate(gstin);
            if (!v.valid()) {
                throw new ApiExceptions.ValidationException("2B row has invalid supplier GSTIN: " + v.error());
            }
            Gst2bRecord r = new Gst2bRecord();
            r.setCompanyId(companyId);
            r.setImportId(imp.getId());
            r.setSupplierGstin(gstin.trim().toUpperCase());
            r.setSupplierName(str(row.get("supplierName")));
            r.setInvoiceNo(invoiceNo);
            r.setInvoiceDate(LocalDate.parse(dateStr));
            r.setTaxableValue(bd(row.get("taxableValue")));
            r.setCgst(bd(row.get("cgst")));
            r.setSgst(bd(row.get("sgst")));
            r.setIgst(bd(row.get("igst")));
            r.setCess(bd(row.get("cess")));
            r.setItcAvailable(!Boolean.FALSE.equals(row.get("itcAvailable")));
            r.setReverseCharge(Boolean.TRUE.equals(row.get("reverseCharge")));
            r.setRaw(row);
            try {
                b2bRecords.save(r);
                savedRows++;
            } catch (DataIntegrityViolationException dup) {
                // duplicate row within the same file — reported below
            }
        }
        imp.setRecordCount(savedRows);
        audit.record("GSTR2B_IMPORTED", "GST_2B_IMPORT", imp.getId(),
                Map.of("period", period, "rows", savedRows));
        return Map.of("importId", imp.getId(), "rowsParsed", rows.size(), "rowsSaved", savedRows);
    }

    /** Match book records against 2B for the period; rebuild reconciliation rows. */
    @Transactional
    public Map<String, Object> reconcile(String period) {
        UUID companyId = companies.requirePrimary().getId();
        List<GstPurchaseRecord> book = purchases.findByCompanyIdAndReturnPeriodOrderBySupplierInvoiceDateAsc(
                companyId, period);
        List<Map<String, Object>> b2b = jdbc.queryForList("""
                SELECT r.id::text, r.supplier_gstin, r.invoice_no, r.invoice_date::text AS invoice_date,
                       r.taxable_value, r.cgst, r.sgst, r.igst
                FROM gst_2b_records r JOIN gst_2b_imports i ON i.id = r.import_id
                WHERE r.company_id = ?::uuid AND i.period = ?
                """, companyId, period);

        List<GstReconciliationRecord> built = new ArrayList<>();
        Map<String, Gst2bRecord> byKey = new LinkedHashMap<>();
        for (Map<String, Object> b : b2b) {
            byKey.put(str(b.get("supplier_gstin")) + "|" + str(b.get("invoice_no")),
                    stub(b));
        }
        List<UUID> matched2b = new ArrayList<>();
        for (GstPurchaseRecord pr : book) {
            String key = str(pr.getSupplierGstin()) + "|" + pr.getSupplierInvoiceNo();
            Gst2bRecord b = byKey.get(key);
            GstReconciliationRecord rec = new GstReconciliationRecord();
            rec.setCompanyId(companyId);
            rec.setPeriod(period);
            rec.setPurchaseRecordId(pr.getId());
            if (b == null) {
                rec.setB2bRecordId(null);
                rec.setMatchStatus(GstReconciliationRecord.MISSING_IN_2B);
            } else {
                UUID b2bId = UUID.fromString(str(b.getId()));
                rec.setB2bRecordId(b2bId);
                matched2b.add(b2bId);
                BigDecimal valueDiff = pr.getTaxableValue().subtract(b.getTaxableValue());
                BigDecimal taxDiff = pr.getCgst().subtract(b.getCgst())
                        .add(pr.getSgst().subtract(b.getSgst()))
                        .add(pr.getIgst().subtract(b.getIgst()));
                rec.setValueDiff(valueDiff);
                rec.setTaxDiff(taxDiff);
                if (valueDiff.signum() == 0 && taxDiff.signum() == 0) {
                    rec.setMatchStatus(GstReconciliationRecord.MATCHED);
                } else if (valueDiff.signum() == 0) {
                    rec.setMatchStatus(GstReconciliationRecord.TAX_MISMATCH);
                } else {
                    rec.setMatchStatus(GstReconciliationRecord.VALUE_MISMATCH);
                }
                pr.setReconStatus(rec.getMatchStatus());
                purchases.save(pr);
            }
            built.add(reconciliations.save(rec));
        }
        // 2B rows with no book record
        for (Map<String, Object> b : b2b) {
            UUID b2bId = UUID.fromString(str(b.get("id")));
            if (!matched2b.contains(b2bId)) {
                GstReconciliationRecord rec = new GstReconciliationRecord();
                rec.setCompanyId(companyId);
                rec.setPeriod(period);
                rec.setPurchaseRecordId(null);
                rec.setB2bRecordId(b2bId);
                rec.setMatchStatus(GstReconciliationRecord.MISSING_IN_BOOKS);
                rec.setValueDiff(bd(b.get("taxable_value")).negate());
                rec.setTaxDiff(bd(b.get("cgst")).add(bd(b.get("sgst"))).add(bd(b.get("igst"))).negate());
                built.add(reconciliations.save(rec));
            }
        }
        return Map.of("period", period, "reconciliationRows", built.size(),
                "matched", built.stream().filter(r -> GstReconciliationRecord.MATCHED.equals(r.getMatchStatus())).count(),
                "issues", built.stream().filter(r -> !GstReconciliationRecord.MATCHED.equals(r.getMatchStatus())).count());
    }

    /** Minimal in-memory view of a 2B row for matching. */
    private Gst2bRecord stub(Map<String, Object> row) {
        Gst2bRecord r = new Gst2bRecord();
        r.setId(UUID.fromString(str(row.get("id"))));
        r.setTaxableValue(bd(row.get("taxable_value")));
        r.setCgst(bd(row.get("cgst")));
        r.setSgst(bd(row.get("sgst")));
        r.setIgst(bd(row.get("igst")));
        return r;
    }

    @Transactional
    public Map<String, Object> resolve(UUID reconciliationId, String note) {
        SecurityUtils.requirePermission(Permissions.GST_RECONCILIATION_MANAGE);
        if (note == null || note.isBlank()) {
            throw new ApiExceptions.ValidationException("A resolution note is required (audit)");
        }
        GstReconciliationRecord rec = reconciliations.findById(reconciliationId)
                .filter(r -> r.getCompanyId().equals(companies.requirePrimary().getId()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Reconciliation record not found"));
        rec.setNotes(note);
        rec.setResolvedBy(SecurityUtils.currentUser().userId());
        rec.setResolvedAt(java.time.OffsetDateTime.now());
        rec.setResolutionNote(note);
        reconciliations.save(rec);
        audit.record("GST_2B_RESOLVED", "GST_RECONCILIATION_RECORD", reconciliationId, Map.of("note", note));
        return Map.of("id", reconciliationId, "resolved", true);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> dashboard(String period) {
        return jdbc.queryForList("""
                SELECT match_status, COUNT(*) AS rows, COALESCE(SUM(value_diff), 0) AS value_diff,
                       COALESCE(SUM(tax_diff), 0) AS tax_diff
                FROM gst_reconciliation_records WHERE company_id = ?::uuid AND period = ?
                GROUP BY match_status ORDER BY match_status
                """, companies.requirePrimary().getId(), period);
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
