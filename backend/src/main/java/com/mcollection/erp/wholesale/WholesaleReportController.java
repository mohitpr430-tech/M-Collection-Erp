package com.mcollection.erp.wholesale;

import com.mcollection.erp.identity.Permissions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Wholesale + receivables reports (real posted data only). */
@RestController
@RequestMapping("/api/v1/reports")
public class WholesaleReportController {

    private final WholesaleReportService reports;
    private final JdbcTemplate jdbc;

    public WholesaleReportController(WholesaleReportService reports, JdbcTemplate jdbc) {
        this.reports = reports;
        this.jdbc = jdbc;
    }

    @GetMapping("/wholesale/sales")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public Map<String, Object> sales(@RequestParam String from, @RequestParam(required = false) String to) {
        return reports.salesSummary(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/wholesale/customers")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> customers(@RequestParam String from,
                                               @RequestParam(required = false) String to) {
        return reports.customerSales(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/wholesale/products")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> products(@RequestParam String from,
                                              @RequestParam(required = false) String to) {
        return reports.productSales(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/wholesale/salespersons")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> salespersons(@RequestParam String from,
                                                  @RequestParam(required = false) String to) {
        return reports.salespersonReport(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/wholesale/quotations")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> quotations() {
        return reports.quotationConversion();
    }

    @GetMapping("/wholesale/fulfillment")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> fulfillment() {
        return reports.fulfillmentReport();
    }

    @GetMapping("/receivables/aging")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> aging() {
        return reports.agingReport();
    }

    @GetMapping("/receivables/credit-exposure")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_VIEW + "')")
    public List<Map<String, Object>> creditExposure() {
        return reports.creditExposure();
    }

    @GetMapping("/receivables/collections")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> collections(@RequestParam String from,
                                                 @RequestParam(required = false) String to) {
        return reports.collectionsReport(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/wholesale/credit/overdue")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_VIEW + "')")
    public List<Map<String, Object>> overdue() {
        // overdue customers: outstanding past due date
        return jdbc.queryForList("""
                SELECT c.code, c.business_name, c.credit_status, i.invoice_no, i.due_date,
                       (i.grand_total - i.paid_total - i.credit_note_total) AS overdue_amount
                FROM wholesale_invoices i
                JOIN customers c ON c.id = i.customer_id
                WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                  AND i.due_date IS NOT NULL AND i.due_date < CURRENT_DATE
                  AND (i.grand_total - i.paid_total - i.credit_note_total) > 0
                ORDER BY i.due_date
                """, companyId());
    }

    private UUID companyId() {
        return jdbc.queryForObject("SELECT id FROM companies WHERE code = 'MC'", UUID.class);
    }

    @GetMapping("/wholesale/credit/exposure")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_VIEW + "')")
    public List<Map<String, Object>> exposureAlias() {
        return reports.creditExposure();
    }

    @GetMapping("/wholesale/pricelist-sales")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_REPORT_VIEW + "')")
    public List<Map<String, Object>> priceListSales(@RequestParam String from,
                                                    @RequestParam(required = false) String to) {
        // price-source distribution from order lines (frozen at order time)
        LocalDate f = LocalDate.parse(from);
        LocalDate t = to == null ? f : LocalDate.parse(to);
        return jdbc.queryForList("""
                SELECT oi.price_source, COUNT(*) AS lines, SUM(oi.qty) AS qty, SUM(oi.line_total) AS value
                FROM wholesale_sales_order_items oi
                JOIN wholesale_sales_orders o ON o.id = oi.order_id
                WHERE o.company_id = ?::uuid AND o.status <> 'CANCELLED'
                  AND o.created_at::date BETWEEN ?::date AND ?::date
                GROUP BY oi.price_source ORDER BY value DESC
                """, jdbc.queryForObject("SELECT id FROM companies WHERE code = 'MC'", UUID.class), f, t);
    }

    private UUID jdbcCompanyId() {
        return jdbc.queryForObject("SELECT id FROM companies WHERE code = 'MC'", UUID.class);
    }
}
