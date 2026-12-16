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
 * Cash & bank management: accounts bound to GL accounts, contra transfers,
 * bank charges/interest vouchers, cash book and bank book. Only masked
 * account numbers are stored or returned.
 */
@Service
public class BankService {

    private final BankAccountRepository bankAccounts;
    private final ChartOfAccountRepository accounts;
    private final JournalService journals;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public BankService(BankAccountRepository bankAccounts, ChartOfAccountRepository accounts,
                       JournalService journals, CompanyRepository companies, JdbcTemplate jdbc) {
        this.bankAccounts = bankAccounts;
        this.accounts = accounts;
        this.journals = journals;
        this.companies = companies;
        this.jdbc = jdbc;
    }

    @Transactional
    public BankAccount create(String name, String kind, UUID glAccountId, String bankName,
                              String accountNo, String ifsc, String upiId, String notes) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_SETTINGS_MANAGE);
        UUID companyId = companies.requirePrimary().getId();
        if (!List.of(BankAccount.K_CASH, BankAccount.K_BANK).contains(kind)) {
            throw new ApiExceptions.ValidationException("kind must be CASH or BANK");
        }
        ChartOfAccount gl;
        if (glAccountId != null) {
            gl = accounts.findById(glAccountId)
                    .filter(a -> a.getCompanyId().equals(companyId))
                    .orElseThrow(() -> new ApiExceptions.ValidationException("GL account not found"));
        } else {
            String code = BankAccount.K_CASH.equals(kind)
                    ? "1010" : "1021"; // settings defaults exist as seed; explicit GL wins
            gl = accounts.findByCompanyIdAndCode(companyId, code)
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("Default " + kind + " account missing"));
        }
        if (gl.isGroup() || !ChartOfAccount.T_ASSET.equals(gl.getAccountType())) {
            throw new ApiExceptions.ValidationException("Bank/cash GL account must be a posting ASSET account");
        }
        BankAccount b = new BankAccount();
        b.setCompanyId(companyId);
        b.setName(name);
        b.setKind(kind);
        b.setGlAccountId(gl.getId());
        b.setBankName(bankName);
        b.setAccountNoMasked(mask(accountNo));
        b.setIfscMasked(ifsc == null || ifsc.isBlank() ? null : mask(ifsc));
        b.setUpiId(upiId);
        b.setNotes(notes);
        b.setCreatedBy(SecurityUtils.currentUser().userId());
        return bankAccounts.save(b);
    }

    /** Mask everything but the last 4 characters. Full numbers are never stored. */
    private static String mask(String v) {
        if (v == null || v.isBlank()) return null;
        String clean = v.replaceAll("\\s", "");
        int keep = Math.min(4, clean.length());
        return "••••" + clean.substring(clean.length() - keep);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        UUID c = companies.requirePrimary().getId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT b.id::text, b.name, b.kind, b.gl_account_id::text, a.code AS gl_code,
                       a.name AS gl_name, b.bank_name, b.account_no_masked, b.ifsc_masked,
                       b.upi_id, b.active,
                       COALESCE((SELECT SUM(e.debit - e.credit) FROM general_ledger_entries e
                                 WHERE e.account_id = b.gl_account_id), 0) AS gl_balance
                FROM bank_accounts b JOIN chart_of_accounts a ON a.id = b.gl_account_id
                WHERE b.company_id = ?::uuid
                ORDER BY b.kind, b.name
                """, c);
        return rows;
    }

    @Transactional(readOnly = true)
    public BankAccount require(UUID id) {
        return bankAccounts.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Bank account not found"));
    }

    /** Contra voucher: money moved between own accounts. */
    @Transactional
    public Map<String, Object> transfer(UUID fromId, UUID toId, BigDecimal amount, LocalDate date,
                                        String narration, String idemKey) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        if (fromId.equals(toId)) throw new ApiExceptions.ValidationException("Source and target are the same");
        if (amount.signum() <= 0) throw new ApiExceptions.ValidationException("Amount must be positive");
        BankAccount from = require(fromId);
        BankAccount to = require(toId);
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_CV, date, null,
                "Transfer: " + from.getName() + " → " + to.getName()
                        + (narration == null ? "" : " — " + narration),
                "BANK_TRANSFER", fromId,
                List.of(new JournalService.LineInput(to.getGlAccountId(), null, amount, BigDecimal.ZERO, null),
                        new JournalService.LineInput(from.getGlAccountId(), null, BigDecimal.ZERO, amount, null)));
        journals.postInternal(v, SecurityUtils.currentUser().userId());
        return Map.of("voucherNo", v.getVoucherNo(), "voucherId", v.getId());
    }

    /** Bank charge posted directly against the bank account. */
    @Transactional
    public Map<String, Object> bankCharge(UUID bankAccountId, BigDecimal amount, LocalDate date,
                                          String narration) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        if (amount.signum() <= 0) throw new ApiExceptions.ValidationException("Amount must be positive");
        BankAccount b = require(bankAccountId);
        ChartOfAccount charges = accounts.findByCompanyIdAndCode(companies.requirePrimary().getId(), "5210")
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Bank charges account missing"));
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_PV, date, null,
                "Bank charge: " + b.getName() + (narration == null ? "" : " — " + narration),
                "BANK_CHARGE", b.getId(),
                List.of(new JournalService.LineInput(charges.getId(), null, amount, BigDecimal.ZERO, null),
                        new JournalService.LineInput(b.getGlAccountId(), null, BigDecimal.ZERO, amount, null)));
        journals.postInternal(v, SecurityUtils.currentUser().userId());
        return Map.of("voucherNo", v.getVoucherNo(), "voucherId", v.getId());
    }

    /** Interest received posted directly to the bank account. */
    @Transactional
    public Map<String, Object> interestReceived(UUID bankAccountId, BigDecimal amount, LocalDate date,
                                                String narration) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        if (amount.signum() <= 0) throw new ApiExceptions.ValidationException("Amount must be positive");
        BankAccount b = require(bankAccountId);
        ChartOfAccount interest = accounts.findByCompanyIdAndCode(companies.requirePrimary().getId(), "4910")
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Interest received account missing"));
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_RV, date, null,
                "Interest received: " + b.getName() + (narration == null ? "" : " — " + narration),
                "BANK_INTEREST", b.getId(),
                List.of(new JournalService.LineInput(b.getGlAccountId(), null, amount, BigDecimal.ZERO, null),
                        new JournalService.LineInput(interest.getId(), null, BigDecimal.ZERO, amount, null)));
        journals.postInternal(v, SecurityUtils.currentUser().userId());
        return Map.of("voucherNo", v.getVoucherNo(), "voucherId", v.getId());
    }

    /** Cash/bank book: movements of one GL account (or all cash/bank accounts) with running balance. */
    @Transactional(readOnly = true)
    public Map<String, Object> book(UUID glAccountId, LocalDate from, LocalDate to, String kind) {
        UUID companyId = companies.requirePrimary().getId();
        String accountFilter = glAccountId != null
                ? "e.account_id = '" + glAccountId + "'::uuid"
                : ("e.account_id IN (SELECT gl_account_id FROM bank_accounts WHERE company_id = '"
                        + companyId + "'::uuid" + (kind != null ? " AND kind = '" + kind + "'" : "") + ")");
        BigDecimal opening = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                WHERE %s AND e.entry_date < ?::date
                """.formatted(accountFilter), BigDecimal.class, from);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.entry_date, v.voucher_no, v.voucher_type, v.narration,
                       e.debit, e.credit, (e.debit - e.credit) AS net
                FROM general_ledger_entries e JOIN journal_vouchers v ON v.id = e.voucher_id
                WHERE %s AND e.entry_date BETWEEN ?::date AND ?::date
                ORDER BY e.entry_date, v.voucher_no
                """.formatted(accountFilter), from, to);
        BigDecimal running = opening == null ? BigDecimal.ZERO : opening;
        for (Map<String, Object> r : rows) {
            running = running.add(bd(r.get("net")));
            r.put("runningBalance", running);
        }
        return Map.of("openingBalance", opening == null ? BigDecimal.ZERO : opening,
                "closingBalance", running, "rows", rows, "from", from.toString(), "to", to.toString());
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }
}
