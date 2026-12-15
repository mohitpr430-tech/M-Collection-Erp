package com.mcollection.erp.inventory;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.warehouse.LocationService;
import com.mcollection.erp.warehouse.LocationCapacityRule;
import com.mcollection.erp.warehouse.LocationCapacityRuleRepository;
import com.mcollection.erp.warehouse.CapacityCalculator;
import com.mcollection.erp.warehouse.WarehouseLocation;
import com.mcollection.erp.warehouse.WarehouseLocationRepository;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stock posting engine — the ONLY writer of stock_balances and stock_ledger.
 *
 * Every operation runs in ONE database transaction that:
 *   1. locks the affected balance rows in deterministic order (deadlock-free),
 *      and locks the destination location row when capacity applies,
 *   2. validates (no negative stock, no reserved stock leaving, capacity),
 *   3. applies an atomic upsert on the balance projection,
 *   4. appends immutable stock_ledger entries,
 *   5. writes the inventory_movements document + audit record.
 *
 * Capacity occupancy counts ALL stock statuses (damaged boxes still take
 * space) and is computed in pair-equivalents via packaging rules; concurrent
 * fills of the same shelf are serialized by the location row lock.
 */
@Service
public class StockPostingService {

    public static final String SELLABLE = "SELLABLE";
    public static final String DAMAGED = "DAMAGED";
    public static final String QUARANTINED = "QUARANTINED";
    public static final String BLOCKED = "BLOCKED";

    private final JdbcTemplate jdbc;
    private final StockLedgerEntryRepository ledger;
    private final InventoryMovementRepository movements;
    private final ProductVariantRepository variants;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final LocationService locationService;
    private final WarehouseLocationRepository locations;
    private final LocationCapacityRuleRepository capacityRules;
    private final AuditService audit;

    public StockPostingService(JdbcTemplate jdbc, StockLedgerEntryRepository ledger,
                               InventoryMovementRepository movements, ProductVariantRepository variants,
                               CompanyRepository companies, DocNumberService docNumbers,
                               LocationService locationService, WarehouseLocationRepository locations,
                               LocationCapacityRuleRepository capacityRules, AuditService audit) {
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.movements = movements;
        this.variants = variants;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.locationService = locationService;
        this.locations = locations;
        this.capacityRules = capacityRules;
        this.audit = audit;
    }

    private record Context(UUID companyId, UUID userId, String correlationId) {}

    private record Spec(UUID warehouseId, UUID fromLocationId, UUID toLocationId, UUID variantId,
                        String stockStatus, BigDecimal quantity, String movementType,
                        String referenceNo, String reason, String docType) {}

    // ------------------------------------------------------------- operations

    /** Add stock at a location (opening, receipt, return-to-stock, quarantine release via status change). */
    @Transactional
    public InventoryMovement postAdd(UUID warehouseId, UUID toLocationId, UUID variantId, String stockStatus,
                                     BigDecimal quantity, String movementType, String referenceNo,
                                     String reason, String capacityOverrideReason, UUID importJobId) {
        validateQuantity(quantity);
        Context ctx = context();
        Spec spec = new Spec(warehouseId, null, toLocationId, variantId, statusOrNull(stockStatus),
                quantity, movementType, referenceNo, reason, docTypeFor(movementType));

        ProductVariant v = requireVariant(variantId);
        ensureLocationInWarehouse(toLocationId, warehouseId);
        ensureActiveLocation(toLocationId);
        lockDestinationForCapacity(toLocationId);
        checkCapacity(toLocationId, v, quantity, capacityOverrideReason, movementType);

        lockBalanceRows(variantId, List.of(toLocationId), List.of(statusOrNull(stockStatus)));
        upsertOnHand(ctx.companyId(), warehouseId, toLocationId, variantId, spec.stockStatus, quantity);

        InventoryMovement doc = saveMovement(ctx, spec, importJobId);
        saveLedger(ctx, doc.getId(), spec, quantity);
        audit.record("STOCK_POSTED", "STOCK_MOVEMENT", doc.getId(),
                Map.of("movementNo", doc.getMovementNo(), "type", movementType,
                        "variantId", variantId.toString(), "qty", quantity, "to", toLocationId.toString()));
        return doc;
    }

