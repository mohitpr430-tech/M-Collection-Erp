package com.mcollection.erp.inventory;

import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-side inventory queries (server-side filtering/sorting/pagination —
 * the browser never loads the whole dataset). Also: ledger vs balance
 * reconciliation (ledger is authoritative; balances are projections).
 */
@Service
public class InventoryQueryService {

    private final JdbcTemplate jdbc;

    public InventoryQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record InventorySearchParams(String q, UUID warehouseId, UUID locationId, UUID categoryId,
                                        UUID brandId, String size, String origin, String packaging,
                                        String stockFilter, String stockStatus, String sort, int page, int pageSize) {}

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> search(InventorySearchParams p) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (p.stockStatus() != null && !p.stockStatus().isBlank()) {
            where.append(" AND b.stock_status = ? ");
            args.add(p.stockStatus());
        } else {
            where.append(" AND b.stock_status = 'SELLABLE' ");
        }

        if (p.q() != null && !p.q().isBlank()) {
            where.append(" AND (v.sku ILIKE ? OR pr.name ILIKE ? OR pr.code ILIKE ? OR pr.article_no ILIKE ?) ");
            String like = "%" + p.q().trim() + "%";
            args.add(like); args.add(like); args.add(like); args.add(like);
        }
        if (p.warehouseId() != null) { where.append(" AND b.warehouse_id = ? "); args.add(p.warehouseId()); }
        if (p.locationId() != null) { where.append(" AND b.location_id = ? "); args.add(p.locationId()); }
        if (p.categoryId() != null) { where.append(" AND pr.category_id = ? "); args.add(p.categoryId()); }
        if (p.brandId() != null) { where.append(" AND pr.brand_id = ? "); args.add(p.brandId()); }
        if (p.size() != null && !p.size().isBlank()) { where.append(" AND v.size_value ILIKE ? "); args.add("%" + p.size() + "%"); }
        if (p.origin() != null && !p.origin().isBlank()) { where.append(" AND COALESCE(v.origin, pr.origin) = ? "); args.add(p.origin()); }
        if (p.packaging() != null && !p.packaging().isBlank()) { where.append(" AND v.packaging = ? "); args.add(p.packaging()); }
        switch (p.stockFilter() == null ? "" : p.stockFilter()) {
            case "IN_STOCK" -> where.append(" AND (b.on_hand_qty - b.reserved_qty) > 0 ");
            case "OUT_OF_STOCK" -> where.append(" AND (b.on_hand_qty - b.reserved_qty) <= 0 ");
            case "LOW_STOCK" -> where.append(" AND (b.on_hand_qty - b.reserved_qty) > 0 AND t.id IS NOT NULL " +
                    "AND (b.on_hand_qty - b.reserved_qty) <= t.min_qty ");
            case "RESERVED" -> where.append(" AND b.reserved_qty > 0 ");
            case "DAMAGED" -> where.append(" AND b.stock_status = 'DAMAGED' ");
            case "QUARANTINED" -> where.append(" AND b.stock_status = 'QUARANTINED' ");
            default -> {}
        }

        String base = """
                FROM stock_balances b
                JOIN product_variants v ON v.id = b.variant_id
                JOIN products pr ON pr.id = v.product_id
                JOIN warehouses w ON w.id = b.warehouse_id
                JOIN warehouse_locations l ON l.id = b.location_id
                LEFT JOIN stock_thresholds t ON t.variant_id = v.id
                """ + where;

        String sort = switch (p.sort() == null ? "" : p.sort()) {
            case "qty_asc" -> " ORDER BY (b.on_hand_qty - b.reserved_qty) ASC ";
            case "qty_desc" -> " ORDER BY (b.on_hand_qty - b.reserved_qty) DESC ";
            case "product" -> " ORDER BY pr.name ASC, v.size_value ASC ";
            default -> " ORDER BY pr.name ASC, v.size_value ASC, b.location_id ";
        };

