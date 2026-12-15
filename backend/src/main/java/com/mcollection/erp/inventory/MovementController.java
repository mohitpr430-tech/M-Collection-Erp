package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Stock Movements")
@RequestMapping("/api/v1/inventory/movements")
public class MovementController {

    private final StockPostingService posting;
    private final MovementService movements;
    private final JdbcTemplate jdbc;

    public MovementController(StockPostingService posting, MovementService movements, JdbcTemplate jdbc) {
        this.posting = posting;
        this.movements = movements;
        this.jdbc = jdbc;
    }

    public record TransferRequest(String warehouseId, String fromLocationId, String toLocationId,
                                  String variantId, String stockStatus, String quantity,
                                  String referenceNo, String reason, String capacityOverrideReason) {}

    @Operation(summary = "Location transfer (validated, capacity-checked, atomic; partial quantities allowed)")
    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_MOVEMENT_CREATE + "')")
    public ResponseEntity<Map<String, Object>> transfer(@RequestBody TransferRequest req,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        InventoryMovement m = movements.transfer(
                UUID.fromString(req.warehouseId()),
                UUID.fromString(req.fromLocationId()),
                UUID.fromString(req.toLocationId()),
                UUID.fromString(req.variantId()),
                req.stockStatus(),
                new java.math.BigDecimal(req.quantity().trim()),
                req.referenceNo(), req.reason(), req.capacityOverrideReason(),
                idemKey);
        return ResponseEntity.status(201).body(movements.asTransferResult(m));
    }

    @Operation(summary = "Movement list (variant/warehouse filters)")
    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Page<Map<String, Object>> list(@RequestParam(required = false) UUID variantId,
                                          @RequestParam(required = false) UUID warehouseId,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (variantId != null) { where.append(" AND m.variant_id = ? "); args.add(variantId); }
        if (warehouseId != null) { where.append(" AND m.warehouse_id = ? "); args.add(warehouseId); }
        Integer total = jdbc.queryForObject("SELECT count(*) FROM inventory_movements m " + where,
                Integer.class, args.toArray());
        var content = jdbc.queryForList("""
                SELECT m.id, m.movement_no, m.movement_type, m.status, m.warehouse_id, w.code AS warehouse_code,
                       m.from_location_id, lf.code AS from_location_code, m.to_location_id, lt.code AS to_location_code,
                       m.variant_id, v.sku, pr.name AS product_name, m.stock_status, m.quantity,
                       m.reason, m.reference_no, m.reversal_of, u.email AS posted_by_email, m.posted_at
                FROM inventory_movements m
                JOIN warehouses w ON w.id = m.warehouse_id
                JOIN product_variants v ON v.id = m.variant_id
                JOIN products pr ON pr.id = v.product_id
                LEFT JOIN warehouse_locations lf ON lf.id = m.from_location_id
                LEFT JOIN warehouse_locations lt ON lt.id = m.to_location_id
                LEFT JOIN users u ON u.id = m.posted_by
                """ + where + " ORDER BY m.posted_at DESC, m.id DESC LIMIT ? OFFSET ?",
                appendPage(args, size, page));
        return new org.springframework.data.domain.PageImpl<>(content,
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200)),
                total == null ? 0 : total);
    }

    private static java.util.List<Object> appendPage(java.util.List<Object> args, int size, int page) {
        var out = new java.util.ArrayList<>(args);
        out.add(Math.min(Math.max(size, 1), 200));
        out.add((long) Math.max(page, 0) * Math.min(Math.max(size, 1), 200));
        return out;
    }

    @Operation(summary = "Movement details")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Map<String, Object> get(@PathVariable UUID id) {
        InventoryMovement m = jdbc.queryForObject(
                "SELECT * FROM inventory_movements WHERE id = ?",
                (rs, i) -> {
                    InventoryMovement mv = new InventoryMovement();
                    mv.setId(rs.getObject("id", java.util.UUID.class));
                    mv.setMovementNo(rs.getString("movement_no"));
                    mv.setMovementType(rs.getString("movement_type"));
                    mv.setStatus(rs.getString("status"));
                    mv.setQuantity(rs.getBigDecimal("quantity"));
                    mv.setReason(rs.getString("reason"));
                    mv.setReferenceNo(rs.getString("reference_no"));
                    mv.setPostedAt(rs.getObject("posted_at", java.time.OffsetDateTime.class));
                    return mv;
                }, id);
        return Map.of("id", m.getId().toString(), "movementNo", m.getMovementNo(),
                "movementType", m.getMovementType(), "status", m.getStatus(),
                "quantity", m.getQuantity(), "reason", m.getReason() == null ? "" : m.getReason(),
                "referenceNo", m.getReferenceNo() == null ? "" : m.getReferenceNo(),
                "postedAt", m.getPostedAt().toString());
    }

    public record ReverseRequest(String reason) {}

    @Operation(summary = "Reverse a posted movement with compensating ledger rows (never edits history)")
    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_MOVEMENT_REVERSE + "')")
    public ResponseEntity<Map<String, Object>> reverse(@PathVariable UUID id, @RequestBody ReverseRequest req) {
        InventoryMovement reversal = posting.reverse(id, req.reason());
        return ResponseEntity.status(201).body(Map.of(
                "reversalMovementId", reversal.getId().toString(),
                "reversalMovementNo", reversal.getMovementNo(),
                "originalMovementNo", reversal.getReferenceNo() == null ? "" : reversal.getReferenceNo(),
                "reversedBy", SecurityUtils.actorName()));
    }
}
