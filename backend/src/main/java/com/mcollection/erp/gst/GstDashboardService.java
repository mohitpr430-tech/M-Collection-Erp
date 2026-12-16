package com.mcollection.erp.gst;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** GST dashboard — real database values only, with calculated ≠ paid distinctions. */
@Service
public class GstDashboardService {

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final GstConfigService config;

    public GstDashboardService(CompanyRepository companies, JdbcTemplate jdbc, GstConfigService config) {
        this.companies = companies;
        this.jdbc = jdbc;
        this.config = config;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> dashboard(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.GST_VIEW);
        UUID companyId = companies.requirePrimary().getId();
        Map<String, Object> sales = jdbc.queryForMap("""
                SELECT COALESCE(SUM(taxable_value), 0) AS taxable, COALESCE(SUM(cgst), 0) AS cgst,
                       COALESCE(SUM(sgst), 0) AS sgst, COALESCE(SUM(igst), 0) AS igst,
                       COALESCE(SUM(cess), 0) AS cess
                FROM gst_invoice_snapshots WHERE company_id = ?::uuid
                  AND document_date BETWEEN ?::date AND ?::date AND supply_type IN ('B2B','B2C')
                """, companyId, from, to);
        Map<String, Object> itc = jdbc.queryForMap("""
                SELECT COALESCE(SUM(cgst), 0) AS cgst, COALESCE(SUM(sgst), 0) AS sgst,
                       COALESCE(SUM(igst), 0) AS igst,
                       COALESCE(SUM(cgst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS cgst_eligible,
                       COALESCE(SUM(sgst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS sgst_eligible,
                       COALESCE(SUM(igst) FILTER (WHERE itc_eligibility = 'ELIGIBLE'), 0) AS igst_eligible,
                       COALESCE(SUM(cgst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS cgst_pending,
                       COALESCE(SUM(sgst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS sgst_pending,
                       COALESCE(SUM(igst) FILTER (WHERE itc_eligibility = 'PENDING_VERIFICATION'), 0) AS igst_pending
                FROM gst_purchase_records WHERE company_id = ?::uuid
                  AND supplier_invoice_date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        BigDecimal outputTax = bd(sales.get("cgst")).add(bd(sales.get("sgst"))).add(bd(sales.get("igst")));
        BigDecimal eligibleItc = bd(itc.get("cgst_eligible")).add(bd(itc.get("sgst_eligible"))).add(bd(itc.get("igst_eligible")));
        BigDecimal pendingItc = bd(itc.get("cgst_pending")).add(bd(itc.get("sgst_pending"))).add(bd(itc.get("igst_pending")));
        List<Map<String, Object>> returns = jdbc.queryForList("""
                SELECT return_type, period, status FROM gst_return_periods
                WHERE company_id = ?::uuid ORDER BY period DESC, return_type LIMIT 12
                """, companyId);
        List<Map<String, Object>> recon = jdbc.queryForList("""
                SELECT period, match_status, COUNT(*) AS rows FROM gst_reconciliation_records
                WHERE company_id = ?::uuid GROUP BY period, match_status ORDER BY period DESC LIMIT 12
                """, companyId);
        List<Map<String, Object>> einv = jdbc.queryForList("""
                SELECT status, COUNT(*) AS rows FROM gst_einvoice_records WHERE company_id = ?::uuid
                GROUP BY status
                """, companyId);
        List<Map<String, Object>> ewb = jdbc.queryForList("""
                SELECT status, COUNT(*) AS rows FROM gst_ewaybill_records WHERE company_id = ?::uuid
                GROUP BY status
                """, companyId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", Map.of("from", from.toString(), "to", to.toString()));
        out.put("totalTaxableSales", sales.get("taxable"));
        out.put("outputCgst", sales.get("cgst"));
        out.put("outputSgst", sales.get("sgst"));
        out.put("outputIgst", sales.get("igst"));
        out.put("totalItc", bd(itc.get("cgst")).add(bd(itc.get("sgst"))).add(bd(itc.get("igst"))));
        out.put("eligibleItc", eligibleItc);
        out.put("pendingVerificationItc", pendingItc);
        out.put("itcReversal", BigDecimal.ZERO); // reversal records surface when configured
        out.put("netTaxLiabilityCalculated", outputTax.subtract(eligibleItc).max(BigDecimal.ZERO));
        out.put("taxPaid", BigDecimal.ZERO); // only explicit payment records create this value
        out.put("returnStatuses", returns);
        out.put("reconciliation", recon);
        out.put("einvoiceStatus", einv);
        out.put("ewaybillStatus", ewb);
        out.put("registration", config.defaultRegistration() == null ? null
                : Map.of("gstin", config.defaultRegistration().getGstin(),
                        "verificationStatus", config.defaultRegistration().getVerificationStatus()));
        out.put("generatedAt", java.time.OffsetDateTime.now().toString());
        return out;
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }
}
