package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bank statement import (CSV: date,description,reference,amount — signed) and
 * reconciliation. Imported lines NEVER create accounting entries; they are
 * matched against the existing bank GL ledger by amount/date/reference.
 */
@Service
public class BankStatementService {

    private final BankStatementImportRepository imports;
    private final BankStatementLineRepository lines;
    private final BankReconciliationRepository reconciliations;
    private final BankService banks;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public BankStatementService(BankStatementImportRepository imports, BankStatementLineRepository lines,
                                BankReconciliationRepository reconciliations, BankService banks,
                                CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.imports = imports;
        this.lines = lines;
        this.reconciliations = reconciliations;
        this.banks = banks;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record ImportRow(int lineNo, LocalDate date, String description, String ref, BigDecimal amount) {}

    @Transactional
    public Map<String, Object> importCsv(UUID bankAccountId, String fileName, String csv) {
        SecurityUtils.requirePermission(Permissions.BANK_RECONCILE);
        BankAccount bank = banks.require(bankAccountId);
        UUID companyId = companies.requirePrimary().getId();
        String hash = sha256(csv == null ? "" : csv);

        List<ImportRow> parsed = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new StringReader(csv == null ? "" : csv))) {
            String header = r.readLine();
            if (header == null || !header.toLowerCase().contains("date")) {
                throw new ApiExceptions.ValidationException(
                        "CSV must start with a header row containing: date,description,reference,amount");
            }
            int no = 1;
            String row;
            while ((row = r.readLine()) != null) {
                if (row.isBlank()) continue;
                String[] parts = row.split(",", -1);
                if (parts.length < 4) {
                    throw new ApiExceptions.ValidationException(
                            "Row " + (no + 1) + ": expected 4 columns (date,description,reference,amount)");
                }
                try {
                    BigDecimal amt = new BigDecimal(parts[3].trim());
                    if (amt.signum() == 0) {
                        throw new ApiExceptions.ValidationException("Row " + (no + 1) + ": amount is zero");
                    }
                    parsed.add(new ImportRow(no, LocalDate.parse(parts[0].trim()),
                            parts[1].trim(), parts[2].trim(), amt));
                } catch (java.lang.NumberFormatException | java.time.format.DateTimeParseException e) {
                    throw new ApiExceptions.ValidationException(
                            "Row " + (no + 1) + ": invalid date or amount format (expected yyyy-MM-dd / decimal)");
                }
                no++;
            }
        } catch (ApiExceptions.ValidationException ve) {
            throw ve;
        } catch (Exception io) {
            throw new ApiExceptions.BadRequestException("Could not read CSV content");
        }
        if (parsed.isEmpty()) {
            throw new ApiExceptions.ValidationException("Statement contains no data rows");
        }

        BankStatementImport imp = new BankStatementImport();
        imp.setCompanyId(companyId);
        imp.setBankAccountId(bankAccountId);
        imp.setFileName(fileName);
        imp.setFileHash(hash);
        imp.setImportedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        try {
            imp = imports.save(imp);
        } catch (org.springframework.dao.DataIntegrityViolationException dup) {
            throw new ApiExceptions.ConflictException(
                    "Duplicate statement: this exact file was already imported for the company");
        }