    /** Remove stock from a location (issue, damage write-off, adjustment decrease). */
    @Transactional
    public InventoryMovement postRemove(UUID warehouseId, UUID fromLocationId, UUID variantId, String stockStatus,
                                        BigDecimal quantity, String movementType, String referenceNo, String reason) {
        validateQuantity(quantity);
        Context ctx = context();
        Spec spec = new Spec(warehouseId, fromLocationId, null, variantId, statusOrNull(stockStatus),
                quantity, movementType, referenceNo, reason, docTypeFor(movementType));

        ensureLocationInWarehouse(fromLocationId, warehouseId);
        lockBalanceRows(variantId, List.of(fromLocationId), List.of(spec.stockStatus));
        validateSufficient(variantId, fromLocationId, spec.stockStatus, quantity);

        InventoryMovement doc = saveMovement(ctx, spec, null);
        applyOnHandDelta(ctx.companyId(), warehouseId, fromLocationId, variantId, spec.stockStatus, quantity.negate());
        saveLedger(ctx, doc.getId(), spec, quantity.negate());
        audit.record("STOCK_POSTED", "STOCK_MOVEMENT", doc.getId(),
                Map.of("movementNo", doc.getMovementNo(), "type", movementType,
                        "variantId", variantId.toString(), "qty", quantity, "from", fromLocationId.toString()));
        return doc;
    }

    /** Move stock between two locations of the same warehouse (transfer). */
    @Transactional
    public InventoryMovement postTransfer(UUID warehouseId, UUID fromLocationId, UUID toLocationId,
                                          UUID variantId, String stockStatus, BigDecimal quantity,
                                          String referenceNo, String reason,
                                          String capacityOverrideReason) {
        validateQuantity(quantity);
        if (fromLocationId.equals(toLocationId)) {
            throw new ApiExceptions.ValidationException("Source and destination locations must differ");
        }
        Context ctx = context();
        Spec spec = new Spec(warehouseId, fromLocationId, toLocationId, variantId, statusOrNull(stockStatus),
                quantity, "INTERNAL_TRANSFER", referenceNo, reason, "MV");

        ProductVariant v = requireVariant(variantId);
        ensureLocationInWarehouse(fromLocationId, warehouseId);
        ensureLocationInWarehouse(toLocationId, warehouseId);
        ensureActiveLocation(fromLocationId);
        ensureActiveLocation(toLocationId);

        // lock both balance rows in deterministic (location id) order → no deadlocks
        UUID first = fromLocationId.compareTo(toLocationId) < 0 ? fromLocationId : toLocationId;
        UUID second = first.equals(fromLocationId) ? toLocationId : fromLocationId;
        lockBalanceRows(variantId, List.of(first, second), List.of(spec.stockStatus));
        validateSufficient(variantId, fromLocationId, spec.stockStatus, quantity);

        lockDestinationForCapacity(toLocationId);
        // capacity check AFTER deducting the leaving units from the source
        BigDecimal incoming = CapacityCalculator.unitsForItem(v.getPackaging(), capacityRules.findByLocation(toLocationId))
                .multiply(quantity);
        BigDecimal occupiedAfter = locationService.occupiedUnits(toLocationId);
        checkCapacityRaw(toLocationId, occupiedAfter, incoming, capacityOverrideReason);

        InventoryMovement doc = saveMovement(ctx, spec, null);
        applyOnHandDelta(ctx.companyId(), warehouseId, fromLocationId, variantId, spec.stockStatus, quantity.negate());
        applyOnHandDelta(ctx.companyId(), warehouseId, toLocationId, variantId, spec.stockStatus, quantity);
        saveLedger(ctx, doc.getId(), spec, quantity.negate());
        saveLedger(ctx, doc.getId(), spec, quantity);
        audit.record("STOCK_TRANSFERRED", "STOCK_MOVEMENT", doc.getId(),
                Map.of("movementNo", doc.getMovementNo(), "variantId", variantId.toString(),
                        "qty", quantity, "from", fromLocationId.toString(), "to", toLocationId.toString()));
        return doc;
    }

