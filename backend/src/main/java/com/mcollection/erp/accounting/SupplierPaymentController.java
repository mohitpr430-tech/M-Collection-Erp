package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Supplier payments (completes the Phase 3 payable foundation). */
@RestController
@RequestMapping("/api/v1/supplier-payments")
public class SupplierPaymentController {

    private final SupplierPaymentService payments;

    public SupplierPaymentController(SupplierPaymentService payments) { this.payments = payments; }

    public record PaymentRequest(UUID supplierId, String amount, String method, String date,
                                 String reference, String notes) {}

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.EXPENSE_POST + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Map<String, Object> record(@RequestBody PaymentRequest req,
                                      @org.springframework.web.bind.annotation.RequestHeader(
                                              value = "Idempotency-Key", required = false) String idemKey) {
        return payments.record(req.supplierId(), new BigDecimal(req.amount()), req.method(),
                req.date() == null ? null : LocalDate.parse(req.date()), req.reference(), req.notes());
    }

    @GetMapping("/outstanding")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public Map<String, Object> outstanding() { return payments.supplierOutstanding(); }
}
