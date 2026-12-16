package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounting")
public class BankController {

    private final BankService banks;
    private final BankStatementService statements;

    public BankController(BankService banks, BankStatementService statements) {
        this.banks = banks;
        this.statements = statements;
    }

    public record BankAccountRequest(String name, String kind, UUID glAccountId, String bankName,
                                     String accountNo, String ifsc, String upiId, String notes) {}

    @GetMapping("/bank-accounts")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public List<Map<String, Object>> list() { return banks.list(); }

    @PostMapping("/bank-accounts")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_SETTINGS_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public BankAccount create(@RequestBody BankAccountRequest req) {
        return banks.create(req.name(), req.kind(), req.glAccountId(), req.bankName(),
                req.accountNo(), req.ifsc(), req.upiId(), req.notes());
    }

    public record TransferRequest(UUID toAccountId, String amount, String date, String narration) {}

    @PostMapping("/bank-accounts/{id}/transfer")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> transfer(@PathVariable UUID id, @RequestBody TransferRequest req,
                                        @org.springframework.web.bind.annotation.RequestHeader(
                                                value = "Idempotency-Key", required = false) String idemKey) {
        return banks.transfer(id, req.toAccountId(), new BigDecimal(req.amount()),
                LocalDate.parse(req.date()), req.narration(), idemKey);
    }

    public record ChargeRequest(String amount, String date, String narration) {}

    @PostMapping("/bank-accounts/{id}/charges")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> charge(@PathVariable UUID id, @RequestBody ChargeRequest req) {
        return banks.bankCharge(id, new BigDecimal(req.amount()), LocalDate.parse(req.date()), req.narration());
    }

    @PostMapping("/bank-accounts/{id}/interest")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> interest(@PathVariable UUID id, @RequestBody ChargeRequest req) {
        return banks.interestReceived(id, new BigDecimal(req.amount()),
                LocalDate.parse(req.date()), req.narration());
    }

    @GetMapping("/cash-book")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public Map<String, Object> cashBook(@RequestParam String from, @RequestParam String to,
                                        @RequestParam(required = false) UUID glAccountId) {
        return banks.book(glAccountId, LocalDate.parse(from), LocalDate.parse(to), BankAccount.K_CASH);
    }

    @GetMapping("/bank-book")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public Map<String, Object> bankBook(@RequestParam String from, @RequestParam String to,
                                        @RequestParam(required = false) UUID glAccountId) {
        return banks.book(glAccountId, LocalDate.parse(from), LocalDate.parse(to), BankAccount.K_BANK);
    }

    public record ImportRequest(UUID bankAccountId, String fileName, String csv) {}

    @PostMapping("/bank-statements/import")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_RECONCILE + "')")
    public Map<String, Object> importStatement(@RequestBody ImportRequest req) {
        return statements.importCsv(req.bankAccountId(), req.fileName(), req.csv());
    }

    @GetMapping("/bank-statements/{bankAccountId}/suggestions")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public List<Map<String, Object>> suggestions(@PathVariable UUID bankAccountId) {
        return statements.suggestions(bankAccountId);
    }

    public record MatchRequest(UUID glEntryId, String note) {}

    @PostMapping("/bank-reconciliation/{statementLineId}/match")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_RECONCILE + "')")
    public Map<String, Object> match(@PathVariable UUID statementLineId, @RequestBody MatchRequest req) {
        return statements.match(statementLineId, req.glEntryId(), req.note());
    }

    @PostMapping("/bank-reconciliation/{statementLineId}/reconcile")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_RECONCILE + "')")
    public Map<String, Object> reconcile(@PathVariable UUID statementLineId, @RequestBody MatchRequest req) {
        return statements.reconcile(statementLineId, req.glEntryId(), req.note());
    }

    public record IgnoreRequest(String reason) {}

    @PostMapping("/bank-reconciliation/{statementLineId}/ignore")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_RECONCILE + "')")
    public Map<String, Object> ignore(@PathVariable UUID statementLineId, @RequestBody IgnoreRequest req) {
        return statements.ignore(statementLineId, req.reason());
    }

    @GetMapping("/bank-reconciliation/status")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public Map<String, Object> status(@RequestParam UUID bankAccountId,
                                      @RequestParam String from, @RequestParam String to) {
        return statements.status(bankAccountId, LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/bank-statements")
    @PreAuthorize("hasAuthority('" + Permissions.BANK_VIEW + "')")
    public List<Map<String, Object>> imports(@RequestParam(required = false) UUID bankAccountId) {
        return statements.imports(bankAccountId);
    }
}
