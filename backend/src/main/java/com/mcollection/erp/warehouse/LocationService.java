package com.mcollection.erp.warehouse;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Location hierarchy management. Racks create N default shelves (default 4,
 * configurable per rack — never assume four forever). Shelf capacity is
 * pair-equivalents; consumption per packaging type comes from
 * location_capacity_rules. Ordinary users cannot exceed capacity; an
 * authorized manager may override with a mandatory reason (audited).
 */
@Service
public class LocationService {

    public static final int DEFAULT_SHELVES_PER_RACK = 4;

    private final WarehouseLocationRepository locations;
    private final WarehouseRepository warehouses;
    private final LocationCapacityRuleRepository capacityRules;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public LocationService(WarehouseLocationRepository locations, WarehouseRepository warehouses,
                           LocationCapacityRuleRepository capacityRules, AuditService audit, JdbcTemplate jdbc) {
        this.locations = locations;
        this.warehouses = warehouses;
        this.capacityRules = capacityRules;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    public record LocationRequest(String warehouseId, String parentId, String code, String name,
                                  String locationType, String status, Integer sortOrder,
                                  String capacityUnit, String notes) {}

    public record RackRequest(String warehouseId, String parentZoneId, String code, String name,
                              Integer shelfCount, BigDecimal defaultShelfCapacity, String notes) {}

    public record ShelfCapacityRequest(BigDecimal capacityQty, String capacityUnit,
                                       String status, String notes, String overrideReason) {}

    public record CapacityView(String locationId, String code, String name, BigDecimal capacityQty,
                               String capacityUnit, BigDecimal occupiedUnits, BigDecimal availableUnits,
                               List<Map<String, Object>> rules) {}

    // ------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public List<WarehouseLocation> listByWarehouse(UUID warehouseId) {
        return locations.findByWarehouseIdOrderBySortOrderAscCodeAsc(warehouseId);
    }

