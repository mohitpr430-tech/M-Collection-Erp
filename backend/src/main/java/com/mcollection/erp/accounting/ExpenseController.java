package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounting/expenses")
public class ExpenseController {

    private final ExpenseService expenses;

    public ExpenseController(ExpenseService expenses) { this.expenses = expenses; }

    public record CreateRequest(String category, UUID accountId, String payee, String amount,
                                String paymentMode, UUID bankAccountId, String expenseDate,
                                String dueDate, String referenceNo, String description) {}

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_CREATE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ExpenseRecord create(@RequestBody CreateRequest req) {
        return expenses.create(req.category(), req.accountId(), req.payee(),
                new java.math.BigDecimal(req.amount()), req.paymentMode(), req.bankAccountId(),
                req.expenseDate() == null ? null : LocalDate.parse(req.expenseDate()),
                req.dueDate() == null ? null : LocalDate.parse(req.dueDate()),
                req.referenceNo(), req.description());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public PageResponse<ExpenseRecord> search(@RequestParam(required = false) String status,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        Page<ExpenseRecord> p = expenses.search(status, q, page, size);
        return PageResponse.of(p, e -> e);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public ExpenseRecord view(@PathVariable UUID id) { return expenses.require(id); }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_CREATE + "')")
    public ExpenseRecord submit(@PathVariable UUID id) { return expenses.submit(id); }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_APPROVE + "')")
    public ExpenseRecord approve(@PathVariable UUID id) { return expenses.approve(id); }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_APPROVE + "')")
    public ExpenseRecord reject(@PathVariable UUID id,
                                @RequestBody(required = false) Map<String, Object> body) {
        return expenses.reject(id, body == null ? null : (String) body.get("reason"));
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_POST + "')")
    public Map<String, Object> post(@PathVariable UUID id,
                                    @org.springframework.web.bind.annotation.RequestHeader(
                                            value = "Idempotency-Key", required = false) String idemKey) {
        return expenses.post(id, idemKey);
    }

    public record PayRequest(UUID bankAccountId) {}

    @PostMapping("/{id}/pay")
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_POST + "')")
    public Map<String, Object> pay(@PathVariable UUID id, @RequestBody PayRequest req,
                                   @org.springframework.web.bind.annotation.RequestHeader(
                                           value = "Idempotency-Key", required = false) String idemKey) {
        return expenses.pay(id, req.bankAccountId(), idemKey);
    }
}
