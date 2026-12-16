package com.mcollection.erp.gst;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Central GST tax engine. Resolves the applicable APPROVED + effective rate
 * rule for a product classification and transaction date, then computes the
 * component split for the place-of-supply decision. No rate is invented: with
 * no configured rule the engine refuses — the caller records a compliance
 * issue. Historical snapshots are never recalculated.
 */
@Service
public class GstTaxEngine {

    public record ResolvedRate(UUID rateId, String name, BigDecimal cgstPct, BigDecimal sgstPct,
                               BigDecimal igstPct, BigDecimal utgstPct, BigDecimal cessPct,
                               String taxTreatment, String sourceReference) {}

    public record TaxSplit(BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst,
                           BigDecimal igst, BigDecimal cess, BigDecimal total) {}

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public GstTaxEngine(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    /** Resolve the applicable rate for a product's classification on a date. */
    @Transactional(readOnly = true)
    public ResolvedRate rateForProduct(UUID productId, LocalDate onDate, String supplyType) {
        UUID companyId = companies.requirePrimary().getId();
        var rows = jdbc.queryForList("""
                SELECT r.id::text, r.name, r.cgst_pct, r.sgst_pct, r.igst_pct, r.utgst_pct,
                       r.cess_pct, r.tax_treatment, r.source_reference
                FROM gst_product_tax_class c
                JOIN gst_rate_master r ON r.id = c.rate_id
                WHERE c.company_id = ?::uuid AND c.product_id = ?::uuid
                  AND c.effective_from <= ?::date AND (c.effective_until IS NULL OR c.effective_until >= ?::date)
                  AND r.status IN ('APPROVED','ACTIVE')
                  AND r.effective_from <= ?::date AND (r.effective_until IS NULL OR r.effective_until >= ?::date)
                  AND (r.supply_type = 'ANY' OR r.supply_type = ?)
                ORDER BY c.effective_from DESC, r.effective_from DESC
                LIMIT 1
                """, companyId, productId, onDate, onDate, onDate, onDate,
                supplyType == null ? "ANY" : supplyType);
        if (rows.isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "No approved GST rate rule is effective for product " + productId
                            + " on " + onDate + " (" + supplyType + ") — configure gst_rate_master first");
        }
        Map<String, Object> r = rows.get(0);
        return new ResolvedRate(UUID.fromString((String) r.get("id")),
                (String) r.get("name"),
                bd(r.get("cgst_pct")), bd(r.get("sgst_pct")), bd(r.get("igst_pct")),
                bd(r.get("utgst_pct")), bd(r.get("cess_pct")),
                (String) r.get("tax_treatment"), (String) r.get("source_reference"));
    }

    /**
     * Compute the component split for one taxable value.
     * Intra-state: CGST+SGST (UTGST replaces SGST for union territories).
     * Inter-state: IGST. Cess applies per the resolved rule.
     */
    public static TaxSplit split(BigDecimal taxableValue, ResolvedRate rate,
                                 boolean interState, boolean unionTerritory) {
        BigDecimal half;
        BigDecimal igst;
        BigDecimal sgstLike;
        if (interState) {
            half = BigDecimal.ZERO;
            sgstLike = BigDecimal.ZERO;
            igst = pct(taxableValue, rate.igstPct());
        } else {
            igst = BigDecimal.ZERO;
            half = rate.cgstPct();
            sgstLike = unionTerritory && rate.sgstPct().signum() == 0
                    ? rate.utgstPct() : rate.sgstPct();
        }
        BigDecimal cgst = interState ? BigDecimal.ZERO : pct(taxableValue, half);
        BigDecimal sgst = interState ? BigDecimal.ZERO : pct(taxableValue, sgstLike);
        BigDecimal cess = pct(taxableValue, rate.cessPct());
        BigDecimal total = taxableValue.add(cgst).add(sgst).add(igst).add(cess)
                .setScale(4, RoundingMode.HALF_UP);
        return new TaxSplit(taxableValue, cgst, sgst, igst, cess, total);
    }

    private static BigDecimal pct(BigDecimal value, BigDecimal pct) {
        return value.multiply(pct).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }
}
