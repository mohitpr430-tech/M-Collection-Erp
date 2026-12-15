package com.mcollection.erp.purchase;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchase-requisitions")
public class RequisitionController {

    private final RequisitionService service;

    public RequisitionController(RequisitionService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_VIEW + "')")
    public PageResponse<PurchaseDtos.RequisitionView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<PurchaseDtos.RequisitionView> p = service.search(status, q, page, size)
                .map(r -> service.view(r.getId()));
        return PageResponse.of(p, v -> v);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseDtos.RequisitionView create(@RequestBody PurchaseDtos.RequisitionCreateRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_VIEW + "')")
    public PurchaseDtos.RequisitionView get(@PathVariable UUID id) {
        return service.view(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CREATE + "')")
    public PurchaseDtos.RequisitionView update(@PathVariable UUID id, @RequestParam("v") Long version,
                                               @RequestBody PurchaseDtos.RequisitionCreateRequest req) {
        return service.update(id, version, req);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_SUBMIT + "')")
    public PurchaseDtos.RequisitionView submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.RequisitionView approve(@PathVariable UUID id) {
        return service.approve(id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.RequisitionView reject(@PathVariable UUID id,
                                               @RequestBody PurchaseDtos.RejectRequest body) {
        return service.reject(id, body.reason());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CANCEL + "')")
    public PurchaseDtos.RequisitionView cancel(@PathVariable UUID id,
                                               @RequestBody(required = false) PurchaseDtos.RejectRequest body) {
        return service.cancel(id, body == null ? null : body.reason());
    }
}
