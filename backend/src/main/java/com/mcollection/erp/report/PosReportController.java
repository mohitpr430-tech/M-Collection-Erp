package com.mcollection.erp.report;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports/sales")
public class PosReportController {

    private final PosReportService reports;

    public PosReportController(PosReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/daily")
    @PreAuthorize("hasAuthority('" + Permissions.POS_VIEW_SALES_REPORT + "')")
    public Map<String, Object> daily(@RequestParam String from,
                                     @RequestParam(required = false) String to) {
        return reports.daily(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/products")
    @PreAuthorize("hasAuthority('" + Permissions.POS_VIEW_SALES_REPORT + "')")
    public List<Map<String, Object>> products(@RequestParam String from,
                                              @RequestParam(required = false) String to) {
        return reports.productSales(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/cashiers")
    @PreAuthorize("hasAuthority('" + Permissions.POS_VIEW_CASHIER_REPORT + "')")
    public List<Map<String, Object>> cashiers(@RequestParam String from,
                                              @RequestParam(required = false) String to) {
        return reports.cashierPerformance(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('" + Permissions.POS_VIEW_SALES_REPORT + "')")
    public Map<String, Object> payments(@RequestParam String from,
                                        @RequestParam(required = false) String to) {
        // payment breakdown is part of the daily summary (cash/UPI/card + refunds)
        return reports.daily(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }
}