    /** Change stock status at one location (damage, quarantine, release, block). */
    @Transactional
    public InventoryMovement postStatusChange(UUID warehouseId, UUID locationId, UUID variantId,
                                              String fromStatus, String toStatus, BigDecimal quantity,
                                              String movementType, String referenceNo, String reason) {
        validateQuantity(quantity);
        List<String> statuses = List.of(SELLABLE, DAMAGED, QUARANTINED, BLOCKED);
        if (!statuses.contains(fromStatus) || !statuses.contains(toStatus) || fromStatus.equals(toStatus)) {
            throw new ApiExceptions.ValidationException("Invalid status change: " + fromStatus + " → " + toStatus);
        }
        Context ctx = context();
        Spec specOut = new Spec(warehouseId, locationId, null, variantId, fromStatus,
                quantity, movementType, referenceNo, reason, docTypeFor(movementType));
        ensureLocationInWarehouse(locationId, warehouseId);
        lockBalanceRows(variantId, List.of(locationId), List.of(fromStatus, toStatus));
        validateSufficient(variantId, locationId, fromStatus, quantity);

        InventoryMovement doc = saveMovement(ctx, specOut, null);
        applyOnHandDelta(ctx.companyId(), warehouseId, locationId, variantId, fromStatus, quantity.negate());
        applyOnHandDelta(ctx.companyId(), warehouseId, locationId, variantId, toStatus, quantity);
        // outflow leg (from_status) and inflow leg (to_status) — the inflow row must carry toStatus
        saveLedger(ctx, doc.getId(), specOut, quantity.negate());
        Spec specIn = new Spec(warehouseId, null, locationId, variantId, toStatus,
                quantity, movementType, referenceNo, reason, docTypeFor(movementType));
        saveLedger(ctx, doc.getId(), specIn, quantity);
        audit.record("STOCK_STATUS_CHANGED", "STOCK_MOVEMENT", doc.getId(),
                Map.of("movementNo", doc.getMovementNo(), "variantId", variantId.toString(),
                        "qty", quantity, "fromStatus", fromStatus, "toStatus", toStatus));
        return doc;
    }

