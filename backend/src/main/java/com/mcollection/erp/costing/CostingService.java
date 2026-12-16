package com.mcollection.erp.costing;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Perpetual moving weighted-average costing engine.
 *
 * All mutating methods run with MANDATORY propagation: they execute inside the
 * caller's transaction (GRN post, landed-cost post, return post) so that stock,
 * valuation and document state commit atomically. The cost balance row is
 * locked (FOR UPDATE) to serialize concurrent WAC updates for the same variant.
 */
@Service
public class CostingService {

    public static final String EV_GRN_POST = "GRN_POST";
    public static final String EV_LAND_COST = "LAND_COST";
    public static final String EV_RETURN = "PURCHASE_RETURN";
    public static final String EV_COST_ADJ = "COST_ADJ";
    public static final String EV_SALE = "SALE_ISSUE";
    public static final String EV_RESTOCK = "SALE_RESTOCK";

    private final CompanyRepository companies;
    private final VariantCostBalanceRepository balances;
    private final InventoryCostLayerRepository layers;
    private final VariantCostHistoryRepository history;
    private final VariantOriginStockRepository originStock;
    private final JdbcTemplate jdbc;

    public CostingService(CompanyRepository companies, VariantCostBalanceRepository balances,
                          InventoryCostLayerRepository layers, VariantCostHistoryRepository history,
                          VariantOriginStockRepository originStock, JdbcTemplate jdbc) {
        this.companies = companies;
        this.balances = balances;
        this.layers = layers;
        this.history = history;
        this.originStock = originStock;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ mutations

    /**
     * Apply an accepted-goods receipt to the variant WAC:
     *   newAvg = ((qtyBefore × avgBefore) + (qtyIn × unitCost)) / (qtyBefore + qtyIn)
     * Writes the cost layer (preserved batch cost), the immutable history row and
     * the origin-wise quantity.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyGrnReceipt(UUID variantId, BigDecimal acceptedQty, BigDecimal unitCost,
                                UUID grnId, UUID grnLineId, String origin, String grnNumber) {
        if (acceptedQty == null || acceptedQty.signum() <= 0) {
            throw new ApiExceptions.ValidationException("acceptedQty must be positive");
        }
        if (unitCost == null || unitCost.signum() < 0) {
            throw new ApiExceptions.ValidationException("unit cost cannot be negative");
        }
        UUID companyId = companies.requirePrimary().getId();
        VariantCostBalance b = lockOrCreate(variantId, companyId);

        BigDecimal qtyBefore = b.getQtyOnHand();
        BigDecimal costBefore = b.getAvgCost();
        BigDecimal valueBefore = b.getTotalValue();

        BigDecimal avgAfter = WacMath.newAverage(qtyBefore, costBefore, acceptedQty, unitCost);
        BigDecimal qtyAfter = qtyBefore.add(acceptedQty);
        BigDecimal valueAfter = WacMath.value(qtyAfter, avgAfter);

        b.setQtyOnHand(qtyAfter);
        b.setAvgCost(avgAfter);
        b.setTotalValue(valueAfter);
        balances.save(b);

        InventoryCostLayer layer = new InventoryCostLayer();
        layer.setCompanyId(companyId);
        layer.setVariantId(variantId);
        layer.setGrnId(grnId);
        layer.setGrnLineId(grnLineId);
        layer.setOrigin(origin);
        layer.setUnitCost(unitCost.setScale(6, java.math.RoundingMode.HALF_UP));
        layer.setQty(acceptedQty);
        layer.setQtyRemaining(acceptedQty);
        layers.save(layer);

        recordHistory(companyId, variantId, EV_GRN_POST, grnId, grnNumber,
                qtyBefore, qtyAfter, costBefore, avgAfter, valueBefore, valueAfter,
                valueAfter.subtract(valueBefore));
        bumpOrigin(variantId, companyId, origin, acceptedQty, BigDecimal.ZERO);
    }

    /** Value-only WAC adjustment (landed cost charge spread over stock on hand). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyValueAdjustment(UUID variantId, BigDecimal valueDelta, UUID chargeId,
                                     String chargeNo, String reason) {
        UUID companyId = companies.requirePrimary().getId();
        VariantCostBalance b = balances.findByVariantId(variantId)
                .orElseThrow(() -> new ApiExceptions.ValidationException(
                        "Variant has never been received — no cost balance to adjust"));
        b = balances.lockByVariant(variantId).orElseThrow();
        if (b.getQtyOnHand().signum() <= 0) {
            throw new ApiExceptions.ValidationException(
                    "Variant " + variantId + " has no stock on hand to absorb the landed cost (" +
                    reason + "). The charge stays recorded on " + chargeNo + " for manual review.");
        }
        BigDecimal qtyBefore = b.getQtyOnHand();
        BigDecimal costBefore = b.getAvgCost();
        BigDecimal valueBefore = b.getTotalValue();

        BigDecimal avgAfter = WacMath.averageAfterValueDelta(qtyBefore, costBefore, valueDelta);
        BigDecimal valueAfter = WacMath.value(qtyBefore, avgAfter);

        b.setAvgCost(avgAfter);
        b.setTotalValue(valueAfter);
        balances.save(b);

        recordHistory(companyId, variantId, EV_LAND_COST, chargeId, chargeNo,
                qtyBefore, qtyBefore, costBefore, avgAfter, valueBefore, valueAfter, valueDelta);
    }

    /**
     * Reverse valuation for a purchase return at the CURRENT average cost
     * (approved policy — see WEIGHTED_AVERAGE_COSTING.md). Also reduces the
     * originating GRN lines' layer quantities (FIFO by received date) for
     * traceability without ever rewriting the batch unit cost.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal applyReturn(UUID variantId, BigDecimal returnQty, UUID returnId,
                                  String returnNo, List<UUID> originatingGrnLineIds) {
        UUID companyId = companies.requirePrimary().getId();
        VariantCostBalance b = balances.findByVariantId(variantId)
                .orElseThrow(() -> new ApiExceptions.ValidationException(
                        "Variant has no cost balance — nothing was ever received"));
        b = balances.lockByVariant(variantId).orElseThrow();
        if (b.getQtyOnHand().subtract(returnQty).signum() < 0) {
            throw new ApiExceptions.ValidationException(
                    "Cost balance would go negative: on hand " + b.getQtyOnHand() + ", returning " + returnQty);
        }
        BigDecimal qtyBefore = b.getQtyOnHand();
        BigDecimal costBefore = b.getAvgCost();
        BigDecimal valueBefore = b.getTotalValue();

        BigDecimal valueDelta = WacMath.value(returnQty, costBefore).negate();
        BigDecimal qtyAfter = qtyBefore.subtract(returnQty);
        BigDecimal valueAfter = qtyAfter.signum() == 0 ? BigDecimal.ZERO : valueBefore.add(valueDelta);
        BigDecimal costAfter = qtyAfter.signum() == 0 ? costBefore : avgOf(qtyAfter, valueAfter);
        b.setQtyOnHand(qtyAfter);
        b.setAvgCost(costAfter);
        b.setTotalValue(valueAfter.signum() < 0 ? BigDecimal.ZERO : valueAfter);
        balances.save(b);

        reduceLayers(originatingGrnLineIds, returnQty);

        recordHistory(companyId, variantId, EV_RETURN, returnId, returnNo,
                qtyBefore, qtyAfter, costBefore, costAfter, valueBefore, valueAfter, valueDelta);
        return costBefore; // the reversal rate, used for the credit note reference
    }

    /** Decrement origin-wise returned quantity for a return. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bumpOriginReturned(UUID variantId, String origin, BigDecimal qty) {
        UUID companyId = companies.requirePrimary().getId();
        bumpOrigin(variantId, companyId, origin, BigDecimal.ZERO, qty);
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public Map<String, Object> variantCost(UUID variantId) {
        Optional<VariantCostBalance> b = balances.findByVariantId(variantId);
        List<Map<String, Object>> origins = jdbc.queryForList("""
                SELECT origin, qty_received, qty_returned, updated_at FROM variant_origin_stock
                WHERE variant_id = ? ORDER BY origin
                """, variantId);
        List<Map<String, Object>> openLayers = jdbc.queryForList("""
                SELECT id::text, grn_id::text, unit_cost, qty, qty_remaining, status, received_at
                FROM inventory_cost_layers WHERE variant_id = ? ORDER BY received_at DESC LIMIT 20
                """, variantId);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("variantId", variantId.toString());
        out.put("qtyOnHand", b.map(VariantCostBalance::getQtyOnHand).orElse(BigDecimal.ZERO));
        out.put("avgCost", b.map(VariantCostBalance::getAvgCost).orElse(BigDecimal.ZERO));
        out.put("totalValue", b.map(VariantCostBalance::getTotalValue).orElse(BigDecimal.ZERO));
        out.put("updatedAt", b.map(VariantCostBalance::getUpdatedAt).orElse(null));
        out.put("originSplit", origins);
        out.put("layers", openLayers);
        return out;
    }

    @Transactional(readOnly = true)
    public Page<VariantCostHistory> history(UUID variantId, int page, int size) {
        return history.findByVariantIdOrderByOccurredAtDesc(variantId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> valuation() {
        return jdbc.queryForList("""
                SELECT vcb.variant_id::text, p.name AS product_name, pv.sku,
                       vcb.qty_on_hand, vcb.avg_cost, vcb.total_value, vcb.updated_at
                FROM variant_cost_balances vcb
                JOIN product_variants pv ON pv.id = vcb.variant_id
                JOIN products p ON p.id = pv.product_id
                WHERE vcb.qty_on_hand > 0
                ORDER BY vcb.total_value DESC
                LIMIT 500
                """);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> valuationSummary() {
        Map<String, Object> m = jdbc.queryForMap("""
                SELECT COALESCE(SUM(total_value), 0) AS total_value,
                       COUNT(*) FILTER (WHERE qty_on_hand > 0) AS variants_with_stock
                FROM variant_cost_balances
                """);
        m.put("currency", "INR");
        return m;
    }

    // -------------------------------------------------------------- internals

    private VariantCostBalance lockOrCreate(UUID variantId, UUID companyId) {
        Optional<VariantCostBalance> existing = balances.findByVariantId(variantId);
        if (existing.isEmpty()) {
            // first receipt: insert-or-ignore then lock (concurrent first receipts serialize)
            jdbc.update("""
                    INSERT INTO variant_cost_balances (company_id, variant_id, qty_on_hand, avg_cost, total_value)
                    VALUES (?, ?, 0, 0, 0) ON CONFLICT (variant_id) DO NOTHING
                    """, companyId, variantId);
        }
        return balances.lockByVariant(variantId).orElseThrow();
    }

    private void recordHistory(UUID companyId, UUID variantId, String eventType, UUID eventId,
                               String eventNo, BigDecimal qtyBefore, BigDecimal qtyAfter,
                               BigDecimal costBefore, BigDecimal costAfter,
                               BigDecimal valueBefore, BigDecimal valueAfter, BigDecimal valueDelta) {
        VariantCostHistory h = new VariantCostHistory();
        h.setCompanyId(companyId);
        h.setVariantId(variantId);
        h.setEventType(eventType);
        h.setEventId(eventId);
        h.setEventNo(eventNo);
        h.setQtyBefore(qtyBefore);
        h.setQtyAfter(qtyAfter);
        h.setCostBefore(costBefore);
        h.setCostAfter(costAfter);
        h.setValueBefore(valueBefore);
        h.setValueAfter(valueAfter);
        h.setValueDelta(valueDelta);
        var actor = SecurityUtils.currentUser();
        h.setActorId(actor == null ? null : actor.userId());
        history.save(h);
    }

    private void bumpOrigin(UUID variantId, UUID companyId, String origin,
                            BigDecimal receivedDelta, BigDecimal returnedDelta) {
        String o = origin == null ? "OTHER" : origin;
        jdbc.update("""
                INSERT INTO variant_origin_stock (company_id, variant_id, origin, qty_received, qty_returned)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (variant_id, origin) DO UPDATE
                SET qty_received = variant_origin_stock.qty_received + EXCLUDED.qty_received,
                    qty_returned = variant_origin_stock.qty_returned + EXCLUDED.qty_returned,
                    updated_at = now()
                """, companyId, variantId, o, receivedDelta, returnedDelta);
    }

    /**
     * Phase 7: return sale quantity to the valuation projection at the CURRENT
     * weighted-average cost (avg unchanged). Used by POS returns and sale
     * cancellations; qty × rate is the inventory restock and COGS reversal.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal restockForReturn(UUID variantId, BigDecimal qty, UUID sourceId, String sourceRef) {
        UUID companyId = companies.requirePrimary().getId();
        var withoutLock = balances.findByVariantId(variantId);
        if (withoutLock.isEmpty()) {
            org.slf4j.LoggerFactory.getLogger(CostingService.class).warn(
                    "restockForReturn: variant {} has no cost balance — restock valued at 0", variantId);
            return BigDecimal.ZERO;
        }
        VariantCostBalance b = balances.lockByVariant(variantId).orElseThrow();
        BigDecimal qtyBefore = b.getQtyOnHand();
        BigDecimal rate = b.getAvgCost();
        BigDecimal valueBefore = b.getTotalValue();
        BigDecimal valueDelta = WacMath.value(qty, rate);
        BigDecimal qtyAfter = qtyBefore.add(qty);
        BigDecimal valueAfter = valueBefore.add(valueDelta);
        b.setQtyOnHand(qtyAfter);
        b.setTotalValue(valueAfter);
        balances.save(b);
        recordHistory(companyId, variantId, EV_RESTOCK, sourceId, sourceRef,
                qtyBefore, qtyAfter, rate, rate, valueBefore, valueAfter, valueDelta);
        return rate;
    }

    /**
     * Phase 7 COGS: consume sale quantity at the CURRENT weighted-average cost
     * when stock issues for a sale (POS checkout, wholesale fulfillment). The
     * average cost itself is unchanged by an issue; cost layers are reduced
     * FIFO by received date. Returns the issue rate — qty × rate is the COGS
     * posted to the general ledger, keeping GL inventory equal to Σ total_value.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal consumeForSale(UUID variantId, BigDecimal qty, UUID sourceId, String sourceRef) {
        UUID companyId = companies.requirePrimary().getId();
        // Tolerant: variants stocked without a costing history (opening stock) carry
        // a zero known cost — COGS posts at 0 for them instead of blocking the sale.
        var withoutLock = balances.findByVariantId(variantId);
        if (withoutLock.isEmpty()) {
            org.slf4j.LoggerFactory.getLogger(CostingService.class).warn(
                    "consumeForSale: variant {} has no cost balance (opening stock?) — COGS at 0", variantId);
            return BigDecimal.ZERO;
        }
        VariantCostBalance b = balances.lockByVariant(variantId).orElseThrow();
        if (b.getQtyOnHand().subtract(qty).signum() < 0) {
            throw new ApiExceptions.ValidationException(
                    "Cost balance would go negative: on hand " + b.getQtyOnHand() + ", issuing " + qty);
        }
        BigDecimal qtyBefore = b.getQtyOnHand();
        BigDecimal rate = b.getAvgCost();
        BigDecimal valueBefore = b.getTotalValue();
        BigDecimal valueDelta = WacMath.value(qty, rate).negate();
        BigDecimal qtyAfter = qtyBefore.subtract(qty);
        BigDecimal valueAfter = qtyAfter.signum() == 0 ? BigDecimal.ZERO : valueBefore.add(valueDelta);
        b.setQtyOnHand(qtyAfter);
        b.setTotalValue(valueAfter.signum() < 0 ? BigDecimal.ZERO : valueAfter);
        balances.save(b);
        consumeLayersFifo(variantId, qty);
        recordHistory(companyId, variantId, EV_SALE, sourceId, sourceRef,
                qtyBefore, qtyAfter, rate, rate, valueBefore, valueAfter, valueDelta);
        return rate;
    }

    /** FIFO consumption across remaining OPEN layers (received-date order). */
    private void consumeLayersFifo(UUID variantId, BigDecimal totalQty) {
        if (totalQty.signum() <= 0) return;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id::text AS id, qty_remaining FROM inventory_cost_layers
                WHERE variant_id = ?::uuid AND status = 'OPEN' AND qty_remaining > 0
                ORDER BY received_at ASC FOR UPDATE
                """, variantId);
        BigDecimal remaining = totalQty;
        List<Object[]> updates = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (remaining.signum() <= 0) break;
            BigDecimal have = (BigDecimal) row.get("qty_remaining");
            BigDecimal take = have.min(remaining);
            remaining = remaining.subtract(take);
            BigDecimal after = have.subtract(take);
            updates.add(new Object[]{after, after.signum() == 0 ? "EXHAUSTED" : "OPEN",
                    UUID.fromString((String) row.get("id"))});
        }
        // Best-effort: layers trace receipt batches only; sale restocks value the
        // balance projection without a layer. Any shortfall is covered by the
        // balance (authoritative projection), never by a false failure.
        for (Object[] u : updates) {
            jdbc.update("UPDATE inventory_cost_layers SET qty_remaining = ?, status = ? WHERE id = ?", u);
        }
    }

    private void reduceLayers(List<UUID> grnLineIds, BigDecimal totalQty) {
        if (grnLineIds == null || grnLineIds.isEmpty() || totalQty.signum() <= 0) return;
        String in = String.join(",", java.util.Collections.nCopies(grnLineIds.size(), "?"));
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id::text AS id, qty_remaining FROM inventory_cost_layers
                WHERE grn_line_id IN (%s) AND status = 'OPEN' AND qty_remaining > 0
                ORDER BY received_at ASC FOR UPDATE
                """.formatted(in), grnLineIds.toArray());
        BigDecimal remaining = totalQty;
        List<Object[]> updates = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (remaining.signum() <= 0) break;
            BigDecimal have = (BigDecimal) row.get("qty_remaining");
            BigDecimal take = have.min(remaining);
            remaining = remaining.subtract(take);
            BigDecimal after = have.subtract(take);
            updates.add(new Object[]{after, after.signum() == 0 ? "EXHAUSTED" : "OPEN", UUID.fromString((String) row.get("id"))});
        }
        for (Object[] u : updates) {
            jdbc.update("UPDATE inventory_cost_layers SET qty_remaining = ?, status = ? WHERE id = ?", u);
        }
    }

    private BigDecimal avgOf(BigDecimal qty, BigDecimal value) {
        return value.divide(qty, 6, java.math.RoundingMode.HALF_UP);
    }
}
