package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounting/periods")
public class PeriodController {

    private final AccountingPeriodService periods;

    public PeriodController(AccountingPeriodService periods) { this.periods = periods; }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public List<AccountingPeriod> list() { return periods.list(); }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_PERIOD_CLOSE + "')")
    public AccountingPeriod close(@PathVariable UUID id) { return periods.close(id); }

    public record ReopenRequest(String reason) {}

    @PostMapping("/{id}/reopen")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_PERIOD_REOPEN + "')")
    public AccountingPeriod reopen(@PathVariable UUID id, @RequestBody ReopenRequest req) {
        return periods.reopen(id, req.reason());
    }
}