        int inserted = 0;
        for (ImportRow row : parsed) {
            String lineHash = sha256(bankAccountId + "|" + row.date() + "|" + row.amount().stripTrailingZeros()
                    .toPlainString() + "|" + row.ref() + "|" + row.description());
            BankStatementLine l = new BankStatementLine();
            l.setCompanyId(companyId);
            l.setImportId(imp.getId());
            l.setBankAccountId(bankAccountId);
            l.setLineNo(row.lineNo());
            l.setTxnDate(row.date());
            l.setDescription(row.description());
            l.setRefNo(row.ref());
            l.setAmount(row.amount());
            l.setLineHash(lineHash);
            try {
                lines.save(l);
                inserted++;
            } catch (org.springframework.dao.DataIntegrityViolationException dup) {
                // duplicate statement line for this bank account — skipped, reported below
            }
        }
        imp.setLineCount(inserted);
        audit.record("BANK_STATEMENT_IMPORTED", "BANK_STATEMENT_IMPORT", imp.getId(),
                Map.of("bankAccountId", bankAccountId, "rows", inserted, "file", fileName));
        return Map.of("importId", imp.getId(), "rowsParsed", parsed.size(),
                "rowsInserted", inserted, "duplicatesSkipped", parsed.size() - inserted);
    }

    /** Suggestions: unreconciled GL entries matching a statement line (± amount, ±10 days, ref bonus). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> suggestions(UUID bankAccountId) {
        BankAccount bank = banks.require(bankAccountId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (BankStatementLine l : lines.findByBankAccountIdAndStatusOrderByTxnDateAsc(
                bankAccountId, BankStatementLine.ST_UNMATCHED)) {
            BigDecimal glSign = l.getAmount(); // + inflow → GL debit on the bank account
            List<Map<String, Object>> candidates = jdbc.queryForList("""
                    SELECT e.id::text AS gl_entry_id, v.id::text AS voucher_id, v.voucher_no,
                           e.entry_date, (e.debit - e.credit) AS gl_amount, v.narration, v.reference_no
                    FROM general_ledger_entries e
                    JOIN journal_vouchers v ON v.id = e.voucher_id
                    WHERE e.account_id = ?::uuid
                      AND (e.debit - e.credit) = ?
                      AND e.entry_date BETWEEN ?::date AND ?::date
                      AND NOT EXISTS (SELECT 1 FROM bank_reconciliations r
                                      WHERE r.gl_entry_id = e.id
                                        AND r.status IN ('MATCHED','RECONCILED'))
                    ORDER BY e.entry_date
                    LIMIT 5
                    """, bank.getGlAccountId(), glSign,
                    l.getTxnDate().minusDays(10), l.getTxnDate().plusDays(10));
            Map<String, Object> s = new java.util.LinkedHashMap<>();
            s.put("statementLineId", l.getId());
            s.put("txnDate", l.getTxnDate().toString());
            s.put("amount", l.getAmount());
            s.put("description", l.getDescription());
            s.put("refNo", l.getRefNo());
            s.put("candidates", candidates);
            if (!candidates.isEmpty()) out.add(s);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> match(UUID statementLineId, UUID glEntryId, String note) {
        SecurityUtils.requirePermission(Permissions.BANK_RECONCILE);
        BankStatementLine l = lines.findById(statementLineId).orElseThrow(
                () -> new ApiExceptions.NotFoundException("Statement line not found"));
        if (!l.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Statement line not found");
        }
        if (!List.of(BankStatementLine.ST_UNMATCHED, BankStatementLine.ST_SUGGESTED).contains(l.getStatus())) {
            throw new ApiExceptions.ValidationException("Line is already " + l.getStatus());
        }
        // verify the GL entry really belongs to this bank account and matches the amount
        Map<String, Object> gl = jdbc.queryForMap("""
                SELECT e.account_id::text, (e.debit - e.credit) AS signed_amount
                FROM general_ledger_entries e WHERE e.id = ?::uuid
                """, glEntryId);
        BankAccount bank = banks.require(l.getBankAccountId());
        if (!gl.get("account_id").equals(bank.getGlAccountId().toString())) {
            throw new ApiExceptions.ValidationException("GL entry does not belong to this bank account");
        }
        if (((BigDecimal) gl.get("signed_amount")).compareTo(l.getAmount()) != 0) {
            throw new ApiExceptions.ValidationException("GL entry amount does not match the statement line");
        }
        UUID reconId = upsertRecon(l, glEntryId, null, BankReconciliation.ST_MATCHED, note);
        l.setStatus(BankStatementLine.ST_MATCHED);
        lines.save(l);
        audit.record("BANK_LINE_MATCHED", "BANK_RECONCILIATION", reconId,
                Map.of("statementLineId", statementLineId, "glEntryId", glEntryId));
        return Map.of("reconciliationId", reconId, "status", BankReconciliation.ST_MATCHED);
    }

    @Transactional
    public Map<String, Object> reconcile(UUID statementLineId, UUID glEntryId, String note) {
        Map<String, Object> m = match(statementLineId, glEntryId, note);
        BankStatementLine l = lines.findById(statementLineId).orElseThrow();
        l.setStatus(BankStatementLine.ST_RECONCILED);
        lines.save(l);
        BankReconciliation r = reconciliations.findByStatementLineId(statementLineId).orElseThrow();
        r.setStatus(BankReconciliation.ST_RECONCILED);
        reconciliations.save(r);
        return Map.of("reconciliationId", r.getId(), "status", BankReconciliation.ST_RECONCILED);
    }

    @Transactional
    public Map<String, Object> ignore(UUID statementLineId, String reason) {
        SecurityUtils.requirePermission(Permissions.BANK_RECONCILE);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("Ignoring a statement line requires a reason (audit)");
        }
        BankStatementLine l = lines.findById(statementLineId).orElseThrow(
                () -> new ApiExceptions.NotFoundException("Statement line not found"));
        l.setStatus(BankStatementLine.ST_IGNORED);
        l.setIgnoreReason(reason);
        lines.save(l);
        upsertRecon(l, null, null, BankReconciliation.ST_IGNORED, reason);
        audit.record("BANK_LINE_IGNORED", "BANK_STATEMENT_LINE", statementLineId, Map.of("reason", reason));
        return Map.of("statementLineId", statementLineId, "status", BankStatementLine.ST_IGNORED);
    }

    private UUID upsertRecon(BankStatementLine l, UUID glEntryId, UUID voucherId, String status, String note) {
        BankReconciliation r = reconciliations.findByStatementLineId(l.getId()).orElseGet(() -> {
            BankReconciliation n = new BankReconciliation();
            n.setCompanyId(l.getCompanyId());
            n.setBankAccountId(l.getBankAccountId());
            n.setStatementLineId(l.getId());
            return n;
        });
        r.setGlEntryId(glEntryId);
        r.setVoucherId(voucherId);
        r.setStatus(status);
        r.setNote(note);
        r.setMatchedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        return reconciliations.save(r).getId();
    }

    /** Reconciliation overview for one bank account: book vs statement position. */
    @Transactional(readOnly = true)
    public Map<String, Object> status(UUID bankAccountId, LocalDate from, LocalDate to) {
        BankAccount bank = banks.require(bankAccountId);
        Map<String, Object> book = banks.book(bank.getGlAccountId(), from, to, null);
        List<Map<String, Object>> byStatus = jdbc.queryForList("""
                SELECT status, COUNT(*) AS lines, COALESCE(SUM(amount), 0) AS amount
                FROM bank_statement_lines WHERE bank_account_id = ?::uuid
                GROUP BY status ORDER BY status
                """, bankAccountId);
        List<Map<String, Object>> unreconciled = jdbc.queryForList("""
                SELECT id::text, txn_date, description, ref_no, amount, status
                FROM bank_statement_lines
                WHERE bank_account_id = ?::uuid AND status IN ('UNMATCHED','SUGGESTED')
                ORDER BY txn_date LIMIT 100
                """, bankAccountId);
        return Map.of("book", book, "statementByStatus", byStatus,
                "unreconciled", unreconciled);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> imports(UUID bankAccountId) {
        UUID companyId = companies.requirePrimary().getId();
        String sql = """
                SELECT i.id::text, i.file_name, i.line_count, i.created_at,
                       (SELECT COUNT(*) FROM bank_reconciliations r
                          JOIN bank_statement_lines bl ON bl.id = r.statement_line_id
                          WHERE bl.import_id = i.id AND r.status = 'RECONCILED') AS reconciled
                FROM bank_statement_imports i
                WHERE i.company_id = ?::uuid
                """ + (bankAccountId == null ? "" : " AND i.bank_account_id = ?::uuid")
                + " ORDER BY i.created_at DESC";
        return bankAccountId == null
                ? jdbc.queryForList(sql, companyId)
                : jdbc.queryForList(sql, companyId, bankAccountId);
    }

    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