    /**
     * Reservation: raises reserved_qty on the SELLABLE balance (availability
     * drops, on-hand unchanged). Chooses the given location or the one with
     * the most available stock. Serializes on the balance row; concurrent
     * reservations cannot over-allocate.
     */
    @Transactional
    public UUID locationForReservation(UUID warehouseId, UUID variantId, UUID preferredLocationId, BigDecimal quantity) {
        if (preferredLocationId != null) {
            ensureLocationInWarehouse(preferredLocationId, warehouseId);
            lockBalanceRows(variantId, List.of(preferredLocationId), List.of(SELLABLE));
            validateSufficient(variantId, preferredLocationId, SELLABLE, quantity);
            return preferredLocationId;
        }
        // auto-pick: location with the most available SELLABLE stock
        lockBalanceRows(variantId,
                jdbc.queryForList(
                        "SELECT location_id FROM stock_balances WHERE variant_id = ? AND stock_status = ? " +
                        "AND (on_hand_qty - reserved_qty) > 0", UUID.class, variantId, SELLABLE),
                List.of(SELLABLE));
        List<UUID> candidates = jdbc.queryForList(
                "SELECT location_id FROM stock_balances WHERE variant_id = ? AND stock_status = ? " +
                "AND warehouse_id = ? AND (on_hand_qty - reserved_qty) >= ? " +
                "ORDER BY (on_hand_qty - reserved_qty) DESC LIMIT 1", UUID.class,
                variantId, SELLABLE, warehouseId, quantity);
        if (candidates.isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "Not enough available stock in this warehouse to reserve " + quantity);
        }
        return candidates.get(0);
    }

    @Transactional
    public void adjustReserved(UUID companyId, UUID warehouseId, UUID locationId, UUID variantId,
                               BigDecimal delta, String auditAction, UUID reservationId) {
        lockBalanceRows(variantId, List.of(locationId), List.of(SELLABLE));
        if (delta.signum() > 0) {
            validateSufficient(variantId, locationId, SELLABLE, delta);
        } else {
            BigDecimal reserved = currentReserved(variantId, locationId);
            if (reserved.add(delta).signum() < 0) {
                throw new ApiExceptions.ValidationException("Reserved quantity cannot go negative");
            }
        }
        jdbc.update("""
                UPDATE stock_balances SET reserved_qty = reserved_qty + ?, version = version + 1, updated_at = now()
                WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                """, delta, variantId, locationId, SELLABLE);
        audit.record(auditAction, "INVENTORY_RESERVATION", reservationId,
                Map.of("variantId", variantId.toString(), "locationId", locationId.toString(),
                        "reservedDelta", delta));
    }

    /** Reverse a posted movement with compensating ledger rows (never edits history). */
    @Transactional
    public InventoryMovement reverse(UUID movementId, String reason) {
        InventoryMovement original = movements.findById(movementId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Movement not found"));
        if (original.getStatus().equals("REVERSED")) {
            throw new ApiExceptions.ValidationException("Movement has already been reversed");
        }
        List<Object[]> entries = jdbc.query("""
                        SELECT id, variant_id, warehouse_id, from_location_id, to_location_id,
                               stock_status, quantity_delta
                        FROM stock_ledger WHERE movement_id = ? ORDER BY id
                        """, (rs, i) -> new Object[] {
                        UUID.fromString(rs.getString("variant_id")),
                        UUID.fromString(rs.getString("warehouse_id")),
                        rs.getString("from_location_id") == null ? null : UUID.fromString(rs.getString("from_location_id")),
                        rs.getString("to_location_id") == null ? null : UUID.fromString(rs.getString("to_location_id")),
                        rs.getString("stock_status"),
                        rs.getBigDecimal("quantity_delta")
                }, movementId);
        if (entries.isEmpty()) throw new ApiExceptions.NotFoundException("No ledger entries for movement");

        Context ctx = context();
        InventoryMovement reversalDoc = new InventoryMovement();
        reversalDoc.setCompanyId(original.getCompanyId());
        reversalDoc.setMovementNo(docNumbers.next("MV"));
        reversalDoc.setMovementType("REVERSAL");
        reversalDoc.setStatus("POSTED");
        reversalDoc.setWarehouseId(original.getWarehouseId());
        reversalDoc.setVariantId(original.getVariantId());
        reversalDoc.setQuantity(original.getQuantity());
        reversalDoc.setReason(reason != null ? reason : "Reversal of " + original.getMovementNo());
        reversalDoc.setReferenceNo(original.getMovementNo());
        reversalDoc.setReversalOf(original.getId());
        reversalDoc.setPostedBy(ctx.userId());
        reversalDoc.setCorrelationId(ctx.correlationId());
        movements.save(reversalDoc);

        for (Object[] e : entries) {
            UUID variantId = (UUID) e[0];
            UUID warehouseId = (UUID) e[1];
            UUID fromLoc = (UUID) e[2];
            UUID toLoc = (UUID) e[3];
            String status = (String) e[4];
            BigDecimal delta = (BigDecimal) e[5];
            // opposite delta; must not push balances negative (e.g. reversing an add after later removals)
            if (toLoc != null) {
                lockBalanceRows(variantId, List.of(toLoc), List.of(status));
                validateSufficient(variantId, toLoc, status, delta);
            }
            if (fromLoc != null) {
                lockBalanceRows(variantId, List.of(fromLoc), List.of(status));
            }
            applyReversalDelta(ctx.companyId(), warehouseId, fromLoc, toLoc, variantId, status, delta);
            StockLedgerEntry le = new StockLedgerEntry();
            le.setCompanyId(ctx.companyId());
            le.setMovementId(reversalDoc.getId());
            le.setVariantId(variantId);
            le.setWarehouseId(warehouseId);
            le.setFromLocationId(toLoc);
            le.setToLocationId(fromLoc);
            le.setStockStatus(status);
            le.setQuantityDelta(delta.negate());
            le.setMovementType("REVERSAL");
            le.setReferenceNo(reversalDoc.getMovementNo());
            le.setReason(reversalDoc.getReason());
            le.setUserId(ctx.userId());
            le.setCorrelationId(ctx.correlationId());
            ledger.save(le);
        }
        original.setStatus("REVERSED");
        original.setUpdatedAt(OffsetDateTime.now());
        movements.save(original);
        audit.record("MOVEMENT_REVERSED", "STOCK_MOVEMENT", reversalDoc.getId(),
                Map.of("reversed", original.getMovementNo(), "movementNo", reversalDoc.getMovementNo(),
                        "reason", reason == null ? "" : reason));
        return reversalDoc;
    }

    // ------------------------------------------------------------- primitives

    private void lockBalanceRows(UUID variantId, List<UUID> locationIds, List<String> statuses) {
        if (locationIds.isEmpty() || statuses.isEmpty()) return;
        String inLoc = placeholders(locationIds.size());
        String inSt = placeholders(statuses.size());
        Object[] args = new Object[1 + locationIds.size() + statuses.size()];
        args[0] = variantId;
        int i = 1;
        for (UUID id : locationIds) args[i++] = id;
        for (String s : statuses) args[i++] = s;
        // deterministic order prevents deadlocks between concurrent multi-row postings
        jdbc.queryForList("SELECT id FROM stock_balances WHERE variant_id = ? AND location_id IN (" + inLoc +
                ") AND stock_status IN (" + inSt + ") ORDER BY location_id, stock_status FOR UPDATE", args);
    }

    private void applyOnHandDelta(UUID companyId, UUID warehouseId, UUID locationId, UUID variantId,
                                  String status, BigDecimal delta) {
        upsertOnHand(companyId, warehouseId, locationId, variantId, status, delta);
    }

    /**
     * Opposite of one ledger entry: a (+d, F→T) entry reverses to −d at T; a
     * (−d, F→T) entry reverses to +d at F. Used only by reverse().
     */
    private void applyReversalDelta(UUID companyId, UUID warehouseId, UUID entryFrom, UUID entryTo,
                                    UUID variantId, String status, BigDecimal originalDelta) {
        BigDecimal negated = originalDelta.negate();
        UUID target = negated.signum() < 0 ? entryTo : entryFrom;
        if (target == null) {
            throw new IllegalStateException("Reversal delta without target location");
        }
        upsertOnHand(companyId, warehouseId, target, variantId, status, negated);
    }

    /** Atomic apply of a signed delta; falls back INSERT→UPDATE when the row races into existence. */
    private void upsertOnHand(UUID companyId, UUID warehouseId, UUID locationId, UUID variantId,
                              String status, BigDecimal delta) {
        int updated = jdbc.update("""
                UPDATE stock_balances SET on_hand_qty = on_hand_qty + ?, version = version + 1, updated_at = now()
                WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                """, delta, variantId, locationId, status);
        if (updated == 0) {
            try {
                jdbc.update("""
                        INSERT INTO stock_balances (company_id, warehouse_id, location_id, variant_id, stock_status, on_hand_qty, reserved_qty)
                        VALUES (?, ?, ?, ?, ?, ?, 0)
                        """, companyId, warehouseId, locationId, variantId, status, delta);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // concurrent first posting created the row — apply the delta on it
                updated = jdbc.update("""
                        UPDATE stock_balances SET on_hand_qty = on_hand_qty + ?, version = version + 1, updated_at = now()
                        WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                        """, delta, variantId, locationId, status);
                if (updated == 0) {
                    throw new ApiExceptions.ValidationException(
                            "Concurrent stock posting conflict — retry the operation");
                }
            }
        }
    }

    private void validateSufficient(UUID variantId, UUID locationId, String status, BigDecimal quantity) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT on_hand_qty, reserved_qty FROM stock_balances
                WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                """, variantId, locationId, status);
        BigDecimal onHand = (BigDecimal) row.get("on_hand_qty");
        BigDecimal reserved = (BigDecimal) row.get("reserved_qty");
        if (onHand.subtract(quantity).signum() < 0
                || (SELLABLE.equals(status) && onHand.subtract(quantity).subtract(reserved).signum() < 0)) {
            throw new ApiExceptions.ValidationException(
                    "Insufficient " + status + " stock: requested " + quantity +
                    ", available " + onHand.subtract(reserved));
        }
    }

    private BigDecimal currentReserved(UUID variantId, UUID locationId) {
        BigDecimal r = jdbc.queryForObject(
                "SELECT reserved_qty FROM stock_balances WHERE variant_id = ? AND location_id = ? AND stock_status = ?",
                BigDecimal.class, variantId, locationId, SELLABLE);
        return r == null ? BigDecimal.ZERO : r;
    }

    private void lockDestinationForCapacity(UUID locationId) {
        WarehouseLocation loc = locations.findById(locationId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Location not found"));
        if (("SHELF".equals(loc.getLocationType()) || "BIN".equals(loc.getLocationType()))
                && loc.getCapacityQty() != null) {
            // serialize all capacity-checked postings into the same shelf
            jdbc.queryForList("SELECT id FROM warehouse_locations WHERE id = ? FOR UPDATE", locationId);
        }
    }

    private void checkCapacity(UUID locationId, ProductVariant v, BigDecimal quantity,
                               String overrideReason, String movementType) {
        List<LocationCapacityRule> rules = capacityRules.findByLocation(locationId);
        BigDecimal leaving = CapacityCalculator.unitsForItem(v.getPackaging(), rules).multiply(quantity);
        checkCapacityRaw(locationId, locationService.occupiedUnits(locationId), leaving, overrideReason);
    }

    private void checkCapacityRaw(UUID locationId, BigDecimal occupied, BigDecimal incomingUnits, String overrideReason) {
        WarehouseLocation loc = locations.findById(locationId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Location not found"));
        if (loc.getCapacityQty() == null
                || (!"SHELF".equals(loc.getLocationType()) && !"BIN".equals(loc.getLocationType()))) return;
        BigDecimal after = occupied.add(incomingUnits);
        if (after.compareTo(loc.getCapacityQty()) <= 0) return;
        if (overrideReason == null || overrideReason.isBlank()) {
            throw new ApiExceptions.ValidationException(
                    "Shelf " + loc.getCode() + " capacity exceeded: " + occupied + " occupied + " + incomingUnits +
                    " incoming > " + loc.getCapacityQty() + " pair-equivalents. Free space or provide a capacity override reason.");
        }
        SecurityUtils.requirePermission(Permissions.LOCATION_CAPACITY_OVERRIDE);
        audit.record("CAPACITY_OVERRIDE", "WAREHOUSE_LOCATION", locationId,
                Map.of("code", loc.getCode(), "occupied", occupied, "incoming", incomingUnits,
                        "capacity", loc.getCapacityQty(), "reason", overrideReason));
    }

    private InventoryMovement saveMovement(Context ctx, Spec spec, UUID importJobId) {
        InventoryMovement doc = new InventoryMovement();
        doc.setCompanyId(ctx.companyId());
        doc.setMovementNo(docNumbers.next(spec.docType()));
        doc.setMovementType(spec.movementType());
        doc.setStatus("POSTED");
        doc.setWarehouseId(spec.warehouseId());
        doc.setFromLocationId(spec.fromLocationId());
        doc.setToLocationId(spec.toLocationId());
        doc.setVariantId(spec.variantId());
        doc.setStockStatus(spec.stockStatus());
        doc.setQuantity(spec.quantity());
        doc.setReason(spec.reason());
        doc.setReferenceNo(spec.referenceNo());
        doc.setImportJobId(importJobId);
        doc.setPostedBy(ctx.userId());
        doc.setCorrelationId(ctx.correlationId());
        return movements.save(doc);
    }

    private void saveLedger(Context ctx, UUID movementId, Spec spec, BigDecimal signedDelta) {
        StockLedgerEntry le = new StockLedgerEntry();
        le.setCompanyId(ctx.companyId());
        le.setMovementId(movementId);
        le.setVariantId(spec.variantId());
        le.setWarehouseId(spec.warehouseId());
        le.setFromLocationId(spec.fromLocationId());
        le.setToLocationId(spec.toLocationId());
        le.setStockStatus(spec.stockStatus());
        le.setQuantityDelta(signedDelta);
        le.setMovementType(spec.movementType());
        le.setReferenceNo(spec.referenceNo());
        le.setReason(spec.reason());
        le.setUserId(ctx.userId());
        le.setCorrelationId(ctx.correlationId());
        ledger.save(le);
    }

    // ------------------------------------------------------------- helpers

    private Context context() {
        var p = SecurityUtils.requireUser();
        return new Context(companyOf(p.companyId()), p.userId(), MDC.get("correlationId"));
    }

    private UUID companyOf(UUID principalCompany) {
        return principalCompany != null ? principalCompany : companies.requirePrimary().getId();
    }

    private ProductVariant requireVariant(UUID variantId) {
        return variants.findById(variantId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
    }

    private void ensureLocationInWarehouse(UUID locationId, UUID warehouseId) {
        WarehouseLocation loc = locations.findById(locationId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Location not found"));
        if (!loc.getWarehouse().getId().equals(warehouseId)) {
            throw new ApiExceptions.ValidationException("Location does not belong to this warehouse");
        }
    }

    private void ensureActiveLocation(UUID locationId) {
        WarehouseLocation loc = locations.findById(locationId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Location not found"));
        if (!"ACTIVE".equals(loc.getStatus())) {
            throw new ApiExceptions.ValidationException("Location " + loc.getCode() + " is " + loc.getStatus() + " and cannot receive/post stock");
        }
    }

    private void validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Quantity must be positive");
        }
        if (quantity.stripTrailingZeros().scale() > 2) {
            throw new ApiExceptions.ValidationException("Quantity supports at most 2 decimal places");
        }
    }

    private String statusOrNull(String status) {
        if (status == null || status.isBlank()) return SELLABLE;
        if (!List.of(SELLABLE, DAMAGED, QUARANTINED, BLOCKED).contains(status)) {
            throw new ApiExceptions.ValidationException("stockStatus must be SELLABLE, DAMAGED, QUARANTINED or BLOCKED");
        }
        return status;
    }

    private static String docTypeFor(String movementType) {
        return "OPENING_STOCK".equals(movementType) ? "OS" : "MV";
    }

    private static String placeholders(int n) {
        return String.join(",", java.util.Collections.nCopies(n, "?"));
    }
}
