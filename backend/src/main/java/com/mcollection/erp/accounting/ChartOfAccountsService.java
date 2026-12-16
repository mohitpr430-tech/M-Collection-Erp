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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chart of accounts: create/edit/deactivate. System-critical accounts are
 * protected; accounts with posted GL history can never be deleted or
 * repurposed — only deactivated for new postings.
 */
@Service
public class ChartOfAccountsService {

    private final ChartOfAccountRepository accounts;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.audit.AuditService audit;

    public ChartOfAccountsService(ChartOfAccountRepository accounts, CompanyRepository companies,
                                  JdbcTemplate jdbc, com.mcollection.erp.audit.AuditService audit) {
        this.accounts = accounts;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ChartOfAccount> list(boolean includeInactive) {
        UUID c = companies.requirePrimary().getId();
        return includeInactive ? accounts.findByCompanyIdOrderByCode(c)
                : accounts.findByCompanyIdAndActiveTrueOrderByCode(c);
    }

    @Transactional(readOnly = true)
    public ChartOfAccount requireByCode(String code) {
        return accounts.findByCompanyIdAndCode(companies.requirePrimary().getId(), code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Account code not found: " + code));
    }

    @Transactional
    public ChartOfAccount create(String code, String name, String accountType,
                                 UUID parentId, String description) {
        SecurityUtils.requirePermission(Permissions.CHART_OF_ACCOUNTS_MANAGE);
        UUID companyId = companies.requirePrimary().getId();
        if (code == null || !code.matches("[0-9]{4}")) {
            throw new ApiExceptions.ValidationException("Account code must be 4 digits");
        }
        if (!List.of(ChartOfAccount.T_ASSET, ChartOfAccount.T_LIABILITY, ChartOfAccount.T_EQUITY,
                ChartOfAccount.T_INCOME, ChartOfAccount.T_EXPENSE).contains(accountType)) {
            throw new ApiExceptions.ValidationException("Invalid account type");
        }
        if (accounts.findByCompanyIdAndCode(companyId, code).isPresent()) {
            throw new ApiExceptions.ConflictException("Account code already exists: " + code);
        }
        ChartOfAccount a = new ChartOfAccount();
        a.setCompanyId(companyId);
        a.setCode(code);
        a.setName(name);
        a.setAccountType(accountType);
        a.setDescription(description);
        a.setCreatedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        if (parentId != null) {
            ChartOfAccount parent = accounts.findById(parentId)
                    .filter(p -> p.getCompanyId().equals(companyId))
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Parent account not found"));
            if (!parent.isGroup()) {
                throw new ApiExceptions.ValidationException(
                        "Parent must be a group (non-posting) account");
            }
            if (!parent.getAccountType().equals(accountType)) {
                throw new ApiExceptions.ValidationException(
                        "Parent and child must share the same account type");
            }
            a.setParentId(parentId);
        }
        a = accounts.save(a);
        audit.record("COA_ACCOUNT_CREATED", "CHART_OF_ACCOUNTS", a.getId(),
                Map.of("code", code, "name", name, "type", accountType));
        return a;
    }

    @Transactional
    public ChartOfAccount update(UUID id, String name, String description, Boolean active) {
        SecurityUtils.requirePermission(Permissions.CHART_OF_ACCOUNTS_MANAGE);
        ChartOfAccount a = accounts.findById(id)
                .filter(x -> x.getCompanyId().equals(companies.requirePrimary().getId()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Account not found"));
        if (name != null && !name.isBlank()) a.setName(name);
        if (description != null) a.setDescription(description);
        if (active != null) {
            if (a.isSystem() && Boolean.FALSE.equals(active)) {
                throw new ApiExceptions.ValidationException(
                        "System-critical account " + a.getCode() + " cannot be deactivated");
            }
            if (Boolean.FALSE.equals(active)) {
                Integer used = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM general_ledger_entries WHERE account_id = ?::uuid",
                        Integer.class, id);
                if (used != null && used > 0) {
                    throw new ApiExceptions.ValidationException(
                            "Account has posted GL entries (" + used + ") — cannot be deactivated");
                }
                Integer children = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM chart_of_accounts WHERE parent_id = ?::uuid AND active = true",
                        Integer.class, id);
                if (children != null && children > 0) {
                    throw new ApiExceptions.ValidationException(
                            "Account has active child accounts — deactivate children first");
                }
            }
            a.setActive(active);
        }
        audit.record("COA_ACCOUNT_UPDATED", "CHART_OF_ACCOUNTS", id,
                Map.of("code", a.getCode(), "active", String.valueOf(a.isActive())));
        return a;
    }

    /** Account-wise ledger: opening, movements, running balance, closing. */
    @Transactional(readOnly = true)
    public Map<String, Object> ledger(UUID accountId, LocalDate from, LocalDate to) {
        ChartOfAccount a = accounts.findById(accountId)
                .filter(x -> x.getCompanyId().equals(companies.requirePrimary().getId()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Account not found"));
        BigDecimal openingDr = sum(accountId, null, from.minusDays(1), true);
        BigDecimal openingCr = sum(accountId, null, from.minusDays(1), false);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.entry_date, v.voucher_no, v.voucher_type, e.debit, e.credit,
                       v.narration, v.reference_no, e.source_type, e.source_id
                FROM general_ledger_entries e
                JOIN journal_vouchers v ON v.id = e.voucher_id
                WHERE e.account_id = ?::uuid AND e.entry_date BETWEEN ?::date AND ?::date
                ORDER BY e.entry_date, v.voucher_no
                """, accountId, from, to);
        boolean debitNormal = !a.getAccountType().equals(ChartOfAccount.T_LIABILITY)
                && !a.getAccountType().equals(ChartOfAccount.T_EQUITY)
                && !a.getAccountType().equals(ChartOfAccount.T_INCOME);
        BigDecimal running = openingDr.subtract(openingCr);
        for (Map<String, Object> r : rows) {
            running = running.add(bd(r.get("debit"))).subtract(bd(r.get("credit")));
            r.put("runningBalance", running);
        }
        BigDecimal periodDr = sum(accountId, from, to, true);
        BigDecimal periodCr = sum(accountId, from, to, false);
        BigDecimal closing = openingDr.subtract(openingCr).add(periodDr).subtract(periodCr);
        return Map.of("account", Map.of("id", a.getId(), "code", a.getCode(), "name", a.getName(),
                        "type", a.getAccountType()),
                "openingBalance", debitNormal ? openingDr.subtract(openingCr) : openingCr.subtract(openingDr),
                "periodDebit", periodDr, "periodCredit", periodCr,
                "closingBalance", debitNormal ? closing : closing.negate(),
                "rows", rows, "from", from.toString(), "to", to.toString());
    }

    private BigDecimal sum(UUID accountId, LocalDate from, LocalDate to, boolean debit) {
        BigDecimal v = from == null
                ? jdbc.queryForObject("SELECT COALESCE(SUM(" + (debit ? "debit" : "credit")
                        + "),0) FROM general_ledger_entries WHERE account_id = ?::uuid AND entry_date <= ?::date",
                        BigDecimal.class, accountId, to)
                : jdbc.queryForObject("SELECT COALESCE(SUM(" + (debit ? "debit" : "credit")
                        + "),0) FROM general_ledger_entries WHERE account_id = ?::uuid AND entry_date BETWEEN ?::date AND ?::date",
                        BigDecimal.class, accountId, from, to);
        return v == null ? java.math.BigDecimal.ZERO : v;
    }

    private static java.math.BigDecimal bd(Object v) {
        if (v == null) return java.math.BigDecimal.ZERO;
        return v instanceof java.math.BigDecimal b ? b : new java.math.BigDecimal(String.valueOf(v));
    }
}
