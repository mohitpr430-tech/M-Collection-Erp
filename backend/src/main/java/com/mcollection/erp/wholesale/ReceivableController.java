package com.mcollection.erp.wholesale;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** Collections, allocation, outstanding and statements. */
@RestController
@RequestMapping("/api/v1/receivables")
public class ReceivableController {

    private final ReceivableService receivables;

    public ReceivableController(ReceivableService receivables) {
        this.receivables = receivables;
    }

    @PostMapping("/collections")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.PAYMENT_COLLECTION_CREATE + "')")
    public WholesaleDtos.ReceiptView createReceipt(
            @RequestBody WholesaleDtos.ReceiptCreateRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return receivables.createReceipt(req, idemKey);
    }

    @GetMapping("/collections")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.ReceiptListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<CustomerReceipt> p = receivables.searchReceipts(status, customerId, page, size);
        return PageResponse.of(p, this::toRow);
    }

    @GetMapping("/collections/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.ReceiptView get(@PathVariable UUID id) {
        return receivables.receiptView(receivables.requireReceipt(id));
    }

    @PostMapping("/collections/{id}/verify")
    @PreAuthorize("hasAuthority('" + Permissions.PAYMENT_VERIFY + "')")
    public WholesaleDtos.ReceiptView verify(@PathVariable UUID id,
                                            @RequestBody(required = false) Map<String, Object> body) {
        boolean approve = body == null || !Boolean.FALSE.equals(body.get("approve"));
        return receivables.verify(id, approve);
    }

    @PostMapping("/collections/{id}/allocate")
    @PreAuthorize("hasAuthority('" + Permissions.PAYMENT_ALLOCATE + "')")
    public WholesaleDtos.ReceiptView allocate(
            @PathVariable UUID id,
            @RequestBody WholesaleDtos.AllocationRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return receivables.allocate(id, req, idemKey);
    }

    @PostMapping("/collections/{id}/reverse")
    @PreAuthorize("hasAuthority('" + Permissions.PAYMENT_REVERSE + "')")
    public WholesaleDtos.ReceiptView reverse(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return receivables.reverse(id, body == null ? null : body.get("reason"));
    }

    @GetMapping("/customers/{id}/outstanding")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_VIEW + "')")
    public WholesaleDtos.OutstandingView outstanding(@PathVariable UUID id) {
        return receivables.outstanding(id);
    }

    @GetMapping("/customers/{id}/statement")
    @PreAuthorize("hasAuthority('" + Permissions.CUSTOMER_STATEMENT_VIEW + "')")
    public WholesaleDtos.StatementView statement(@PathVariable UUID id) {
        return receivables.statement(id);
    }

    private WholesaleDtos.ReceiptListRow toRow(CustomerReceipt r) {
        WholesaleDtos.ReceiptView v = receivables.receiptView(r);
        return new WholesaleDtos.ReceiptListRow(v.id(), v.receiptNo(), v.customerName(), v.receiptDate(),
                v.amount(), v.method(), v.status(), v.unallocatedAmount());
    }
}
