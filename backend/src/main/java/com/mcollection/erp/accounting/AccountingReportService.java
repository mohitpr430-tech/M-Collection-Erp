package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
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
 * Financial reporting — every figure is computed from general_ledger_entries
 * and the operational source documents. Nothing is stored, nothing fabricated.
 * The trial balance asserts Σ debit = Σ credit; the balance sheet asserts
 * assets = liabilities + equity; subledger totals reconcile against GL control
 * accounts (differences are reported, never hidden).
 */
@Service
public class AccountingReportService {

    private final CompanyRepository companies;
    private final FinanceSettingsService settings;
    private final AccountingPeriodService periods;
    private final JdbcTemplate jdbc;

    public AccountingReportService(CompanyRepository companies, FinanceSettingsService settings,
                                   AccountingPeriodService periods, JdbcTemplate jdbc) {
        this.companies = companies;
        this.settings = settings;
        this.periods = periods;
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------- trial balance

    @Transactional(readOnly = true)
    public Map<String, Object> trialBalance(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT a.code, a.name, a.account_type,
                       COALESCE(SUM(e.debit)  FILTER (WHERE e.entry_date < ?::date), 0) AS open_dr,
                       COALESCE(SUM(e.credit) FILTER (WHERE e.entry_date < ?::date), 0) AS open_cr,
                       COALESCE(SUM(e.debit)  FILTER (WHERE e.entry_date BETWEEN ?::date AND ?::date), 0) AS per_dr,
                       COALESCE(SUM(e.credit) FILTER (WHERE e.entry_date BETWEEN ?::date AND ?::date), 0) AS per_cr
                FROM chart_of_accounts a
                LEFT JOIN general_ledger_entries e ON e.account_id = a.id
                WHERE a.company_id = ?::uuid AND a.is_group = false AND a.active = true
                GROUP BY a.code, a.name, a.account_type ORDER BY a.code
                """, from, from, from, to, from, to, c);
        BigDecimal totalOpenDr = ZERO, totalOpenCr = ZERO, totalPerDr = ZERO, totalPerCr = ZERO;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            BigDecimal openDr = bd(r.get("open_dr")), openCr = bd(r.get("open_cr"));
            BigDecimal perDr = bd(r.get("per_dr")), perCr = bd(r.get("per_cr"));
            BigDecimal closeNet = openDr.add(perDr).subtract(openCr).subtract(perCr);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", r.get("code"));
            row.put("name", r.get("name"));
            row.put("accountType", r.get("account_type"));
            row.put("openingDebit", openDr.signum() > openCr.signum() || openCr.signum() == 0 ? openDr.subtract(openCr).max(ZERO) : ZERO);
            row.put("openingCredit", openCr.signum() > openDr.signum() ? openCr.subtract(openDr).max(ZERO) : ZERO);
            row.put("periodDebit", perDr);
            row.put("periodCredit", perCr);
            row.put("closingDebit", closeNet.signum() > 0 ? closeNet : ZERO);
            row.put("closingCredit", closeNet.signum() < 0 ? closeNet.negate() : ZERO);
            totalOpenDr = totalOpenDr.add((BigDecimal) row.get("openingDebit"));
            totalOpenCr = totalOpenCr.add((BigDecimal) row.get("openingCredit"));
            totalPerDr = totalPerDr.add(perDr);
            totalPerCr = totalPerCr.add(perCr);
            if (perDr.signum() != 0 || perCr.signum() != 0 || openDr.signum() != 0 || openCr.signum() != 0) {
                out.add(row);
            }
        }
        boolean balanced = totalOpenDr.add(totalPerDr)
                .compareTo(totalOpenCr.add(totalPerCr)) == 0;
        return Map.of("from", from.toString(), "to", to.toString(), "rows", out,
                "totals", Map.of("openingDebit", totalOpenDr, "openingCredit", totalOpenCr,
                        "periodDebit", totalPerDr, "periodCredit", totalPerCr),
                "balanced", balanced,
                "generatedAt", java.time.OffsetDateTime.now().toString());
    }

    // ------------------------------------------------------------- profit & loss

    @Transactional(readOnly = true)
    public Map<String, Object> profitAndLoss(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        FinanceSettings fs = settings.require();
        List<Map<String, Object>> balances = jdbc.queryForList("""
                SELECT a.code, a.name,
                       COALESCE(SUM(e.credit - e.debit) FILTER (WHERE e.entry_date BETWEEN ?::date AND ?::date), 0) AS credit_balance
                FROM chart_of_accounts a
                LEFT JOIN general_ledger_entries e ON e.account_id = a.id
                WHERE a.company_id = ?::uuid AND a.is_group = false AND a.active = true
                  AND a.account_type IN ('INCOME','EXPENSE')
                GROUP BY a.code, a.name ORDER BY a.code
                """, from, to, c);
        Map<String, BigDecimal> bal = new LinkedHashMap<>();
        for (Map<String, Object> r : balances) bal.put((String) r.get("code"), bd(r.get("credit_balance")));

        BigDecimal grossSales = bal.getOrDefault(fs.getDefaultSalesRetail(), ZERO)
                .add(bal.getOrDefault(fs.getDefaultSalesWholesale(), ZERO))
                .add(bal.getOrDefault(fs.getDefaultSalesOnline(), ZERO));
        BigDecimal otherIncome = ZERO;
        BigDecimal returns = ZERO, discounts = ZERO;
        for (Map.Entry<String, BigDecimal> e : bal.entrySet()) {
            if (e.getKey().equals(fs.getDefaultSalesRetail())
                    || e.getKey().equals(fs.getDefaultSalesWholesale())
                    || e.getKey().equals(fs.getDefaultSalesOnline())) continue;
            if (e.getKey().equals(fs.getSalesReturnsAccount())) { returns = returns.add(e.getValue().negate()); continue; }
            if (e.getKey().equals(fs.getSalesDiscountsAccount())) { discounts = discounts.add(e.getValue().negate()); continue; }
            if (e.getKey().startsWith("4")) otherIncome = otherIncome.add(e.getValue());
        }
        BigDecimal cogs = bal.getOrDefault(fs.getDefaultCogsAccount(), ZERO).negate();
        BigDecimal opex = ZERO;
        List<Map<String, Object>> expenseRows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : bal.entrySet()) {
            if (e.getKey().startsWith("5") && !e.getKey().equals(fs.getDefaultCogsAccount())
                    && e.getValue().signum() != 0) {
                opex = opex.add(e.getValue().negate());
                expenseRows.add(Map.of("code", e.getKey(), "amount", e.getValue().negate()));
            }
        }
        BigDecimal netRevenue = grossSales.subtract(returns).subtract(discounts);
        BigDecimal grossProfit = netRevenue.subtract(cogs);
        BigDecimal netProfit = grossProfit.subtract(opex).add(otherIncome);
        return Payload.of("from", from.toString(), "to", to.toString(),
                "grossSales", grossSales, "salesReturns", returns, "salesDiscounts", discounts,
                "netRevenue", netRevenue, "costOfGoodsSold", cogs, "grossProfit", grossProfit,
                "operatingExpenses", opex, "expenseRows", expenseRows,
                "otherIncome", otherIncome, "netProfit", netProfit,
                "generatedAt", java.time.OffsetDateTime.now().toString());
    }

    // -------------------------------------------------------------- balance sheet

    @Transactional(readOnly = true)
    public Map<String, Object> balanceSheet(LocalDate asOf) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        FinanceSettings fs = settings.require();
        List<Map<String, Object>> balances = jdbc.queryForList("""
                SELECT a.code, a.name, a.account_type,
                       COALESCE(SUM(e.debit - e.credit) FILTER (WHERE e.entry_date <= ?::date), 0) AS dr_balance
                FROM chart_of_accounts a
                LEFT JOIN general_ledger_entries e ON e.account_id = a.id
                WHERE a.company_id = ?::uuid AND a.is_group = false AND a.active = true
                GROUP BY a.code, a.name, a.account_type ORDER BY a.code
                """, asOf, c);
        BigDecimal assets = ZERO, liabilities = ZERO, equity = ZERO;
        List<Map<String, Object>> currentAssets = new ArrayList<>(), nonCurrentAssets = new ArrayList<>();
        List<Map<String, Object>> currentLiabilities = new ArrayList<>(), longTermLiabilities = new ArrayList<>();
        List<Map<String, Object>> equityRows = new ArrayList<>();
        for (Map<String, Object> r : balances) {
            String code = (String) r.get("code");
            BigDecimal v = bd(r.get("dr_balance"));
            if (v.signum() == 0) continue;
            String type = (String) r.get("account_type");
            switch (type) {
                case ChartOfAccount.T_ASSET -> {
                    Map<String, Object> row = Map.of("code", code, "name", r.get("name"), "amount", v);
                    if (code.equals("1089") || code.startsWith("108")) nonCurrentAssets.add(row);
                    else currentAssets.add(row);
                    assets = assets.add(v);
                }
                case ChartOfAccount.T_LIABILITY -> {
                    Map<String, Object> row = Map.of("code", code, "name", r.get("name"), "amount", v.negate());
                    if (code.equals("2060")) longTermLiabilities.add(row);
                    else currentLiabilities.add(row);
                    liabilities = liabilities.add(v.negate());
                }
                case ChartOfAccount.T_EQUITY -> {
                    equityRows.add(Map.of("code", code, "name", r.get("name"), "amount", v.negate()));
                    equity = equity.add(v.negate());
                }
                default -> { /* income/expense flow into the CY P/L line below */ }
            }
        }
        LocalDate fyStart = fyStartOf(asOf);
        Map<String, Object> pl = profitAndLoss(fyStart, asOf);
        BigDecimal cyProfit = (BigDecimal) pl.get("netProfit");
        // prior-period results are carried into retained earnings (computed until
        // the year-end closing run posts them to 3300)
        Map<String, Object> prior = profitAndLoss(LocalDate.of(2000, 1, 1), fyStart.minusDays(1));
        BigDecimal priorProfit = (BigDecimal) prior.get("netProfit");
        equityRows.add(Map.of("code", "RE", "name", "Retained Earnings (computed, prior periods)",
                "amount", priorProfit));
        equityRows.add(Map.of("code", "CY", "name", "Current Year Profit/Loss (computed)", "amount", cyProfit));
        equity = equity.add(priorProfit).add(cyProfit);
        boolean balanced = assets.compareTo(liabilities.add(equity)) == 0;
        return Payload.of("asOf", asOf.toString(),
                "currentAssets", currentAssets, "nonCurrentAssets", nonCurrentAssets,
                "totalAssets", assets,
                "currentLiabilities", currentLiabilities, "longTermLiabilities", longTermLiabilities,
                "totalLiabilities", liabilities,
                "equity", equityRows, "totalEquity", equity,
                "balanced", balanced, "difference", assets.subtract(liabilities).subtract(equity),
                "generatedAt", java.time.OffsetDateTime.now().toString());
    }

    private LocalDate fyStartOf(LocalDate date) {
        FinanceSettings fs = settings.require();
        int m = fs.getFyStartMonth(), d = fs.getFyStartDay();
        int startYear = (date.getMonthValue() > m || (date.getMonthValue() == m && date.getDayOfMonth() >= d))
                ? date.getYear() : date.getYear() - 1;
        return LocalDate.of(startYear, m, d);
    }

    // ---------------------------------------------------------------- cash flow

    @Transactional(readOnly = true)
    public Map<String, Object> cashFlow(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> movements = jdbc.queryForList("""
                WITH cash_accounts AS (
                    SELECT b.gl_account_id FROM bank_accounts b
                    WHERE b.company_id = ?::uuid AND b.active = true
                )
                SELECT e.id::text AS gl_entry_id, v.voucher_no, v.voucher_type, v.narration,
                       e.entry_date, e.debit, e.credit,
                       (e.debit - e.credit) AS net,
                       a2.code AS counter_code, a2.account_type AS counter_type,
                       a2.name AS counter_name, p.code AS counter_parent
                FROM general_ledger_entries e
                JOIN journal_vouchers v ON v.id = e.voucher_id
                JOIN cash_accounts ca ON ca.gl_account_id = e.account_id
                JOIN LATERAL (
                    SELECT l2.account_id FROM journal_voucher_lines l2
                    WHERE l2.voucher_id = v.id AND l2.account_id <> e.account_id
                    LIMIT 1
                ) x ON true
                JOIN chart_of_accounts a2 ON a2.id = x.account_id
                LEFT JOIN chart_of_accounts p ON p.id = a2.parent_id
                WHERE e.entry_date BETWEEN ?::date AND ?::date
                ORDER BY e.entry_date, v.voucher_no
                """, c, from, to);
        BigDecimal operating = ZERO, investing = ZERO, financing = ZERO;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> m : movements) {
            String counterType = (String) m.get("counter_type");
            String counterCode = (String) m.get("counter_code");
            String parent = (String) m.get("counter_parent");
            String bucket;
            if (counterCode != null && counterCode.startsWith("108")) bucket = "INVESTING";
            else if (ChartOfAccount.T_EQUITY.equals(counterType)
                    || "2050".equals(counterCode) || "2060".equals(counterCode)
                    || "3000".equals(parent)) bucket = "FINANCING";
            else bucket = "OPERATING";
            BigDecimal net = bd(m.get("net"));
            switch (bucket) {
                case "INVESTING" -> investing = investing.add(net);
                case "FINANCING" -> financing = financing.add(net);
                default -> operating = operating.add(net);
            }
            details.add(Map.of("date", m.get("entry_date"), "voucherNo", m.get("voucher_no"),
                    "narration", m.get("narration"), "net", net, "bucket", bucket,
                    "counterAccount", counterCode + " " + m.get("counter_name")));
        }
        BigDecimal opening = jdbc.queryForObject("""
                WITH cash_accounts AS (SELECT b.gl_account_id FROM bank_accounts b
                    WHERE b.company_id = ?::uuid AND b.active = true)
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN cash_accounts ca ON ca.gl_account_id = e.account_id
                WHERE e.entry_date < ?::date
                """, BigDecimal.class, c, from);
        return Map.of("from", from.toString(), "to", to.toString(),
                "openingCashAndBank", opening == null ? ZERO : opening,
                "operating", operating, "investing", investing, "financing", financing,
                "netChange", operating.add(investing).add(financing),
                "closingCashAndBank", (opening == null ? ZERO : opening)
                        .add(operating).add(investing).add(financing),
                "movements", details, "generatedAt", java.time.OffsetDateTime.now().toString());
    }

    // ---------------------------------------------------------------- registers

    @Transactional(readOnly = true)
    public Map<String, Object> dayBook(LocalDate date) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> vouchers = jdbc.queryForList("""
                SELECT v.id::text, v.voucher_no, v.voucher_type, v.voucher_date, v.narration,
                       v.status, v.total_debit, v.reference_no, v.source_type,
                       (SELECT json_agg(json_build_object('code', a.code, 'name', a.name,
                                'debit', l.debit, 'credit', l.credit, 'description', l.description))
                        FROM journal_voucher_lines l JOIN chart_of_accounts a ON a.id = l.account_id
                        WHERE l.voucher_id = v.id) AS lines
                FROM journal_vouchers v WHERE v.company_id = ?::uuid AND v.voucher_date = ?::date
                ORDER BY v.voucher_no
                """, c, date);
        return Map.of("date", date.toString(), "vouchers", vouchers);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> register(String voucherType, LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT v.voucher_no, v.voucher_date, v.narration, v.status, v.total_debit,
                       (SELECT string_agg(a.code || ' ' || a.name, ' | ' ORDER BY l.line_no)
                        FROM journal_voucher_lines l JOIN chart_of_accounts a ON a.id = l.account_id
                        WHERE l.voucher_id = v.id) AS accounts
                FROM journal_vouchers v
                WHERE v.company_id = ?::uuid AND v.voucher_type = ? AND v.status = 'POSTED'
                  AND v.voucher_date BETWEEN ?::date AND ?::date
                ORDER BY v.voucher_date, v.voucher_no
                """, companies.requirePrimary().getId(), voucherType, from, to);
        return Map.of("voucherType", voucherType, "from", from.toString(), "to", to.toString(),
                "rows", rows);
    }

