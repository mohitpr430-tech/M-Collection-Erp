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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GST compliance scanner + issue workflow. The scanner READS transactions and
 * records issues — it never rewrites tax values to hide errors.
 */
@Service
public class GstComplianceService {

    private final GstComplianceIssueRepository issues;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public GstComplianceService(GstComplianceIssueRepository issues, CompanyRepository companies,
                                JdbcTemplate jdbc, AuditService audit) {
        this.issues = issues;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Scan the given period's snapshots for compliance findings. */
    @Transactional
    public Map<String, Object> scan(String period) {
        SecurityUtils.requirePermission(Permissions.GST_COMPLIANCE_VIEW);
        UUID companyId = companies.requirePrimary().getId();
        int created = 0;
        List<Map<String, Object>> snapshots = jdbc.queryForList("""
                SELECT id::text, source_type, document_no, customer_gstin, supplier_gstin,
                       taxable_value, cgst, sgst, igst, invoice_total
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid AND return_period = ?
                """, companyId, period);
        for (Map<String, Object> s : snapshots) {
            String ref = str(s.get("source_type")) + " " + str(s.get("document_no"));
            // customer GSTIN format on B2B
            String gstin = str(s.get("customer_gstin"));
            if ("B2B".equals(str(s.get("supply_type")))) {
                if (gstin == null || gstin.isBlank()) {
                    created += raise(companyId, period, "HIGH", "MISSING_CUSTOMER_GSTIN",
                            "GST_SNAPSHOT", UUID.fromString(str(s.get("id"))), ref,
                            "B2B supply without customer GSTIN",
                            "Capture the registered customer's GSTIN or correct the supply type");
                } else {
                    GstinValidator.Result v = GstinValidator.validate(gstin);
                    if (!v.valid()) {
                        created += raise(companyId, period, "HIGH", "INVALID_CUSTOMER_GSTIN",
                                "GST_SNAPSHOT", UUID.fromString(str(s.get("id"))), ref,
                                "Customer GSTIN format invalid: " + v.error(),
                                "Correct the GSTIN; format validation is not verification");
                    }
                }
            }
            if (str(s.get("pos_state_code")) == null || String.valueOf(s.get("pos_state_code")).isBlank()) {
                created += raise(companyId, period, "MEDIUM", "POS_STATE_UNKNOWN",
                        "GST_SNAPSHOT", UUID.fromString(str(s.get("id"))), ref,
                        "Place-of-supply state code could not be determined from the customer master",
                        "Record the customer's GST state (or 2-digit state code) for correct CGST/SGST/IGST attribution");
            }
            // tax component consistency: taxable × implied rate ≈ posted components
            BigDecimal taxable = bd(s.get("taxable_value"));
            BigDecimal posted = bd(s.get("cgst")).add(bd(s.get("sgst"))).add(bd(s.get("igst")));
            if (taxable.signum() > 0 && posted.signum() == 0
                    && !"EXPORT".equals(str(s.get("supply_type")))) {
                created += raise(companyId, period, "MEDIUM", "ZERO_TAX_ON_TAXABLE",
                        "GST_SNAPSHOT", UUID.fromString(str(s.get("id"))), ref,
                        "Taxable supply with zero tax — check rate configuration or exempt treatment",
                        "Verify the product tax classification and rate rule effective dates");
            }
        }
        // failed accounting events in the period (duplicates, missing config, …)
        List<Map<String, Object>> failed = jdbc.queryForList("""
                SELECT id::text, source_type, event_type, left(coalesce(last_error,''), 260) AS err
                FROM accounting_events WHERE company_id = ?::uuid
                  AND status IN ('FAILED','DEAD_LETTER')
                  AND date(created_at) BETWEEN (date_trunc('month', ?::date)) AND (date_trunc('month', ?::date) + interval '1 month - 1 day')
                """, companyId, java.time.LocalDate.parse(period + "-01"), java.time.LocalDate.parse(period + "-01"));
        for (Map<String, Object> e : failed) {
            created += raise(companyId, period, "HIGH", "ACCOUNTING_EVENT_FAILED",
                    str(e.get("source_type")), null, str(e.get("source_type")) + "/" + str(e.get("event_type")),
                    "Accounting event failed: " + str(e.get("err")),
                    "Fix the cause and requeue via POST /accounting/events/{id}/requeue");
        }
        return Map.of("period", period, "issuesCreated", created);
    }

    private int raise(UUID companyId, String period, String severity, String type, String sourceType,
                      UUID sourceId, String ref, String description, String suggestion) {
        // idempotent per (type, source, period): skip if an OPEN issue already exists
        Integer existing = jdbc.queryForObject("""
                SELECT COUNT(*) FROM gst_compliance_issues
                WHERE company_id = ?::uuid AND issue_type = ? AND status IN ('OPEN','IN_PROGRESS')
                  AND (source_id IS NOT DISTINCT FROM ?::uuid) AND period = ?
                """, Integer.class, companyId, type, sourceId, period);
        if (existing != null && existing > 0) return 0;
        GstComplianceIssue i = new GstComplianceIssue();
        i.setCompanyId(companyId);
        i.setSeverity(severity);
        i.setIssueType(type);
        i.setSourceType(sourceType);
        i.setSourceId(sourceId);
        i.setSourceRef(ref);
        i.setDescription(description);
        i.setSuggestedResolution(suggestion);
        i.setPeriod(period);
        issues.save(i);
        return 1;
    }

    @Transactional(readOnly = true)
    public List<GstComplianceIssue> list(String status) {
        return issues.findByCompanyIdAndStatusOrderByCreatedAtDesc(
                companies.requirePrimary().getId(), status == null || status.isBlank() ? "OPEN" : status);
    }

    @Transactional
    public GstComplianceIssue resolve(UUID id, String status, String note) {
        SecurityUtils.requirePermission(Permissions.GST_COMPLIANCE_RESOLVE);
        if (note == null || note.isBlank()) {
            throw new ApiExceptions.ValidationException("A resolution note is required (audit)");
        }
        GstComplianceIssue i = issues.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Issue not found"));
        if (!List.of(GstComplianceIssue.ST_IN_PROGRESS, GstComplianceIssue.ST_RESOLVED,
                GstComplianceIssue.ST_WAIVED).contains(status)) {
            throw new ApiExceptions.ValidationException("Unsupported issue status");
        }
        i.setStatus(status);
        i.setResolvedBy(SecurityUtils.currentUser().userId());
        i.setResolvedAt(OffsetDateTime.now());
        i.setResolutionNote(note);
        audit.record("GST_ISSUE_" + status, "GST_COMPLIANCE_ISSUE", id, Map.of("note", note));
        return i;
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return java.math.BigDecimal.ZERO;
        return v instanceof java.math.BigDecimal b ? b : new java.math.BigDecimal(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