        Integer total = jdbc.queryForObject("SELECT count(*) " + base, Integer.class, args.toArray());
        String sql = """
                SELECT b.id AS balance_id, b.variant_id, v.sku, v.size_system, v.size_value, v.color_name,
                       v.packaging, COALESCE(v.origin, pr.origin) AS origin, pr.name AS product_name,
                       pr.code AS product_code, pr.type AS product_type,
                       b.warehouse_id, w.code AS warehouse_code, b.location_id, l.code AS location_code,
                       l.name AS location_name, b.stock_status,
                       b.on_hand_qty, b.reserved_qty, (b.on_hand_qty - b.reserved_qty) AS available_qty,
                       t.min_qty, t.reorder_qty, b.version
                """ + base + sort + " LIMIT ? OFFSET ?";
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(p.pageSize());
        pageArgs.add((long) p.page() * p.pageSize());
        List<Map<String, Object>> content = jdbc.queryForList(sql, pageArgs.toArray());
        return new PageImpl<>(content, PageRequest.of(p.page(), p.pageSize()), total == null ? 0 : total);
    }

    /** Variant stock roll-up: totals per status + per-location breakdown. */
    @Transactional(readOnly = true)
    public Map<String, Object> variantStock(UUID variantId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT b.stock_status, SUM(b.on_hand_qty) AS on_hand, SUM(b.reserved_qty) AS reserved
                FROM stock_balances b WHERE b.variant_id = ? GROUP BY b.stock_status
                """, variantId);
        Map<String, Object> totals = new LinkedHashMap<>();
        BigDecimal sellable = BigDecimal.ZERO, reserved = BigDecimal.ZERO, damaged = BigDecimal.ZERO,
                quarantined = BigDecimal.ZERO, blocked = BigDecimal.ZERO, onHand = BigDecimal.ZERO;
        for (Map<String, Object> r : rows) {
            BigDecimal oh = (BigDecimal) r.get("on_hand");
            BigDecimal rs = (BigDecimal) r.get("reserved");
            onHand = onHand.add(oh == null ? BigDecimal.ZERO : oh);
            switch ((String) r.get("stock_status")) {
                case "SELLABLE" -> { sellable = oh; reserved = rs == null ? BigDecimal.ZERO : rs; }
                case "DAMAGED" -> damaged = oh;
                case "QUARANTINED" -> quarantined = oh;
                case "BLOCKED" -> blocked = oh;
                default -> {}
            }
        }
        totals.put("onHand", onHand);
        totals.put("available", sellable.subtract(reserved));
        totals.put("reserved", reserved);
        totals.put("damaged", damaged);
        totals.put("quarantined", quarantined);
        totals.put("blocked", blocked);
        totals.put("locations", variantLocations(variantId));
        return totals;
    }

    /** Per-location availability for a variant (a variant may live on many shelves). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> variantLocations(UUID variantId) {
        return jdbc.queryForList("""
                SELECT b.variant_id, b.warehouse_id, w.code AS warehouse_code, b.location_id,
                       l.code AS location_code, l.name AS location_name, l.location_type,
                       b.stock_status, b.on_hand_qty, b.reserved_qty, (b.on_hand_qty - b.reserved_qty) AS available_qty
                FROM stock_balances b
                JOIN warehouses w ON w.id = b.warehouse_id
                JOIN warehouse_locations l ON l.id = b.location_id
                WHERE b.variant_id = ?
                ORDER BY (b.on_hand_qty - b.reserved_qty) DESC, l.code
                """, variantId);
    }

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> ledger(UUID variantId, UUID warehouseId, String movementType,
                                            int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        // build WHERE directly for speed and clarity
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (variantId != null) { where.append(" AND e.variant_id = ? "); args.add(variantId); }
        if (warehouseId != null) { where.append(" AND e.warehouse_id = ? "); args.add(warehouseId); }
        if (movementType != null && !movementType.isBlank()) { where.append(" AND e.movement_type = ? "); args.add(movementType); }
        Integer total = jdbc.queryForObject("SELECT count(*) FROM stock_ledger e " + where, Integer.class, args.toArray());
        List<Map<String, Object>> content = jdbc.queryForList("""
                SELECT e.id, e.movement_id, m.movement_no, e.variant_id, v.sku, pr.name AS product_name,
                       e.warehouse_id, w.code AS warehouse_code, e.from_location_id, lf.code AS from_location_code,
                       e.to_location_id, lt.code AS to_location_code, e.stock_status, e.quantity_delta,
                       e.movement_type, e.reference_no, e.reason, e.user_id, u.email AS user_email,
                       e.correlation_id, e.created_at
                FROM stock_ledger e
                LEFT JOIN inventory_movements m ON m.id = e.movement_id
                JOIN product_variants v ON v.id = e.variant_id
                JOIN products pr ON pr.id = v.product_id
                JOIN warehouses w ON w.id = e.warehouse_id
                LEFT JOIN warehouse_locations lf ON lf.id = e.from_location_id
                LEFT JOIN warehouse_locations lt ON lt.id = e.to_location_id
                LEFT JOIN users u ON u.id = e.user_id
                """ + where + " ORDER BY e.created_at DESC, e.id DESC LIMIT ? OFFSET ?",
                appendPage(args, size, page).toArray());
        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    private List<Object> appendPage(List<Object> args, int size, int page) {
        List<Object> out = new ArrayList<>(args);
        out.add(Math.min(Math.max(size, 1), 200));
        out.add((long) Math.max(page, 0) * Math.min(Math.max(size, 1), 200));
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> summary() {
        Map<String, Object> s = new LinkedHashMap<>();
        Map<String, Object> totals = jdbc.queryForMap("""
                SELECT COALESCE(SUM(on_hand_qty), 0) AS on_hand,
                       COALESCE(SUM(reserved_qty), 0) AS reserved,
                       count(DISTINCT variant_id) AS variants,
                       count(DISTINCT location_id) AS locations
                FROM stock_balances WHERE stock_status = 'SELLABLE'
                """);
        s.put("sellableOnHand", totals.get("on_hand"));
        s.put("reserved", totals.get("reserved"));
        s.put("available", ((BigDecimal) totals.get("on_hand")).subtract((BigDecimal) totals.get("reserved")));
        s.put("variantCount", totals.get("variants"));
        s.put("locationCount", totals.get("locations"));
        s.put("damaged", jdbc.queryForObject(
                "SELECT COALESCE(SUM(on_hand_qty),0) FROM stock_balances WHERE stock_status='DAMAGED'", BigDecimal.class));
        s.put("quarantined", jdbc.queryForObject(
                "SELECT COALESCE(SUM(on_hand_qty),0) FROM stock_balances WHERE stock_status='QUARANTINED'", BigDecimal.class));
        s.put("activeReservations", jdbc.queryForObject(
                "SELECT count(*) FROM inventory_reservations WHERE status='ACTIVE'", Integer.class));
        s.put("movementsToday", jdbc.queryForObject(
                "SELECT count(*) FROM inventory_movements WHERE posted_at >= date_trunc('day', now())", Integer.class));
        return s;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> alerts(UUID warehouseId) {
        String sql = """
                SELECT b.variant_id, v.sku, pr.name AS product_name, v.size_value, w.code AS warehouse_code,
                       (b.on_hand_qty - b.reserved_qty) AS available_qty, t.min_qty, t.reorder_qty,
                       CASE WHEN (b.on_hand_qty - b.reserved_qty) <= 0 THEN 'OUT_OF_STOCK'
                            WHEN (b.on_hand_qty - b.reserved_qty) <= t.min_qty THEN 'LOW_STOCK'
                            WHEN (b.on_hand_qty - b.reserved_qty) <= t.reorder_qty THEN 'REORDER_REQUIRED'
                       END AS alert
                FROM stock_balances b
                JOIN product_variants v ON v.id = b.variant_id
                JOIN products pr ON pr.id = v.product_id
                JOIN warehouses w ON w.id = b.warehouse_id
                JOIN stock_thresholds t ON t.variant_id = v.id
                WHERE b.stock_status = 'SELLABLE'
                  AND (b.on_hand_qty - b.reserved_qty) <= GREATEST(t.reorder_qty, t.min_qty)
                """ + (warehouseId != null ? " AND b.warehouse_id = ? " : "")
                + " ORDER BY (b.on_hand_qty - b.reserved_qty) ASC";
        return warehouseId != null
                ? jdbc.queryForList(sql, warehouseId)
                : jdbc.queryForList(sql);
    }

    /** Ledger vs balance reconciliation — Σ(ledger deltas) must equal each balance.
     *  Ledger rows attribute by SIGN: a negative delta leaves from_location, a positive
     *  delta arrives at to_location (enforced by ck_ledger_location_by_sign). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> reconcile() {
        return jdbc.queryForList("""
                WITH ledger_tot AS (
                    SELECT variant_id,
                           CASE WHEN quantity_delta < 0 THEN from_location_id ELSE to_location_id END AS location_id,
                           stock_status, SUM(quantity_delta) AS delta
                    FROM stock_ledger
                    GROUP BY variant_id,
                             CASE WHEN quantity_delta < 0 THEN from_location_id ELSE to_location_id END,
                             stock_status
                ),
                ledger_bal AS (
                    SELECT variant_id, location_id, stock_status, SUM(delta) AS ledger_qty
                    FROM ledger_tot GROUP BY variant_id, location_id, stock_status
                )
                SELECT COALESCE(lb.variant_id, b.variant_id) AS variant_id,
                       COALESCE(lb.location_id, b.location_id) AS location_id,
                       COALESCE(lb.stock_status, b.stock_status) AS stock_status,
                       COALESCE(lb.ledger_qty, 0) AS ledger_qty,
                       COALESCE(b.on_hand_qty, 0) AS balance_qty
                FROM ledger_bal lb
                FULL JOIN stock_balances b
                    ON b.variant_id = lb.variant_id AND b.location_id = lb.location_id AND b.stock_status = lb.stock_status
                WHERE COALESCE(lb.ledger_qty, 0) <> COALESCE(b.on_hand_qty, 0)
                LIMIT 100
                """);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> locationStock(UUID locationId, int page, int size) {
        Integer total = jdbc.queryForObject(
                "SELECT count(*) FROM stock_balances WHERE location_id = ?", Integer.class, locationId);
        List<Map<String, Object>> content = jdbc.queryForList("""
                SELECT b.variant_id, v.sku, v.size_value, v.color_name, v.packaging, pr.name AS product_name,
                       b.stock_status, b.on_hand_qty, b.reserved_qty, (b.on_hand_qty - b.reserved_qty) AS available_qty
                FROM stock_balances b
                JOIN product_variants v ON v.id = b.variant_id
                JOIN products pr ON pr.id = v.product_id
                WHERE b.location_id = ?
                ORDER BY (b.on_hand_qty - b.reserved_qty) DESC, v.sku
                LIMIT ? OFFSET ?
                """, locationId, size, (long) page * size);
        return Map.of("content", content, "totalElements", total == null ? 0 : total,
                "page", page, "size", size);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> byCode(String barcodeCode) {
        Map<String, Object> bc = jdbc.queryForMap(
                "SELECT id, variant_id, symbology, is_primary FROM barcode_registry WHERE code = ? AND is_active", barcodeCode);
        UUID variantId = (UUID) bc.get("variant_id");
        Map<String, Object> out = new LinkedHashMap<>(variantStock(variantId));
        out.put("variantId", variantId.toString());
        out.put("barcode", barcodeCode);
        return out;
    }

    static UUID parseUuid(String value, String field) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiExceptions.ValidationException(field + " must be a valid UUID");
        }
    }
}
