package com.mcollection.erp.grn;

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

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/goods-receipts")
public class GrnController {

    private final GrnService service;

    public GrnController(GrnService service) {
        this.service = service;
    }

    /** Draft scaffold from an approved PO: remaining quantities per line. */
    @GetMapping("/next")
    @PreAuthorize("hasAuthority('" + Permissions.GRN_CREATE + "')")
    public GrnDtos.ScaffoldView scaffold(@RequestParam("poId") UUID poId) {
        return service.scaffold(poId);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.GRN_VIEW + "')")
    public PageResponse<GrnDtos.ListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID poId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<GrnDtos.View> p = service.search(status, supplierId, poId, q, page, size)
                .map(g -> service.view(g.getId()));
        return PageResponse.of(p, this::toRow);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.GRN_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public GrnDtos.View create(@RequestBody GrnDtos.CreateRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.GRN_VIEW + "')")
    public GrnDtos.View get(@PathVariable UUID id) {
        return service.view(id);
    }

    @PostMapping("/{id}/inspect")
    @PreAuthorize("hasAuthority('" + Permissions.GRN_INSPECT + "')")
    public GrnDtos.View inspect(@PathVariable UUID id, @RequestBody GrnDtos.InspectRequest req) {
        return service.inspect(id, req);
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.GRN_POST + "')")
    public GrnDtos.View post(@PathVariable UUID id,
                             @org.springframework.web.bind.annotation.RequestHeader(
                                     value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.post(id, idempotencyKey);
    }

    private GrnDtos.ListRow toRow(GrnDtos.View v) {
        return new GrnDtos.ListRow(v.id(), v.grnNumber(), v.poNumber(), v.supplierName(), v.status(),
                v.receiptDate(), v.totalReceivedQty(), v.transportRef());
    }
}