    @Transactional(readOnly = true)
    public WarehouseLocation get(UUID id) {
        return locations.findWithWarehouse(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Location not found"));
    }

    @Transactional(readOnly = true)
    public List<WarehouseLocation> shelvesOfRack(UUID rackId) {
        return locations.findByParentIdOrderBySortOrderAscCodeAsc(rackId).stream()
                .filter(l -> "SHELF".equals(l.getLocationType()) || "BIN".equals(l.getLocationType()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WarehouseLocation> racksOfWarehouse(UUID warehouseId) {
        return locations.findByWarehouseAndType(warehouseId, "RACK");
    }

    // ------------------------------------------------------------- mutations

    @Transactional
    public WarehouseLocation create(UUID warehouseId, LocationRequest req) {
        Warehouse wh = warehouses.findById(warehouseId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Warehouse not found"));
        if (req.code() == null || req.code().isBlank()) {
            throw new ApiExceptions.ValidationException("Location code is required");
        }
        String type = req.locationType() == null ? "SHELF" : req.locationType();
        if (!List.of("ZONE", "RACK", "SHELF", "BIN").contains(type)) {
            throw new ApiExceptions.ValidationException("locationType must be ZONE, RACK, SHELF or BIN");
        }
        if (locations.existsByWarehouseAndCode(warehouseId, req.code())) {
            throw new ApiExceptions.ConflictException("Location code already exists in this warehouse: " + req.code());
        }
        WarehouseLocation parent = resolveParent(warehouseId, req.parentId(), type);
        WarehouseLocation l = new WarehouseLocation();
        l.setCompanyId(wh.getCompanyId());
        l.setWarehouse(wh);
        l.setParent(parent);
        l.setCode(req.code().toUpperCase());
        l.setName(req.name() == null || req.name().isBlank() ? req.code().toUpperCase() : req.name());
        l.setLocationType(type);
        l.setSortOrder(req.sortOrder() != null ? req.sortOrder() : nextSortOrder(parent.getId()));
        l.setNotes(req.notes());
        if ("SHELF".equals(type) || "BIN".equals(type)) {
            l.setCapacityUnit(req.capacityUnit() == null ? "PAIR" : req.capacityUnit());
        }
        locations.save(l);
        audit.record("LOCATION_CREATED", "WAREHOUSE_LOCATION", l.getId(),
                Map.of("code", l.getCode(), "type", type, "warehouse", wh.getCode()));
        return l;
    }

    @Transactional
    public WarehouseLocation update(UUID id, LocationRequest req, Long version) {
        WarehouseLocation l = get(id);
        if (version != null && version != l.getVersion()) {
            throw new ApiExceptions.ConflictException("Concurrent modification — reload and retry");
        }
        if ("WAREHOUSE".equals(l.getLocationType())) {
            throw new ApiExceptions.ValidationException("Edit the warehouse record itself, not its root location");
        }
        if (req.name() != null && !req.name().isBlank()) l.setName(req.name());
        if (req.status() != null) {
            if (!List.of("ACTIVE", "BLOCKED", "MAINTENANCE").contains(req.status())) {
                throw new ApiExceptions.ValidationException("status must be ACTIVE, BLOCKED or MAINTENANCE");
            }
            l.setStatus(req.status());
        }
        if (req.notes() != null) l.setNotes(req.notes());
        l.setUpdatedAt(OffsetDateTime.now());
        locations.save(l);
        audit.record("LOCATION_UPDATED", "WAREHOUSE_LOCATION", l.getId(), Map.of("code", l.getCode()));
        return l;
    }

    /**
     * Create a rack and its default shelf positions. The shelf count is
     * configurable per rack (system default 4 — see system_settings
     * inventory_defaults.defaultShelvesPerRack); shelves get the requested
     * default capacity in pair-equivalents.
     */
    @Transactional
    public List<WarehouseLocation> createRack(RackRequest req) {
        UUID warehouseId = parseUuid(req.warehouseId(), "warehouseId");
        Warehouse wh = warehouses.findById(warehouseId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Warehouse not found"));
        if (req.code() == null || !req.code().matches("[A-Za-z0-9_-]{2,40}")) {
            throw new ApiExceptions.ValidationException("Rack code must be 2-40 characters (letters, digits, dash, underscore)");
        }
        if (locations.existsByWarehouseAndCode(warehouseId, req.code())) {
            throw new ApiExceptions.ConflictException("Location code already exists in this warehouse: " + req.code());
        }
        WarehouseLocation parent = resolveParent(warehouseId, req.parentZoneId(), "RACK");
        WarehouseLocation rack = new WarehouseLocation();
        rack.setCompanyId(wh.getCompanyId());
        rack.setWarehouse(wh);
        rack.setParent(parent);
        rack.setCode(req.code().toUpperCase());
        rack.setName(req.name() == null || req.name().isBlank() ? req.code().toUpperCase() : req.name());
        rack.setLocationType("RACK");
        rack.setSortOrder(nextSortOrder(parent.getId()));
        rack.setNotes(req.notes());
        locations.save(rack);

        int shelfCount = req.shelfCount() != null ? req.shelfCount() : DEFAULT_SHELVES_PER_RACK;
        if (shelfCount < 1 || shelfCount > 50) {
            throw new ApiExceptions.ValidationException("shelfCount must be between 1 and 50");
        }
        String rackCode = rack.getCode();
        var shelves = new java.util.ArrayList<WarehouseLocation>(shelfCount);
        for (int i = 1; i <= shelfCount; i++) {
            WarehouseLocation shelf = new WarehouseLocation();
            shelf.setCompanyId(wh.getCompanyId());
            shelf.setWarehouse(wh);
            shelf.setParent(rack);
            shelf.setCode(rackCode + "-S" + (i < 10 ? "0" + i : i));
            shelf.setName(rack.getName() + " / Shelf " + (i < 10 ? "0" + i : i));
            shelf.setLocationType("SHELF");
            shelf.setSortOrder(i * 10);
            if (req.defaultShelfCapacity() != null) shelf.setCapacityQty(req.defaultShelfCapacity());
            shelf.setCapacityUnit("PAIR");
            locations.save(shelf);
            // seed the standard packaging consumption rules (owner-configurable per shelf)
            for (String[] r : new String[][]{{"BOX", "1.50"}, {"WITHOUT_BOX", "1.00"}, {"DEFAULT", "1.00"}}) {
                LocationCapacityRule rule = new LocationCapacityRule();
                rule.setLocation(shelf);
                rule.setPackaging(r[0]);
                rule.setUnitsPerItem(new BigDecimal(r[1]));
                capacityRules.save(rule);
            }
            shelves.add(shelf);
        }
        audit.record("RACK_CREATED", "WAREHOUSE_LOCATION", rack.getId(),
                Map.of("code", rackCode, "shelves", shelfCount, "warehouse", wh.getCode()));
        return shelves;
    }

    /**
     * Update shelf capacity/status. Ordinary users cannot exceed capacity by
     * editing (reducing capacity below current occupancy is rejected unless
     * the caller holds LOCATION_CAPACITY_OVERRIDE and passes a reason —
     * always audited).
     */
    @Transactional
    public WarehouseLocation updateShelfCapacity(UUID shelfId, ShelfCapacityRequest req, Long version) {
        WarehouseLocation shelf = get(shelfId);
        if (!"SHELF".equals(shelf.getLocationType()) && !"BIN".equals(shelf.getLocationType())) {
            throw new ApiExceptions.ValidationException("Capacity applies to shelves/bins only");
        }
        if (version != null && version != shelf.getVersion()) {
            throw new ApiExceptions.ConflictException("Concurrent modification — reload and retry");
        }
        BigDecimal oldCapacity = shelf.getCapacityQty();
        if (req.capacityQty() != null) {
            if (req.capacityQty().signum() <= 0) {
                throw new ApiExceptions.ValidationException("capacityQty must be positive");
            }
            BigDecimal occupied = occupiedUnits(shelf.getId());
            boolean belowOccupancy = req.capacityQty().compareTo(occupied) < 0;
            if (belowOccupancy) {
                if (req.overrideReason() == null || req.overrideReason().isBlank()) {
                    throw new ApiExceptions.ValidationException(
                            "New capacity (" + req.capacityQty() + ") is below current occupancy (" + occupied
                                    + "). Provide overrideReason or free the shelf first.");
                }
                SecurityUtils.requirePermission(Permissions.LOCATION_CAPACITY_OVERRIDE);
            }
            shelf.setCapacityQty(req.capacityQty());
        }
        if (req.capacityUnit() != null) shelf.setCapacityUnit(req.capacityUnit());
        if (req.status() != null) {
            if (!List.of("ACTIVE", "BLOCKED", "MAINTENANCE").contains(req.status())) {
                throw new ApiExceptions.ValidationException("status must be ACTIVE, BLOCKED or MAINTENANCE");
            }
            shelf.setStatus(req.status());
        }
        if (req.notes() != null) shelf.setNotes(req.notes());
        shelf.setUpdatedAt(OffsetDateTime.now());
        locations.save(shelf);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("code", shelf.getCode());
        details.put("oldCapacity", oldCapacity);
        details.put("newCapacity", shelf.getCapacityQty());
        if (req.overrideReason() != null) details.put("overrideReason", req.overrideReason());
        audit.record("SHELF_CAPACITY_UPDATED", "WAREHOUSE_LOCATION", shelf.getId(), details);
        return shelf;
    }

    // ------------------------------------------------------------- capacity

    /** Occupied pair-equivalents = Σ(on-hand × units-per-item(packaging)). */
    @Transactional(readOnly = true)
    public BigDecimal occupiedUnits(UUID locationId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT COALESCE(v.packaging, 'DEFAULT') AS packaging, SUM(b.on_hand_qty) AS qty
                FROM stock_balances b
                JOIN product_variants v ON v.id = b.variant_id
                WHERE b.location_id = ?
                GROUP BY COALESCE(v.packaging, 'DEFAULT')
                """, locationId);
        Map<String, BigDecimal> byPackaging = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            byPackaging.put((String) r.get("packaging"), (BigDecimal) r.get("qty"));
        }
        return CapacityCalculator.consumedUnits(byPackaging, capacityRules.findByLocation(locationId));
    }

    @Transactional(readOnly = true)
    public CapacityView capacity(UUID locationId) {
        WarehouseLocation l = get(locationId);
        BigDecimal occupied = occupiedUnits(locationId);
        BigDecimal capacity = l.getCapacityQty();
        var rules = capacityRules.findByLocation(locationId).stream()
                .<Map<String, Object>>map(r -> Map.of(
                        "packaging", r.getPackaging(),
                        "unitsPerItem", r.getUnitsPerItem()))
                .toList();
        return new CapacityView(l.getId().toString(), l.getCode(), l.getName(), capacity, l.getCapacityUnit(),
                occupied, capacity == null ? null : capacity.subtract(occupied), rules);
    }

    // ------------------------------------------------------------- helpers

    private WarehouseLocation resolveParent(UUID warehouseId, String parentId, String childType) {
        if (parentId == null || parentId.isBlank()) {
            // default: warehouse root
            Warehouse wh = warehouses.findById(warehouseId)
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("Warehouse not found"));
            return locations.findByWarehouseAndCode(warehouseId, wh.getCode())
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("Warehouse root location missing"));
        }
        WarehouseLocation parent = get(parseUuid(parentId, "parentId"));
        if (!parent.getWarehouse().getId().equals(warehouseId)) {
            throw new ApiExceptions.ValidationException("Parent location belongs to a different warehouse");
        }
        // "R01-Sxx" style parenting: shelves hang off racks, racks off zones/root, zones off root
        boolean valid = switch (childType) {
            case "ZONE" -> "WAREHOUSE".equals(parent.getLocationType());
            case "RACK" -> List.of("WAREHOUSE", "ZONE").contains(parent.getLocationType());
            case "SHELF" -> "RACK".equals(parent.getLocationType()) || "ZONE".equals(parent.getLocationType());
            case "BIN" -> List.of("SHELF", "RACK").contains(parent.getLocationType());
            default -> false;
        };
        if (!valid) {
            throw new ApiExceptions.ValidationException(
                    childType + " cannot be placed under " + parent.getLocationType());
        }
        return parent;
    }

    private int nextSortOrder(UUID parentId) {
        return locations.findByParentIdOrderBySortOrderAscCodeAsc(parentId).stream()
                .mapToInt(WarehouseLocation::getSortOrder).max().orElse(0) + 10;
    }

    static UUID parseUuid(String value, String field) {
        if (value == null || value.isBlank()) throw new ApiExceptions.ValidationException(field + " is required");
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new ApiExceptions.ValidationException(field + " must be a UUID");
        }
    }
}
