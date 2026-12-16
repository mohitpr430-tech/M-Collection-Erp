package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounting/accounts")
public class ChartOfAccountsController {

    private final ChartOfAccountsService accounts;

    public ChartOfAccountsController(ChartOfAccountsService accounts) { this.accounts = accounts; }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public List<ChartOfAccount> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return accounts.list(includeInactive);
    }

    public record CreateRequest(String code, String name, String accountType, UUID parentId,
                                String description) {}

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.CHART_OF_ACCOUNTS_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ChartOfAccount create(@RequestBody CreateRequest req) {
        return accounts.create(req.code(), req.name(), req.accountType(), req.parentId(), req.description());
    }

    public record UpdateRequest(String name, String description, Boolean active) {}

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.CHART_OF_ACCOUNTS_MANAGE + "')")
    public ChartOfAccount update(@PathVariable UUID id, @RequestBody UpdateRequest req) {
        return accounts.update(id, req.name(), req.description(), req.active());
    }

    @GetMapping("/{id}/ledger")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> ledger(@PathVariable UUID id,
                                      @RequestParam String from, @RequestParam String to) {
        return accounts.ledger(id, LocalDate.parse(from), LocalDate.parse(to));
    }
}
