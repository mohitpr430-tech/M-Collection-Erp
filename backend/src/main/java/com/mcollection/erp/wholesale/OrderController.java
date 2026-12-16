package com.mcollection.erp.wholesale;

import com.mcollection.erp.company.CompanyRepository;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Wholesale sales order + wholesale invoice endpoints. */
@RestController
@RequestMapping("/api/v1/wholesale/orders")
public class OrderController {

    private final SalesOrderService orders;
    private final WholesaleInvoiceRepository invoiceRepo;
    private final CompanyRepository companies;

    public OrderController(SalesOrderService orders, WholesaleInvoiceRepository invoiceRepo,
                           CompanyRepository companies) {
        this.orders = orders;
        this.invoiceRepo = invoiceRepo;
        this.companies = companies;
    }

    @PostMapping
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_CREATE + "')")
    public WholesaleDtos.OrderView create(
            @RequestBody WholesaleDtos.OrderUpsertRequest req,
            @RequestParam(name = "submit", defaultValue = "false") boolean submit) {
        return orders.create(req, submit);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.OrderListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID salespersonId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<WholesaleSalesOrder> p = orders.search(status, customerId, salespersonId, page, size);
        return PageResponse.of(p, orders::toRow);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.OrderView get(@PathVariable UUID id) {
        return orders.view(id);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_CREATE + "')")
    public WholesaleDtos.OrderView submit(@PathVariable UUID id) {
        return orders.submit(id);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_APPROVE + "')")
    public WholesaleDtos.OrderView confirm(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        boolean override = body != null && Boolean.TRUE.equals(body.get("overrideApproved"));
        String reason = body == null ? null : (String) body.get("overrideReason");
        return orders.confirm(id, override, reason, idemKey);
    }

    @PostMapping("/{id}/reserve")
    @PreAuthorize("hasAuthority('" + Permissions.ORDER_FULFILL + "')")
    public WholesaleDtos.OrderView reserve(
            @PathVariable UUID id,
            @RequestBody(required = false) WholesaleDtos.ReserveRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return orders.reserve(id, req == null ? null : req.orderItemIds(), idemKey);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_CANCEL + "')")
    public WholesaleDtos.OrderView cancel(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return orders.cancel(id, body == null ? null : body.get("reason"));
    }

    @PostMapping("/{id}/fulfill")
    @PreAuthorize("hasAuthority('" + Permissions.ORDER_FULFILL + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public WholesaleDtos.FulfillmentView fulfill(
            @PathVariable UUID id,
            @RequestBody WholesaleDtos.FulfillRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return orders.fulfill(id, req, idemKey);
    }

    @GetMapping("/{id}/fulfillments")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public List<WholesaleDtos.FulfillmentView> fulfillments(@PathVariable UUID id) {
        return orders.fulfillmentsFor(id);
    }

    @PostMapping("/{id}/invoice")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_APPROVE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public WholesaleDtos.InvoiceView invoice(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return orders.invoice(id, idemKey);
    }

    // ------------------------------------------------------ wholesale invoices

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.InvoiceView> invoices(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<WholesaleInvoice> p = invoiceRepo.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, customerId, null,
                q == null || q.isBlank() ? null : q,
                org.springframework.data.domain.PageRequest.of(page, Math.min(size, 100)));
        return PageResponse.of(p, orders::viewInvoice);
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.InvoiceView invoiceDetail(@PathVariable UUID id) {
        return orders.viewInvoice(orders.requireInvoice(id));
    }
}
