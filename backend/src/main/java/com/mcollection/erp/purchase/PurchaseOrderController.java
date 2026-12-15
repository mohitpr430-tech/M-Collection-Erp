package com.mcollection.erp.purchase;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchase-orders")
public class PurchaseOrderController {

    private final PurchaseOrderService service;
    private final RequisitionService requisitions;
    private final JdbcTemplate jdbc;

    public PurchaseOrderController(PurchaseOrderService service, RequisitionService requisitions,
                                   JdbcTemplate jdbc) {
        this.service = service;
        this.requisitions = requisitions;
        this.jdbc = jdbc;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_VIEW + "')")
    public PageResponse<PurchaseDtos.PoListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<PurchaseOrder> p = service.search(status, supplierId, q, page, size);
        return PageResponse.of(p, this::toRow);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseDtos.PoView create(@RequestBody PurchaseDtos.PoCreateRequest req) {
        return service.create(req, null);
    }

    @PostMapping("/from-requisition/{requisitionId}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseDtos.PoView createFromRequisition(@PathVariable UUID requisitionId,
                                                     @RequestBody PurchaseDtos.ConvertRequest body) {
        PurchaseDtos.RequisitionView reqView = requisitions.view(requisitionId);
        if (reqView.lines() == null || reqView.lines().isEmpty()) {
            throw new com.mcollection.erp.shared.api.ApiExceptions.ValidationException(
                    "Requisition has no lines to convert");
        }
        // conversion policy: one supplier per PO — all lines must agree (or none preferred → 422)
        java.util.Set<UUID> preferred = new java.util.HashSet<>();
        for (var l : reqView.lines()) {
            if (l.preferredSupplierId() != null) preferred.add(l.preferredSupplierId());
        }
        if (preferred.size() != 1) {
            throw new com.mcollection.erp.shared.api.ApiExceptions.ValidationException(
                    "Conversion requires exactly one preferred supplier across the requisition lines " +
                    "(found " + preferred.size() + "). Set the preferred supplier, then convert.");
        }
        UUID supplierId = preferred.iterator().next();
        List<PurchaseDtos.PoLineRequest> lines = new ArrayList<>();
        for (var l : reqView.lines()) {
            lines.add(new PurchaseDtos.PoLineRequest(l.variantId(), l.requestedQty(),
                    l.expectedUnitPrice() == null ? BigDecimal.ZERO : l.expectedUnitPrice(),
                    BigDecimal.ZERO, BigDecimal.ZERO, null, null));
        }
        var create = new PurchaseDtos.PoCreateRequest(supplierId, body.warehouseId(), null, null, null,
                null, null, null,
                "Converted from requisition " + reqView.requisitionNo(), lines);
        return service.create(create, requisitionId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_VIEW + "')")
    public PurchaseDtos.PoView get(@PathVariable UUID id) {
        return service.view(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_EDIT + "')")
    public PurchaseDtos.PoView update(@PathVariable UUID id, @RequestParam("v") Long version,
                                      @RequestBody PurchaseDtos.PoUpdateRequest req) {
        return service.update(id, version, req);
    }

    @PutMapping("/{id}/lines")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_EDIT + "')")
    public PurchaseDtos.PoView replaceLines(@PathVariable UUID id, @RequestParam("v") Long version,
                                            @RequestBody List<PurchaseDtos.PoLineRequest> lines) {
        return service.replaceLines(id, version, lines);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_SUBMIT + "')")
    public PurchaseDtos.PoView submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.PoView approve(@PathVariable UUID id) {
        return service.approve(id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.PoView reject(@PathVariable UUID id,
                                      @RequestBody PurchaseDtos.RejectRequest body) {
        return service.reject(id, body.reason());
    }

    @PostMapping("/{id}/send")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_EDIT + "')")
    public PurchaseDtos.PoView send(@PathVariable UUID id,
                                    @RequestBody(required = false) Map<String, String> body) {
        return service.send(id, body == null ? null : body.get("supplierRefNo"));
    }

    @PostMapping("/{id}/hold")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.PoView hold(@PathVariable UUID id,
                                    @RequestBody PurchaseDtos.RejectRequest body) {
        return service.hold(id, body.reason());
    }

    @PostMapping("/{id}/resume")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.PoView resume(@PathVariable UUID id) {
        return service.resume(id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_CANCEL + "')")
    public PurchaseDtos.PoView cancel(@PathVariable UUID id,
                                      @RequestBody PurchaseDtos.RejectRequest body) {
        return service.cancel(id, body.reason());
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_APPROVE + "')")
    public PurchaseDtos.PoView close(@PathVariable UUID id) {
        return service.close(id);
    }

    private PurchaseDtos.PoListRow toRow(PurchaseOrder po) {
        Map<String, Object> m = jdbc.queryForMap("""
                SELECT s.name AS supplier_name,
                       COALESCE((SELECT SUM(ordered_qty) FROM purchase_order_lines WHERE po_id = ?), 0) AS ordered,
                       COALESCE((SELECT SUM(received_qty) FROM purchase_order_lines WHERE po_id = ?), 0) AS received
                FROM purchase_orders po JOIN suppliers s ON s.id = po.supplier_id WHERE po.id = ?
                """, po.getId(), po.getId(), po.getId());
        return new PurchaseDtos.PoListRow(po.getId(), po.getPoNumber(),
                (String) m.get("supplier_name"), po.getStatus(), po.getOrderDate(),
                po.getExpectedDelivery(), po.getGrandTotal(),
                (BigDecimal) m.get("ordered"), (BigDecimal) m.get("received"), po.getOrigin());
    }
}
