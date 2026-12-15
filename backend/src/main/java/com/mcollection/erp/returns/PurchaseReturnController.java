package com.mcollection.erp.returns;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchase-returns")
public class PurchaseReturnController {

    private final PurchaseReturnService service;

    public PurchaseReturnController(PurchaseReturnService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_VIEW + "')")
    public PageResponse<ReturnDtos.ReturnListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ReturnDtos.ReturnView> p = service.search(status, supplierId, page, size)
                .map(r -> service.view(r.getId()));
        return PageResponse.of(p, this::toRow);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnDtos.ReturnView create(@RequestBody ReturnDtos.ReturnCreateRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_VIEW + "')")
    public ReturnDtos.ReturnView get(@PathVariable UUID id) {
        return service.view(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_APPROVE + "')")
    public ReturnDtos.ReturnView approve(@PathVariable UUID id) {
        return service.approve(id);
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_POST + "')")
    public ReturnDtos.ReturnView post(
            @PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestHeader(
                    value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.post(id, idempotencyKey);
    }

    private ReturnDtos.ReturnListRow toRow(ReturnDtos.ReturnView v) {
        return new ReturnDtos.ReturnListRow(v.id(), v.returnNo(), v.supplierName(), v.grnNumber(),
                v.status(), v.reasonCode(), v.totalQty(), v.totalValue());
    }
}
