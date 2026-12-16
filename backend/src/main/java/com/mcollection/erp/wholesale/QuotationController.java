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

/** Quotation lifecycle endpoints. */
@RestController
@RequestMapping("/api/v1/wholesale/quotations")
public class QuotationController {

    private final QuotationService quotations;

    public QuotationController(QuotationService quotations) {
        this.quotations = quotations;
    }

    @PostMapping
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_CREATE + "')")
    public WholesaleDtos.QuotationView create(@RequestBody WholesaleDtos.QuoteUpsertRequest req) {        return quotations.create(req);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.QuotationView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID salespersonId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<WholesaleQuotation> p = quotations.search(status, customerId, salespersonId, page, size);
        return PageResponse.of(p, q -> quotations.view(q.getId()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.QuotationView get(@PathVariable UUID id) {
        return quotations.view(id);
    }

    @PostMapping("/{id}/send")
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_CREATE + "')")
    public WholesaleDtos.QuotationView send(@PathVariable UUID id) {
        return quotations.send(id);
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_APPROVE + "')")
    public WholesaleDtos.QuotationView accept(@PathVariable UUID id) {
        return quotations.decide(id, true);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_APPROVE + "')")
    public WholesaleDtos.QuotationView reject(@PathVariable UUID id) {
        return quotations.decide(id, false);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_CREATE + "')")
    public WholesaleDtos.QuotationView cancel(@PathVariable UUID id) {
        return quotations.cancel(id);
    }

    @PostMapping("/{id}/convert")
    @PreAuthorize("hasAuthority('" + Permissions.QUOTATION_CREATE + "')")
    public Map<String, Object> convert(@PathVariable UUID id,
                                       @RequestParam UUID warehouseId,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        UUID orderId = quotations.convert(id, warehouseId, idemKey);
        return Map.of("orderId", orderId.toString());
    }
}