    // ------------------------------------------------------- AR / AP + recon

    @Transactional(readOnly = true)
    public Map<String, Object> receivableAgeing() {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.id::text AS customer_id, c.code, c.business_name,
                       i.invoice_no, i.grand_total - i.paid_total - i.credit_note_total AS outstanding,
                       i.due_date,
                       GREATEST(0, CURRENT_DATE - i.due_date) AS overdue_days,
                       CASE WHEN CURRENT_DATE <= i.due_date THEN 'CURRENT'
                            WHEN CURRENT_DATE - i.due_date <= 30 THEN '1-30'
                            WHEN CURRENT_DATE - i.due_date <= 60 THEN '31-60'
                            WHEN CURRENT_DATE - i.due_date <= 90 THEN '61-90'
                            ELSE '90+' END AS bucket
                FROM wholesale_invoices i JOIN customers c ON c.id = i.customer_id
                WHERE i.company_id = ?::uuid AND i.status = 'COMPLETED'
                  AND i.grand_total - i.paid_total - i.credit_note_total > 0
                ORDER BY overdue_days DESC
                """, c);
        return ageingResponse(rows, "1030",
                "SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e "
                        + "JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.company_id = '"
                        + c + "'::uuid AND a.code = '1030'");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> payableAgeing() {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.id::text AS supplier_id, s.code, s.name,
                       inv.invoice_no, inv.invoice_amount - inv.advance_amount - inv.credit_note_amount AS outstanding,
                       inv.due_date,
                       GREATEST(0, CURRENT_DATE - COALESCE(inv.due_date, inv.invoice_date)) AS overdue_days,
                       CASE WHEN CURRENT_DATE <= COALESCE(inv.due_date, inv.invoice_date) THEN 'CURRENT'
                            WHEN CURRENT_DATE - COALESCE(inv.due_date, inv.invoice_date) <= 30 THEN '1-30'
                            WHEN CURRENT_DATE - COALESCE(inv.due_date, inv.invoice_date) <= 60 THEN '31-60'
                            WHEN CURRENT_DATE - COALESCE(inv.due_date, inv.invoice_date) <= 90 THEN '61-90'
                            ELSE '90+' END AS bucket
                FROM supplier_invoice_references inv JOIN suppliers s ON s.id = inv.supplier_id
                WHERE inv.company_id = ?::uuid AND inv.status <> 'VOID'
                  AND inv.invoice_amount - inv.advance_amount - inv.credit_note_amount > 0
                ORDER BY overdue_days DESC
                """, c);
        return ageingResponse(rows, "2010",
                "SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e "
                        + "JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.company_id = '"
                        + c + "'::uuid AND a.code = '2010'");
    }

    private Map<String, Object> ageingResponse(List<Map<String, Object>> rows, String controlCode,
                                               String glSql) {
        Map<String, BigDecimal> buckets = new LinkedHashMap<>();
        for (String b : List.of("CURRENT", "1-30", "31-60", "61-90", "90+")) buckets.put(b, ZERO);
        BigDecimal total = ZERO;
        for (Map<String, Object> r : rows) {
            BigDecimal out = bd(r.get("outstanding"));
            buckets.merge((String) r.get("bucket"), out, BigDecimal::add);
            total = total.add(out);
        }
        BigDecimal glBalance = jdbc.queryForObject(glSql, BigDecimal.class);
        return Map.of("rows", rows, "buckets", buckets, "totalOutstanding", total,
                "glControlAccount", controlCode, "glBalance", glBalance == null ? ZERO : glBalance,
                "reconciled", total.compareTo(glBalance == null ? ZERO : glBalance) == 0,
                "difference", total.subtract(glBalance == null ? ZERO : glBalance));
    }

    // ----------------------------------------------------------------- dashboard

    @Transactional(readOnly = true)
    public Map<String, Object> dashboard(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_VIEW);
        UUID c = companies.requirePrimary().getId();
        FinanceSettings fs = settings.require();
        Map<String, Object> pl = profitAndLoss(from, to);
        LocalDate today = LocalDate.now();
        AccountingPeriod currentPeriod = periods.list().stream()
                .filter(p -> !today.isBefore(p.getStartDate()) && !today.isAfter(p.getEndDate()))
                .findFirst().orElse(null);
        List<Map<String, Object>> recon = jdbc.queryForList("""
                SELECT status, COUNT(*) AS lines FROM bank_statement_lines
                WHERE company_id = ?::uuid GROUP BY status
                """, c);
        return Payload.of("period", Map.of("from", from.toString(), "to", to.toString()),
                "currentPeriod", currentPeriod == null ? null : Map.of(
                        "fyLabel", currentPeriod.getFyLabel(),
                        "name", currentPeriod.getPeriodName(),
                        "status", currentPeriod.getStatus()),
                "cashBalance", glBalance(fs.getDefaultCashAccount()),
                "bankBalance", glBalance(fs.getDefaultBankAccount()),
                "receivables", glBalance(fs.getDefaultArAccount()),
                "payables", glBalance(fs.getDefaultApAccount()).negate(),
                "revenue", pl.get("netRevenue"),
                "expenses", ((BigDecimal) pl.get("costOfGoodsSold"))
                        .add((BigDecimal) pl.get("operatingExpenses")),
                "grossProfit", pl.get("grossProfit"),
                "netProfit", pl.get("netProfit"),
                "bankReconciliation", recon,
                "generatedAt", java.time.OffsetDateTime.now().toString());
    }

    // ----------------------------------------------- inventory valuation + COGS

    @Transactional(readOnly = true)
    public Map<String, Object> inventoryValuation() {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        UUID c = companies.requirePrimary().getId();
        Map<String, Object> costing = jdbc.queryForMap("""
                SELECT COALESCE(SUM(qty_on_hand), 0) AS total_qty,
                       COALESCE(SUM(total_value), 0) AS total_value
                FROM variant_cost_balances WHERE company_id = ?::uuid
                """, c);
        BigDecimal glInventory = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = ?::uuid AND a.code = '1040'
                """, BigDecimal.class, c);
        return Map.of("costingTotalQty", costing.get("total_qty"),
                "costingTotalValue", costing.get("total_value"),
                "glInventoryBalance", glInventory == null ? ZERO : glInventory,
                "reconciled", bd(costing.get("total_value"))
                        .compareTo(glInventory == null ? ZERO : glInventory) == 0,
                "difference", bd(costing.get("total_value"))
                        .subtract(glInventory == null ? ZERO : glInventory));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> cogsSummary(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT a.code, a.name, COALESCE(SUM(e.debit), 0) AS cogs
                FROM general_ledger_entries e JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = ?::uuid AND a.code = '5100'
                  AND e.entry_date BETWEEN ?::date AND ?::date
                GROUP BY a.code, a.name
                """, companies.requirePrimary().getId(), from, to);
        List<Map<String, Object>> bySource = jdbc.queryForList("""
                SELECT e.source_type, COALESCE(SUM(e.debit), 0) AS cogs
                FROM general_ledger_entries e JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = ?::uuid AND a.code = '5100'
                  AND e.entry_date BETWEEN ?::date AND ?::date
                GROUP BY e.source_type
                """, companies.requirePrimary().getId(), from, to);
        BigDecimal total = rows.isEmpty() ? ZERO : bd(rows.get(0).get("cogs"));
        return Map.of("from", from.toString(), "to", to.toString(), "total", total,
                "bySource", bySource);
    }

    private BigDecimal glBalance(String code) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = ?::uuid AND a.code = ?
                """, BigDecimal.class, companies.requirePrimary().getId(), code);
        return v == null ? ZERO : v;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> settlementSummary(LocalDate from, LocalDate to) {
        SecurityUtils.requirePermission(Permissions.FINANCIAL_REPORT_VIEW);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT v.voucher_date, v.reference_no, v.narration, v.total_debit,
                       (SELECT l.debit FROM journal_voucher_lines l JOIN chart_of_accounts a2
                          ON a2.id = l.account_id
                        WHERE l.voucher_id = v.id AND a2.code = '1090') AS settled
                FROM journal_vouchers v
                WHERE v.company_id = ?::uuid AND v.source_type = 'MARKETPLACE_SETTLEMENT'
                  AND v.status = 'POSTED' AND v.voucher_date BETWEEN ?::date AND ?::date
                ORDER BY v.voucher_date
                """, companies.requirePrimary().getId(), from, to);
        BigDecimal mpReceivable = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = ?::uuid AND a.code = '1090'
                """, BigDecimal.class, companies.requirePrimary().getId());
        return Map.of("from", from.toString(), "to", to.toString(), "settlements", rows,
                "marketplaceReceivableBalance", mpReceivable == null ? ZERO : mpReceivable);
    }

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static BigDecimal bd(Object v) {
        if (v == null) return ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }
}
