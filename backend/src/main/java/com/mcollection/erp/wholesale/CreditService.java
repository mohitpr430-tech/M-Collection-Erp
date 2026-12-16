package com.mcollection.erp.wholesale;

import com.mcollection.erp.company.CompanyRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Credit exposure engine. Callers MUST lock the customer row
 * (CustomerRepository.lockById) in the same transaction BEFORE computing —
 * that serializes concurrent confirmations/allocations for one customer.
 *
 * Exposure = Σ outstanding (COMPLETED wholesale invoices) + Σ grand totals of
 * CONFIRMED orders not yet fully invoiced. Overdue = outstanding past due_date.
 */
@Service
public class CreditService {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public CreditService(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    public record Exposure(BigDecimal invoiceOutstanding, BigDecimal committedOrderExposure,
                           BigDecimal totalExposure, BigDecimal overdueAmount,
                           BigDecimal unallocatedAdvances, String lastPaymentDate,
                           String oldestOutstandingInvoice, String oldestOutstandingDueDate) {}

    @Transactional(readOnly = true)
    public Exposure compute(UUID customerId) {
        UUID companyId = companies.requirePrimary().getId();
        BigDecimal invoiceOutstanding = q("""
                SELECT COALESCE(SUM(grand_total - paid_total - credit_note_total), 0)
                FROM wholesale_invoices
                WHERE customer_id = ?::uuid AND company_id = ?::uuid AND status = 'COMPLETED'
                """, customerId, companyId);
        BigDecimal committed = q("""
                SELECT COALESCE(SUM(o.grand_total - COALESCE(il.invoiced_total, 0)), 0)
                FROM wholesale_sales_orders o
                LEFT JOIN (
                    SELECT i.order_id, SUM(i.grand_total) AS invoiced_total
                    FROM wholesale_invoices i
                    WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                    GROUP BY i.order_id
                ) il ON il.order_id = o.id
                WHERE o.customer_id = ?::uuid AND o.company_id = ?::uuid
                  AND o.status IN ('CONFIRMED','PARTIALLY_RESERVED','RESERVED','PARTIALLY_FULFILLED','FULFILLED')
                  AND (o.grand_total - COALESCE(il.invoiced_total, 0)) > 0
                """, companyId, customerId, companyId);
        BigDecimal overdue = q("""
                SELECT COALESCE(SUM(grand_total - paid_total - credit_note_total), 0)
                FROM wholesale_invoices
                WHERE customer_id = ?::uuid AND company_id = ?::uuid AND status = 'COMPLETED'
                  AND due_date IS NOT NULL AND due_date < CURRENT_DATE
                  AND (grand_total - paid_total - credit_note_total) > 0
                """, customerId, companyId);
        BigDecimal advances = q("""
                SELECT COALESCE(SUM(amount - allocated_amount), 0)
                FROM customer_receipts
                WHERE customer_id = ?::uuid AND company_id = ?::uuid
                  AND status IN ('VERIFIED','PARTIALLY_ALLOCATED')
                """, customerId, companyId);
        String lastPayment = qs("""
                SELECT MAX(receipt_date)::text FROM customer_receipts
                WHERE customer_id = ?::uuid AND company_id = ?::uuid
                  AND status IN ('VERIFIED','PARTIALLY_ALLOCATED','FULLY_ALLOCATED')
                """, customerId, companyId);
        List<Map<String, Object>> oldestRows = jdbc.queryForList("""
                SELECT invoice_no::text AS invoice_no,
                       due_date::text AS due_date
                FROM wholesale_invoices
                WHERE customer_id = ?::uuid AND company_id = ?::uuid AND status = 'COMPLETED'
                  AND (grand_total - paid_total - credit_note_total) > 0
                ORDER BY COALESCE(due_date, invoice_date) ASC LIMIT 1
                """, customerId, companyId);
        Map<String, Object> oldest = oldestRows.isEmpty()
                ? Map.of("invoice_no", "", "due_date", "")
                : oldestRows.get(0);
        BigDecimal totalExposure = invoiceOutstanding.add(committed);
        return new Exposure(invoiceOutstanding, committed, totalExposure, overdue, advances,
                lastPayment,
                (String) oldest.get("invoice_no"),
                (String) oldest.get("due_date"));
    }

    /** True when the customer has outstanding invoices past their due date. */
    @Transactional(readOnly = true)
    public boolean hasOverdue(UUID customerId) {
        return compute(customerId).overdueAmount().signum() > 0;
    }

    public LocalDate today() {
        return LocalDate.now(IST);
    }

    private BigDecimal q(String sql, Object... args) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, args);
        return v == null ? BigDecimal.ZERO : v;
    }

    private String qs(String sql, Object... args) {
        String v = jdbc.queryForObject(sql, String.class, args);
        return v == null || "null".equals(v) ? null : v;
    }
}
