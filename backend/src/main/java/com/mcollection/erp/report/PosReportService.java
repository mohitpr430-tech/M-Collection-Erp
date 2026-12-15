package com.mcollection.erp.report;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POS reports — every figure aggregates real posted transactions
 * (sales / sale_items / sale_payments / sales_returns). Gross, discounts,
 * tax, net, collections and outstanding are reported as distinct figures.
 */
@Service
public class PosReportService {

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public PosReportService(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    /** Daily sales report for a date (Asia/Kolkata business day) or date range. */
    @Transactional(readOnly = true)
    public Map<String, Object> daily(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = from;
        // completed sales only — cancelled transactions are reported separately
        Map<String, Object> summary = jdbc.queryForMap("""
                SELECT COUNT(*) AS invoices,
                       COALESCE(SUM(subtotal), 0) AS gross_sales,
                       COALESCE(SUM(item_discount_total + invoice_discount), 0) AS discounts,
                       COALESCE(SUM(tax_total), 0) AS tax,
                       COALESCE(SUM(grand_total), 0) AS net_sales,
                       COALESCE(SUM(paid_total), 0) AS collected,
                       COALESCE(SUM(balance_due), 0) AS outstanding
                FROM sales
                WHERE company_id = ?::uuid AND status = 'COMPLETED'
                  AND (created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        Map<String, Object> cancelled = jdbc.queryForMap("""
                SELECT COUNT(*) AS cancelled_invoices,
                       COALESCE(SUM(grand_total), 0) AS cancelled_value
                FROM sales
                WHERE company_id = ?::uuid AND status = 'CANCELLED'
                  AND (created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        summary.put("cancelled_invoices", cancelled.get("cancelled_invoices"));
        summary.put("cancelled_value", cancelled.get("cancelled_value"));
        Map<String, Object> collections = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN p.method = 'CASH' THEN p.amount ELSE 0 END), 0) AS cash,
                       COALESCE(SUM(CASE WHEN p.method = 'UPI' THEN p.amount ELSE 0 END), 0) AS upi,
                       COALESCE(SUM(CASE WHEN p.method = 'CARD' THEN p.amount ELSE 0 END), 0) AS card
                FROM sale_payments p JOIN sales s ON s.id = p.sale_id
                WHERE s.company_id = ?::uuid AND s.status = 'COMPLETED'
                  AND p.status IN ('PAID')
                  AND (s.created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        BigDecimal refunds = jdbc.queryForObject("""
                SELECT COALESCE(SUM(r.refund_amount), 0) FROM sales_returns r
                JOIN sales s ON s.id = r.sale_id
                WHERE s.company_id = ?::uuid AND r.status = 'POSTED'
                  AND (r.posted_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                """, BigDecimal.class, companyId, from, to);
        summary.put("cash_collection", collections.get("cash"));
        summary.put("upi_collection", collections.get("upi"));
        summary.put("card_collection", collections.get("card"));
        summary.put("refunds", refunds);
        summary.put("currency", "INR");
        summary.put("from", from.toString());
        summary.put("to", to.toString());
        return summary;
    }

    /** Product sales report: quantity sold, sales value, returns, net quantity. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> productSales(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = from;
        return jdbc.queryForList("""
                SELECT si.sku, si.product_name, si.size_value, si.color_name,
                       SUM(si.qty) AS qty_sold,
                       SUM(si.line_total) AS sales_value,
                       COALESCE(r.returned_qty, 0) AS qty_returned,
                       SUM(si.qty) - COALESCE(r.returned_qty, 0) AS net_qty
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                LEFT JOIN (
                    SELECT ri.variant_id, SUM(ri.qty) AS returned_qty
                    FROM sales_return_items ri
                    JOIN sales_returns rr ON rr.id = ri.return_id
                    JOIN sales rs ON rs.id = rr.sale_id
                    WHERE rs.company_id = ?::uuid AND rr.status = 'POSTED'
                    GROUP BY ri.variant_id
                ) r ON r.variant_id = si.variant_id
                WHERE s.company_id = ?::uuid AND s.status = 'COMPLETED'
                  AND (s.created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                GROUP BY si.sku, si.product_name, si.size_value, si.color_name, r.returned_qty
                ORDER BY sales_value DESC
                LIMIT 500
                """, companyId, companyId, from, to);
    }

    /** Cashier performance: invoices, sales value, discounts, returns, payment breakdown. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> cashierPerformance(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = from;
        return jdbc.queryForList("""
                SELECT u.full_name AS cashier,
                       COUNT(*) AS invoices,
                       COALESCE(SUM(s.grand_total), 0) AS sales_value,
                       COALESCE(SUM(s.item_discount_total + s.invoice_discount), 0) AS discounts,
                       COALESCE(SUM(s.paid_total), 0) AS collected,
                       COALESCE(pm.cash, 0) AS cash, COALESCE(pm.upi, 0) AS upi, COALESCE(pm.card, 0) AS card,
                       COALESCE(rt.refunds, 0) AS refunds
                FROM sales s
                JOIN users u ON u.id = s.cashier_id
                LEFT JOIN (
                    SELECT s2.cashier_id,
                           SUM(CASE WHEN p.method = 'CASH' THEN p.amount ELSE 0 END) AS cash,
                           SUM(CASE WHEN p.method = 'UPI' THEN p.amount ELSE 0 END) AS upi,
                           SUM(CASE WHEN p.method = 'CARD' THEN p.amount ELSE 0 END) AS card
                    FROM sale_payments p JOIN sales s2 ON s2.id = p.sale_id
                    WHERE s2.company_id = ?::uuid AND s2.status = 'COMPLETED' AND p.status = 'PAID'
                    GROUP BY s2.cashier_id
                ) pm ON pm.cashier_id = s.cashier_id
                LEFT JOIN (
                    SELECT s3.cashier_id, SUM(rr.refund_amount) AS refunds
                    FROM sales_returns rr JOIN sales s3 ON s3.id = rr.sale_id
                    WHERE s3.company_id = ?::uuid AND rr.status = 'POSTED'
                    GROUP BY s3.cashier_id
                ) rt ON rt.cashier_id = s.cashier_id
                WHERE s.company_id = ?::uuid
                  AND (s.created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                GROUP BY u.full_name, s.cashier_id, pm.cash, pm.upi, pm.card, rt.refunds
                ORDER BY sales_value DESC
                """, companyId, companyId, companyId, from, to);
    }
}
