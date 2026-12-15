package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Inventory")
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryQueryService queries;
    private final StockThresholdRepository thresholds;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.audit.AuditService audit;

    public InventoryController(InventoryQueryService queries, StockThresholdRepository thresholds,
                               JdbcTemplate jdbc, com.mcollection.erp.audit.AuditService audit) {
        this.queries = queries;
        this.thresholds = thresholds;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Operation(summary = "Inventory search: server-side filter/sort/pagination")
    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Page<Map<String, Object>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) String size,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String packaging,
            @RequestParam(required = false) String stockFilter,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return queries.search(new InventoryQueryService.InventorySearchParams(
                q, warehouseId, locationId, categoryId, brandId, size, origin, packaging,
                stockFilter, stockStatus, sort, Math.max(page, 0), Math.min(Math.max(pageSize, 1), 200)));
    }

    @Operation(summary = "Variant stock roll-up (totals + per-location)")
    @GetMapping("/variants/{variantId}")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Map<String, Object> variantStock(@PathVariable UUID variantId) {
        return queries.variantStock(variantId);
    }

    @Operation(summary = "Per-location availability for a variant")
    @GetMapping("/variants/{variantId}/locations")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public List<Map<String, Object>> variantLocations(@PathVariable UUID variantId) {
        return queries.variantLocations(variantId);
    }

    @Operation(summary = "Stock ledger (immutable movement history, paginated)")
    @GetMapping("/ledger")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_LEDGER_VIEW + "')")
    public Page<Map<String, Object>> ledger(@RequestParam(required = false) UUID variantId,
                                            @RequestParam(required = false) UUID warehouseId,
                                            @RequestParam(required = false) String movementType,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return queries.ledger(variantId, warehouseId, movementType, page, size);
    }

    @Operation(summary = "Inventory summary tiles (real data only — zero when genuinely zero)")
    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Map<String, Object> summary() {
        return queries.summary();
    }

    @Operation(summary = "Low-stock / out-of-stock / reorder alerts")
    @GetMapping("/alerts")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public List<Map<String, Object>> alerts(@RequestParam(required = false) UUID warehouseId) {
        return queries.alerts(warehouseId);
    }

    @Operation(summary = "Reconciliation: ledger totals vs balance projections (empty = consistent)")
    @GetMapping("/reconcile")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_LEDGER_VIEW + "')")
    public List<Map<String, Object>> reconcile() {
        return queries.reconcile();
    }

    public record ThresholdRequest(String minQty, String reorderQty, String preferredLocationId) {}

    @Operation(summary = "Get thresholds for a variant")
    @GetMapping("/variants/{variantId}/thresholds")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public ResponseEntity<StockThreshold> thresholds(@PathVariable UUID variantId) {
        return ResponseEntity.of(thresholds.findByVariantId(variantId));
    }

    @Operation(summary = "Set thresholds for a variant (low-stock/reorder foundation)")
    @PutMapping("/variants/{variantId}/thresholds")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_THRESHOLD_EDIT + "')")
    @org.springframework.transaction.annotation.Transactional
    public StockThreshold setThresholds(@PathVariable UUID variantId, @RequestBody ThresholdRequest req) {
        StockThreshold t = thresholds.findByVariantId(variantId).orElseGet(() -> {
            StockThreshold nt = new StockThreshold();
            nt.setVariantId(variantId);
            return nt;
        });
        if (req.minQty() != null) t.setMinQty(new java.math.BigDecimal(req.minQty().trim()));
        if (req.reorderQty() != null) t.setReorderQty(new java.math.BigDecimal(req.reorderQty().trim()));
        if (req.minQty() != null && req.reorderQty() != null
                && t.getReorderQty().compareTo(t.getMinQty()) < 0) {
            throw new com.mcollection.erp.shared.api.ApiExceptions.ValidationException(
                    "reorderQty cannot be below minQty");
        }
        if (req.preferredLocationId() != null && !req.preferredLocationId().isBlank()) {
            t.setPreferredLocationId(InventoryQueryService.parseUuid(req.preferredLocationId(), "preferredLocationId"));
        }
        t.setUpdatedBy(com.mcollection.erp.identity.security.SecurityUtils.requireUser().userId());
        t.setUpdatedAt(java.time.OffsetDateTime.now());
        StockThreshold saved = thresholds.save(t);
        audit.record("THRESHOLD_UPDATED", "STOCK_THRESHOLD", saved.getId(),
                Map.of("variantId", variantId.toString(), "minQty", t.getMinQty(), "reorderQty", t.getReorderQty()));
        return saved;
    }
}
