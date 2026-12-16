package com.mcollection.erp.wholesale;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wholesale + receivables reports — every figure aggregates real posted
 * documents. Invoiced sales vs fulfilled orders vs collected money are
 * reported as distinct figures; cancelled documents are excluded.
 */
@Service
public class WholesaleReportService {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public WholesaleReportService(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> salesSummary(LocalDate from, LocalDate to) {
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = LocalDate.now(IST);
        UUID companyId = companies.requirePrimary().getId();
        Map<String, Object> m = jdbc.queryForMap("""
                SELECT COUNT(*) AS invoices,
                       COALESCE(SUM(subtotal), 0) AS gross_sales,
                       COALESCE(SUM(discount_total), 0) AS discounts,
                       COALESCE(SUM(tax_total), 0) AS tax,
                       COALESCE(SUM(grand_total), 0) AS net_sales
                FROM wholesale_invoices
                WHERE company_id = ?::uuid AND status = 'COMPLETED'
                  AND invoice_date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        Map<String, Object> orders = jdbc.queryForMap("""
                SELECT COUNT(*) AS orders_confirmed,
                       COALESCE(SUM(grand_total), 0) AS orders_value
                FROM wholesale_sales_orders
                WHERE company_id = ?::uuid
                  AND status IN ('CONFIRMED','PARTIALLY_RESERVED','RESERVED','PARTIALLY_FULFILLED',
                                 'FULFILLED','PARTIALLY_INVOICED','INVOICED')
                  AND (confirmed_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        Map<String, Object> collections = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN status IN ('VERIFIED','PARTIALLY_ALLOCATED','FULLY_ALLOCATED')
                                         THEN amount ELSE 0 END), 0) AS verified_collections,
                       COALESCE(SUM(CASE WHEN status = 'PENDING' THEN amount ELSE 0 END), 0) AS pending_collections
                FROM customer_receipts
                WHERE company_id = ?::uuid
                  AND receipt_date BETWEEN ?::date AND ?::date
                """, companyId, from, to);
        m.put("orders_confirmed", orders.get("orders_confirmed"));
        m.put("orders_value", orders.get("orders_value"));
        m.put("verified_collections", collections.get("verified_collections"));
        m.put("pending_collections", collections.get("pending_collections"));
        m.put("currency", "INR");
        m.put("from", from.toString());
        m.put("to", to.toString());
        return m;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> customerSales(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT c.code, c.business_name, COUNT(i.id) AS invoices,
                       COALESCE(SUM(i.grand_total), 0) AS sales_value,
                       COALESCE(SUM(i.grand_total - i.paid_total - i.credit_note_total), 0) AS outstanding
                FROM wholesale_invoices i
                JOIN customers c ON c.id = i.customer_id
                WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                  AND i.invoice_date BETWEEN ?::date AND ?::date
                GROUP BY c.code, c.business_name
                ORDER BY sales_value DESC
                LIMIT 500
                """, companyId, from, to);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> productSales(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT ii.sku, ii.product_name, ii.size_value, ii.color_name, p.name AS category_name,
                       SUM(ii.qty) AS qty_invoiced,
                       SUM(ii.line_total) AS sales_value
                FROM wholesale_invoice_items ii
                JOIN wholesale_invoices i ON i.id = ii.invoice_id
                LEFT JOIN product_variants pv ON pv.id = ii.variant_id
                LEFT JOIN products p ON p.id = pv.product_id
                LEFT JOIN categories cat ON cat.id = p.category_id
                WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                  AND i.invoice_date BETWEEN ?::date AND ?::date
                GROUP BY ii.sku, ii.product_name, ii.size_value, ii.color_name, COALESCE(cat.name, p.name)
                ORDER BY sales_value DESC
                LIMIT 500
                """, companyId, from, to);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> salespersonReport(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT u.full_name AS salesperson,
                       ag.orders, COALESCE(ag.order_value, 0) AS order_value,
                       (SELECT COUNT(*) FROM wholesale_quotations q
                         WHERE q.salesperson_id = u.id AND q.company_id = ?::uuid
                           AND q.status = 'CONVERTED') AS quotations_converted,
                       (SELECT COUNT(*) FROM wholesale_quotations q
                         WHERE q.salesperson_id = u.id AND q.company_id = ?::uuid
                           AND q.status IN ('DRAFT','SENT','ACCEPTED')) AS quotations_open,
                       (SELECT COUNT(*) FROM customers c
                         WHERE c.salesperson_id = u.id AND c.company_id = ?::uuid) AS customers_assigned
                FROM (
                    SELECT o.salesperson_id, COUNT(*) AS orders, SUM(o.grand_total) AS order_value
                    FROM wholesale_sales_orders o
                    WHERE o.company_id = ?::uuid AND o.status <> 'CANCELLED'
                      AND (o.created_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ?::date AND ?::date
                    GROUP BY o.salesperson_id
                ) ag
                JOIN users u ON u.id = ag.salesperson_id
                ORDER BY order_value DESC
                """, companyId, companyId, companyId, companyId, from, to);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> agingReport() {
        UUID companyId = companies.requirePrimary().getId();
        LocalDate today = LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT c.code, c.business_name, c.credit_limit::text AS credit_limit, c.credit_status,
                       i.invoice_no, i.due_date, i.invoice_date,
                       (i.grand_total - i.paid_total - i.credit_note_total) AS outstanding,
                       CASE
                         WHEN i.due_date IS NULL OR i.due_date >= ?::date THEN 'NOT_DUE'
                         WHEN i.due_date >= ?::date THEN '1_30'
                         WHEN i.due_date >= ?::date THEN '31_60'
                         WHEN i.due_date >= ?::date THEN '61_90'
                         ELSE 'ABOVE_90'
                       END AS bucket
                FROM wholesale_invoices i
                JOIN customers c ON c.id = i.customer_id
                WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                  AND (i.grand_total - i.paid_total - i.credit_note_total) > 0
                ORDER BY COALESCE(i.due_date, i.invoice_date)
                """, today, today.minusDays(30), today.minusDays(60), today.minusDays(90), companyId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> creditExposure() {
        UUID companyId = companies.requirePrimary().getId();
        return jdbc.queryForList("""
                SELECT c.code, c.business_name, c.credit_limit::text AS credit_limit, c.credit_status,
                       COALESCE(inv.outstanding, 0) AS invoice_outstanding,
                       COALESCE(orders.committed, 0) AS committed_orders,
                       (COALESCE(inv.outstanding, 0) + COALESCE(orders.committed, 0)) AS total_exposure,
                       (c.credit_limit - COALESCE(inv.outstanding, 0) - COALESCE(orders.committed, 0)) AS available_credit
                FROM customers c
                LEFT JOIN (
                    SELECT customer_id, SUM(grand_total - paid_total - credit_note_total) AS outstanding
                    FROM wholesale_invoices
                    WHERE company_id = ?::uuid AND status = 'COMPLETED'
                    GROUP BY customer_id
                ) inv ON inv.customer_id = c.id
                LEFT JOIN (
                    SELECT o.customer_id, SUM(o.grand_total - COALESCE(il.invoiced_total, 0)) AS committed
                    FROM wholesale_sales_orders o
                    LEFT JOIN (
                        SELECT i.order_id, SUM(i.grand_total) AS invoiced_total
                        FROM wholesale_invoices i
                        WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                        GROUP BY i.order_id
                    ) il ON il.order_id = o.id
                    WHERE o.company_id = ?::uuid
                      AND o.status IN ('CONFIRMED','PARTIALLY_RESERVED','RESERVED','PARTIALLY_FULFILLED','FULFILLED')
                    GROUP BY o.customer_id
                ) orders ON orders.customer_id = c.id
                WHERE c.company_id = ?::uuid
                  AND (c.credit_limit > 0 OR COALESCE(inv.outstanding, 0) > 0 OR COALESCE(orders.committed, 0) > 0)
                ORDER BY total_exposure DESC
                """, companyId, companyId, companyId, companyId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> quotationConversion() {
        UUID companyId = companies.requirePrimary().getId();
        return jdbc.queryForList("""
                SELECT status, COUNT(*) AS count, COALESCE(SUM(grand_total), 0) AS value
                FROM wholesale_quotations
                WHERE company_id = ?::uuid
                GROUP BY status ORDER BY count DESC
                """, companyId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> fulfillmentReport() {
        UUID companyId = companies.requirePrimary().getId();
        return jdbc.queryForList("""
                SELECT o.order_no, c.business_name, o.status,
                       o.grand_total::text AS grand_total,
                       (SELECT SUM(qty) FROM wholesale_sales_order_items oi WHERE oi.order_id = o.id) AS ordered_qty,
                       (SELECT SUM(fulfilled_qty) FROM wholesale_sales_order_items oi WHERE oi.order_id = o.id) AS fulfilled_qty,
                       (SELECT SUM(invoiced_qty) FROM wholesale_sales_order_items oi WHERE oi.order_id = o.id) AS invoiced_qty
                FROM wholesale_sales_orders o
                JOIN customers c ON c.id = o.customer_id
                WHERE o.company_id = ?::uuid AND o.status <> 'DRAFT'
                ORDER BY o.created_at DESC
                LIMIT 500
                """, companyId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> collectionsReport(LocalDate from, LocalDate to) {
        UUID companyId = companies.requirePrimary().getId();
        if (from == null) throw new ApiExceptions.ValidationException("from date is required");
        if (to == null) to = LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT c.code, c.business_name, r.method, r.status, COUNT(*) AS receipts,
                       COALESCE(SUM(r.amount), 0) AS amount
                FROM customer_receipts r
                JOIN customers c ON c.id = r.customer_id
                WHERE r.company_id = ?::uuid
                  AND r.receipt_date BETWEEN ?::date AND ?::date
                GROUP BY c.code, c.business_name, r.method, r.status
                ORDER BY amount DESC
                """, companyId, from, to);
    }
}
