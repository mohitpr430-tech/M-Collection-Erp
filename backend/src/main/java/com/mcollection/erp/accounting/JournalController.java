package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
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
@RequestMapping("/api/v1/accounting/journals")
public class JournalController {

    private final JournalService journals;

    public JournalController(JournalService journals) { this.journals = journals; }

    public record LineRequest(UUID accountId, String accountCode, String debit, String credit,
                              String description) {}

    public record CreateRequest(String voucherType, String voucherDate, String referenceNo,
                                String narration, List<LineRequest> lines) {}

    private List<JournalService.LineInput> toLines(List<LineRequest> lines) {
        return lines == null ? List.of() : lines.stream().map(l -> new JournalService.LineInput(
                l.accountId(), l.accountCode(),
                l.debit() == null ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(l.debit()),
                l.credit() == null ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(l.credit()),
                l.description())).toList();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public PageResponse<JournalVoucher> search(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) String type,
                                               @RequestParam(required = false) String from,
                                               @RequestParam(required = false) String to,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        Page<JournalVoucher> p = journals.search(status, type,
                from == null ? null : LocalDate.parse(from), to == null ? null : LocalDate.parse(to),
                q, page, size);
        return PageResponse.of(p, v -> v);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_CREATE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody CreateRequest req,
                                      @org.springframework.web.bind.annotation.RequestHeader(
                                              value = "Idempotency-Key", required = false) String idemKey) {
        JournalVoucher v = journals.createDraft(req.voucherType(),
                LocalDate.parse(req.voucherDate()), req.referenceNo(), req.narration(),
                toLines(req.lines()));
        return Map.of("id", v.getId(), "voucherNo", v.getVoucherNo(), "status", v.getStatus());
    }

    public record UpdateRequest(String voucherDate, String referenceNo, String narration,
                                List<LineRequest> lines) {}

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_CREATE + "')")
    public Map<String, Object> update(@PathVariable UUID id, @RequestBody UpdateRequest req) {
        JournalVoucher v = journals.updateDraft(id, req.voucherDate() == null ? null
                        : LocalDate.parse(req.voucherDate()), req.referenceNo(), req.narration(),
                toLines(req.lines()));
        return Map.of("id", v.getId(), "voucherNo", v.getVoucherNo(), "status", v.getStatus());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> view(@PathVariable UUID id) { return journals.view(id); }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_APPROVE + "')")
    public Map<String, Object> submit(@PathVariable UUID id) {
        JournalVoucher v = journals.submit(id);
        return Map.of("id", v.getId(), "status", v.getStatus());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_APPROVE + "')")
    public Map<String, Object> approve(@PathVariable UUID id) {
        JournalVoucher v = journals.approve(id);
        return Map.of("id", v.getId(), "status", v.getStatus());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_APPROVE + "')")
    public Map<String, Object> reject(@PathVariable UUID id, @RequestBody(required = false) Map<String, Object> body) {
        JournalVoucher v = journals.reject(id, body == null ? null : (String) body.get("reason"));
        return Map.of("id", v.getId(), "status", v.getStatus());
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> post(@PathVariable UUID id,
                                    @org.springframework.web.bind.annotation.RequestHeader(
                                            value = "Idempotency-Key", required = false) String idemKey) {
        JournalVoucher v = journals.post(id, idemKey);
        return Map.of("id", v.getId(), "voucherNo", v.getVoucherNo(), "status", v.getStatus(),
                "totalDebit", v.getTotalDebit());
    }

    public record ReverseRequest(String reason) {}

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_REVERSE + "')")
    public Map<String, Object> reverse(@PathVariable UUID id, @RequestBody ReverseRequest req) {
        JournalVoucher rev = journals.reverse(id, req.reason());
        return Map.of("reversalVoucherId", rev.getId(), "reversalVoucherNo", rev.getVoucherNo(),
                "status", rev.getStatus());
    }
}
