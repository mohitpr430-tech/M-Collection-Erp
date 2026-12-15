package com.mcollection.erp.sales;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.pos.PosDtos;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class SalesController {

    private final SalesService sales;
    private final CheckoutService checkout;
    private final SalesReturnService returns;
    private final JdbcTemplate jdbc;

    public SalesController(SalesService sales, CheckoutService checkout,
                           SalesReturnService returns, JdbcTemplate jdbc) {
        this.sales = sales;
        this.checkout = checkout;
        this.returns = returns;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ POS

    @PostMapping("/api/v1/pos/checkout")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_SALE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PosDtos.CheckoutResponse checkout(
            @RequestBody PosDtos.CheckoutRequest req,
            @org.springframework.web.bind.annotation.RequestHeader(
                    value = "Idempotency-Key", required = false) String idemKey) {
        return checkout.checkout(req, idemKey);
    }

    // ----------------------------------------------------------------- sales

    @GetMapping("/api/v1/sales")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PageResponse<PosDtos.SaleListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) UUID cashierId,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<Sale> p = sales.search(status, paymentStatus, cashierId, mobile, q, page, size);
        return PageResponse.of(p, this::toRow);
    }

    @GetMapping("/api/v1/sales/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.SaleView get(@PathVariable UUID id) {
        return sales.view(id, false);
    }

    @GetMapping("/api/v1/sales/{id}/invoice")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.SaleView invoice(@PathVariable UUID id,
                                    @RequestParam(defaultValue = "false") boolean reprint) {
        return sales.view(id, reprint);
    }

    @PostMapping("/api/v1/sales/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CANCEL_SALE + "')")
    public PosDtos.SaleView cancel(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return sales.cancel(id, body == null ? null : body.get("reason"));
    }

    // -------------------------------------------------------------- payments

    @GetMapping("/api/v1/sales/{id}/payments")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.PaymentView> payments(@PathVariable UUID id) {
        return sales.view(id, false).payments();
    }

    @PostMapping("/api/v1/sales/{id}/payments/{paymentId}/verify")
    @PreAuthorize("hasAuthority('" + Permissions.POS_VERIFY_UPI + "')")
    public PosDtos.SaleView verify(@PathVariable UUID id, @PathVariable UUID paymentId,
                                   @RequestBody(required = false) Map<String, Object> body) {
        boolean approve = body == null || !Boolean.FALSE.equals(body.get("approve"));
        return sales.verifyPayment(id, paymentId, approve);
    }

    // --------------------------------------------------------------- returns

    @PostMapping("/api/v1/sales/{id}/returns")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_RETURN + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PosDtos.ReturnView createReturn(@PathVariable UUID id,
                                           @RequestBody PosDtos.ReturnCreateRequest req) {
        return returns.create(id, req);
    }

    @GetMapping("/api/v1/sales/{id}/returns")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.ReturnView> returnsForSale(@PathVariable UUID id) {
        return returns.search(null, id, 0, 100).getContent().stream()
                .map(r -> returns.view(r.getId())).toList();
    }

    @GetMapping("/api/v1/sales/{id}/return-eligibility")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_RETURN + "')")
    public List<PosDtos.ReturnEligibilityRow> returnEligibility(@PathVariable UUID id) {
        return sales.returnEligibility(id);
    }

    @GetMapping("/api/v1/returns")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PageResponse<PosDtos.ReturnListRow> returnsList(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SalesReturn> p = returns.search(status, null, page, size);
        return PageResponse.of(p, this::toReturnRow);
    }

    @GetMapping("/api/v1/returns/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.ReturnView returnDetail(@PathVariable UUID id) {
        return returns.view(id);
    }

    @PostMapping("/api/v1/returns/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.POS_APPROVE_RETURN + "')")
    public PosDtos.ReturnView approveReturn(@PathVariable UUID id,
                                            @RequestBody(required = false) Map<String, String> body) {
        return returns.approve(id,
                body == null ? null : body.get("refundMethod"),
                body == null ? null : body.get("refundReference"));
    }

    @PostMapping("/api/v1/returns/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.POS_PROCESS_REFUND + "')")
    public PosDtos.ReturnView postReturn(@PathVariable UUID id,
                                         @org.springframework.web.bind.annotation.RequestHeader(
                                                 value = "Idempotency-Key", required = false) String idemKey) {
        return returns.post(id, idemKey);
    }

    private PosDtos.SaleListRow toRow(Sale s) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT string_agg(DISTINCT method, '+') AS methods FROM sale_payments WHERE sale_id = ?::uuid",
                s.getId());
        String methods = rows.isEmpty() ? "" : (String) rows.get(0).get("methods");
        String cashierName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, s.getCashierId());
        return new PosDtos.SaleListRow(s.getId(), s.getInvoiceNo(), s.getStatus(), s.getPaymentStatus(),
                cashierName, s.getCustomerName(), s.getGrandTotal(), s.getPaidTotal(),
                s.getBalanceDue(), s.getCreatedAt().toString(),
                methods == null ? "" : methods);
    }

    private PosDtos.ReturnListRow toReturnRow(SalesReturn r) {
        String invoiceNo = jdbc.queryForObject(
                "SELECT invoice_no FROM sales WHERE id = ?", String.class, r.getSaleId());
        String requestedByName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getRequestedBy());
        return new PosDtos.ReturnListRow(r.getId(), r.getReturnNo(), invoiceNo, r.getStatus(),
                r.getRefundAmount(), requestedByName, r.getCreatedAt().toString());
    }
}
