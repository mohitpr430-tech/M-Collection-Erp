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

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Accounting events (outbox), finance settings and source mappings. */
@RestController
@RequestMapping("/api/v1/accounting")
public class AccountingAdminController {

    private final AccountingEventService events;
    private final FinanceSettingsService settings;

    public AccountingAdminController(AccountingEventService events, FinanceSettingsService settings) {
        this.events = events;
        this.settings = settings;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> events(@RequestParam(required = false) String status) {
        return events.list(status, 0, 50);
    }

    @GetMapping("/events/stats")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> eventStats() { return events.stats(); }

    @PostMapping("/events/process")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> process() {
        int posted = events.drain();
        return Map.of("posted", posted);
    }

    @PostMapping("/events/{id}/requeue")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public AccountingEvent requeue(@PathVariable UUID id) { return events.requeue(id); }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public FinanceSettings settings() { return settings.require(); }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_SETTINGS_MANAGE + "')")
    public FinanceSettings updateSettings(@RequestBody Map<String, Object> req) {
        return settings.update(req);
    }

    @GetMapping("/mappings")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public List<AccountingSourceMapping> mappings() { return settings.listMappings(); }

    public record MappingRequest(String sourceType, String eventType, String slot,
                                 String accountCode, boolean active) {}

    @PostMapping("/mappings")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_SETTINGS_MANAGE + "')")
    public AccountingSourceMapping upsertMapping(@RequestBody MappingRequest req) {
        return settings.upsertMapping(req.sourceType(), req.eventType(), req.slot(),
                req.accountCode(), req.active());
    }
}
