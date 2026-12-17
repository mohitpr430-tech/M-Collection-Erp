package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Financial statements, registers and subledger views — computed from the GL. */
@RestController
@RequestMapping("/api/v1/accounting")
public class LedgerController {

    private final AccountingReportService reports;
    private final ChartOfAccountsService accounts;

    public LedgerController(AccountingReportService reports, ChartOfAccountsService accounts) {
        this.reports = reports;
        this.accounts = accounts;
    }

    @GetMapping("/trial-balance")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> trialBalance(@RequestParam String from, @RequestParam String to) {
        return reports.trialBalance(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/profit-loss")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> profitLoss(@RequestParam String from, @RequestParam String to) {
        return reports.profitAndLoss(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/balance-sheet")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> balanceSheet(@RequestParam String asOf) {
        return reports.balanceSheet(LocalDate.parse(asOf));
    }

    @GetMapping("/cash-flow")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> cashFlow(@RequestParam String from, @RequestParam String to) {
        return reports.cashFlow(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/general-ledger")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> generalLedger(@RequestParam UUID accountId,
                                             @RequestParam String from, @RequestParam String to) {
        return accounts.ledger(accountId, LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/day-book")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> dayBook(@RequestParam String date) {
        return reports.dayBook(LocalDate.parse(date));
    }

    @GetMapping("/register")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> register(@RequestParam String voucherType,
                                        @RequestParam String from, @RequestParam String to) {
        return reports.register(voucherType, LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/receivable-ageing")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> receivableAgeing() { return reports.receivableAgeing(); }

    @GetMapping("/payable-ageing")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> payableAgeing() { return reports.payableAgeing(); }

    @GetMapping("/inventory-valuation")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> inventoryValuation() { return reports.inventoryValuation(); }

    @GetMapping("/cogs-summary")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> cogsSummary(@RequestParam String from, @RequestParam String to) {
        return reports.cogsSummary(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/settlement-summary")
    @PreAuthorize("hasAuthority('" + Permissions.FINANCIAL_REPORT_VIEW + "')")
    public Map<String, Object> settlementSummary(@RequestParam String from, @RequestParam String to) {
        return reports.settlementSummary(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> dashboard(@RequestParam(required = false) String from,
                                         @RequestParam(required = false) String to) {
        LocalDate end = to != null && !to.isBlank() ? LocalDate.parse(to) : LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        LocalDate start = from != null && !from.isBlank() ? LocalDate.parse(from) : end.withDayOfMonth(1);
        return reports.dashboard(start, end);
    }
}
