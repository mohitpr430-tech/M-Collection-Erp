package com.mcollection.erp.landedcost;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.costing.CostingService;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.purchase.PurchaseOrderService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Landed cost engine: charges against a PO, allocated over its POSTED GRN
 * lines (accepted quantities only — damaged/rejected never entered sellable
 * inventory), then posted as value-only WAC adjustments. Original allocation
 * breakdown is preserved per line; duplicate allocation/posting is prevented
 * by status transitions + unique (charge, grn_line) constraint + idempotency.
 */
@Service
public class LandedCostService {

    public static final List<String> CHARGE_TYPES = List.of(
            "INTERNATIONAL_FREIGHT", "DOMESTIC_TRANSPORT", "CUSTOMS_DUTY",
            "INSURANCE", "PACKAGING", "OTHER");
    public static final List<String> METHODS = List.of("QUANTITY", "VALUE", "WEIGHT", "MANUAL");

    private final PurchaseChargeRepository charges;
    private final LandedCostAllocationRepository allocations;
    private final InventoryValuationAdjustmentRepository valAdjustments;
    private final CostingService costing;
    private final PurchaseOrderService poService;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public LandedCostService(PurchaseChargeRepository charges,
                             LandedCostAllocationRepository allocations,
                             InventoryValuationAdjustmentRepository valAdjustments,
                             CostingService costing, PurchaseOrderService poService,
                             CompanyRepository companies, DocNumberService docNumbers,
                             IdempotencyService idempotency, AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.charges = charges;
        this.allocations = allocations;
        this.valAdjustments = valAdjustments;
        this.costing = costing;
        this.poService = poService;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
    }

    @Transactional
    public LandedCostDtos.ChargeView create(LandedCostDtos.ChargeCreateRequest req) {
        if (!CHARGE_TYPES.contains(req.chargeType())) {
            throw new ApiExceptions.ValidationException("chargeType must be one of " + CHARGE_TYPES);
        }
        if (req.amount() == null || req.amount().signum() <= 0) {
            throw new ApiExceptions.ValidationException("amount must be positive");
        }
        poService.require(req.poId()); // existence + tenant check
        var actor = SecurityUtils.requireUser();
        PurchaseCharge c = new PurchaseCharge();
        c.setCompanyId(companies.requirePrimary().getId());
        c.setChargeNo(docNumbers.next("CHG"));
        c.setAppliesToPoId(req.poId());
        c.setChargeType(req.chargeType());
        c.setAmount(req.amount());
        if (req.chargeDate() != null) c.setChargeDate(req.chargeDate());
        c.setInvoiceRef(req.invoiceRef());
        c.setNotes(req.notes());
        c.setCreatedBy(actor.userId());
        c = charges.save(c);
        audit.record("LANDED_COST_CREATED", "PURCHASE_CHARGE", c.getId(),
                Map.of("chargeNo", c.getChargeNo(), "type", req.chargeType(),
                        "amount", req.amount(), "poId", req.poId().toString()));
        return view(c.getId());
    }

    /** Allocate (or re-allocate before posting) over the PO's POSTED GRN lines. */
    @Transactional
    public LandedCostDtos.ChargeView allocate(UUID chargeId, LandedCostDtos.AllocateRequest req) {
        if (!METHODS.contains(req.method())) {
            throw new ApiExceptions.ValidationException("method must be one of " + METHODS);
        }
        PurchaseCharge c = charges.lockById(chargeId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Charge not found"));
        if (!c.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Charge not found");
        }
        if (PurchaseCharge.ST_POSTED.equals(c.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Charge " + c.getChargeNo() + " is already POSTED — allocations are immutable");
        }
        if (PurchaseCharge.ST_CANCELLED.equals(c.getStatus())) {
            throw new ApiExceptions.ValidationException("Charge is cancelled");
        }

        record TargetRow(UUID grnLineId, UUID variantId, String sku, BigDecimal qty,
                         BigDecimal netUnitPrice, BigDecimal acceptedValue) {}
        List<TargetRow> rows = jdbc.query("""
                SELECT g.id::text AS grn_line_id, g.variant_id::text, g.sku, g.accepted_qty,
                       pol.unit_price * (1 - pol.discount_percent / 100.0) AS net_price
                FROM goods_receipt_lines g
                JOIN goods_receipts gr ON gr.id = g.grn_id
                JOIN purchase_order_lines pol ON pol.id = g.po_line_id
                WHERE gr.po_id = ? AND gr.status = 'POSTED' AND g.accepted_qty > 0
                ORDER BY g.id
                """, (rs, i) -> new TargetRow(
                        UUID.fromString(rs.getString("grn_line_id")),
                        UUID.fromString(rs.getString("variant_id")),
                        rs.getString("sku"),
                        rs.getBigDecimal("accepted_qty"),
                        rs.getBigDecimal("net_price"),
                        rs.getBigDecimal("accepted_qty")
                                .multiply(rs.getBigDecimal("net_price"))),
                c.getAppliesToPoId());
        if (rows.isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "No posted goods receipts to allocate over — post a GRN for this PO first");
        }

        List<LandedCostAllocator.Target> targets = new ArrayList<>();
        for (TargetRow r : rows) {
            BigDecimal weight = req.weights() != null && req.weights().get(r.grnLineId()) != null
                    ? req.weights().get(r.grnLineId()) : BigDecimal.ONE;
            targets.add(new LandedCostAllocator.Target(r.grnLineId(), r.variantId(),
                    r.qty(), r.acceptedValue(), weight));
        }

        List<LandedCostAllocator.Allocated> result;
        boolean manual = "MANUAL".equals(req.method());
        switch (req.method()) {
            case "QUANTITY" -> result = LandedCostAllocator.byQuantity(c.getAmount(), targets);
            case "VALUE" -> result = LandedCostAllocator.byValue(c.getAmount(), targets);
            case "WEIGHT" -> {
                if (req.weights() == null || req.weights().isEmpty()) {
                    throw new ApiExceptions.ValidationException(
                            "WEIGHT allocation requires weights per GRN line (weights map)");
                }
                result = LandedCostAllocator.byWeight(c.getAmount(), targets);
            }
            case "MANUAL" -> {
                if (req.manual() == null || req.manual().isEmpty()) {
                    throw new ApiExceptions.ValidationException("MANUAL allocation requires manual lines");
                }
                List<LandedCostAllocator.Allocated> manualRows = new ArrayList<>();
                for (LandedCostDtos.ManualLine m : req.manual()) {
                    TargetRow row = rows.stream()
                            .filter(r -> r.grnLineId().equals(m.grnLineId()))
                            .findFirst()
                            .orElseThrow(() -> new ApiExceptions.ValidationException(
                                    "Unknown GRN line in manual allocation: " + m.grnLineId()));
                    manualRows.add(new LandedCostAllocator.Allocated(
                            new LandedCostAllocator.Target(m.grnLineId(), row.variantId(),
                                    row.qty(), row.acceptedValue(), BigDecimal.ONE),
                            m.amount()));
                }
                result = LandedCostAllocator.manual(c.getAmount(), manualRows);
            }
            default -> throw new ApiExceptions.ValidationException("Unknown method");
        }

        allocations.deleteAll(allocations.findByChargeIdOrderByCreatedAtAsc(chargeId));
        for (LandedCostAllocator.Allocated a : result) {
            if (a.amount().signum() < 0) {
                throw new ApiExceptions.ValidationException("Allocated amounts cannot be negative");
            }
            LandedCostAllocation al = new LandedCostAllocation();
            al.setChargeId(chargeId);
            al.setGrnLineId(a.target().grnLineId());
            al.setVariantId(a.target().variantId());
            al.setAllocatedAmount(a.amount());
            al.setMethod(req.method());
            al.setManual(manual);
            al.setOverrideReason(req.overrideReason());
            allocations.save(al);
        }
        c.setAllocationMethod(req.method());
        c.setStatus(PurchaseCharge.ST_ALLOCATED);
        charges.save(c);
        audit.record("LANDED_COST_ALLOCATED", "PURCHASE_CHARGE", chargeId,
                Map.of("chargeNo", c.getChargeNo(), "method", req.method(),
                        "targets", result.size(),
                        "overrideReason", req.overrideReason() == null ? "" : req.overrideReason()));
        return view(chargeId);
    }

    /** Post the charge: value-only WAC adjustments per variant + immutable audit. */
    @Transactional
    public LandedCostDtos.ChargeView post(UUID chargeId, String idemKey) {
        idempotency.claim("LANDED_COST_POST", chargeId + "|" + idemKey);
        PurchaseCharge c = charges.lockById(chargeId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Charge not found"));
        if (!c.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Charge not found");
        }
        if (PurchaseCharge.ST_POSTED.equals(c.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Charge " + c.getChargeNo() + " is already posted");
        }
        if (!PurchaseCharge.ST_ALLOCATED.equals(c.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Charge must be ALLOCATED before posting (current: " + c.getStatus() + ")");
        }
        List<LandedCostAllocation> rows = allocations.findByChargeIdOrderByCreatedAtAsc(chargeId);
        if (rows.isEmpty()) {
            throw new ApiExceptions.ValidationException("Charge has no allocations");
        }
        var actor = SecurityUtils.requireUser();
        String reason = "Landed cost " + c.getChargeType() + " (" + c.getChargeNo() + ")";
        for (LandedCostAllocation a : rows) {
            costing.applyValueAdjustment(a.getVariantId(), a.getAllocatedAmount(),
                    chargeId, c.getChargeNo(), reason);
            InventoryValuationAdjustment va = new InventoryValuationAdjustment();
            va.setCompanyId(c.getCompanyId());
            va.setVariantId(a.getVariantId());
            va.setChargeId(chargeId);
            va.setDeltaValue(a.getAllocatedAmount());
            va.setReason(reason);
            va.setReferenceNo(c.getChargeNo());
            va.setCreatedBy(actor.userId());
            valAdjustments.save(va);
        }
        c.setStatus(PurchaseCharge.ST_POSTED);
        c.setPostedBy(actor.userId());
        c.setPostedAt(OffsetDateTime.now());
        charges.save(c);
        audit.record("LANDED_COST_POSTED", "PURCHASE_CHARGE", chargeId,
                Map.of("chargeNo", c.getChargeNo(), "amount", c.getAmount(),
                        "allocations", rows.size()));
        // Phase 7: inventory value increase against GRN-clearing
        java.math.BigDecimal totalAdjustment = allocations.findByChargeIdOrderByCreatedAtAsc(chargeId).stream()
                .map(com.mcollection.erp.landedcost.LandedCostAllocation::getAllocatedAmount)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        if (totalAdjustment.signum() > 0) {
            accountingEvents.record("LANDED_COST", chargeId, "POSTED", Map.of(
                    "chargeNo", String.valueOf(c.getChargeNo()),
                    "docDate", java.time.LocalDate.now().toString(),
                    "amount", totalAdjustment.toPlainString(),
                    "ref", String.valueOf(c.getChargeNo()),
                    "narration", "Landed cost " + c.getChargeNo() + " allocated to inventory"));
        }
        return view(chargeId);
    }

    // ------------------------------------------------------------------ reads

    public Page<PurchaseCharge> search(String status, UUID poId, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return charges.search(companyId, status == null || status.isBlank() ? null : status,
                poId, PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional(readOnly = true)
    public LandedCostDtos.ChargeView view(UUID id) {
        PurchaseCharge c = charges.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Charge not found"));
        return view(c);
    }

    private LandedCostDtos.ChargeView view(PurchaseCharge c) {
        String poNumber = jdbc.queryForObject(
                "SELECT po_number FROM purchase_orders WHERE id = ?", String.class, c.getAppliesToPoId());
        List<LandedCostDtos.AllocationView> als = new ArrayList<>();
        for (LandedCostAllocation a : allocations.findByChargeIdOrderByCreatedAtAsc(c.getId())) {
            String sku = jdbc.queryForObject(
                    "SELECT sku FROM goods_receipt_lines WHERE id = ?", String.class, a.getGrnLineId());
            als.add(new LandedCostDtos.AllocationView(a.getId(), a.getGrnLineId(), a.getVariantId(),
                    sku, a.getAllocatedAmount(), a.getMethod(), a.isManual(), a.getOverrideReason()));
        }
        return new LandedCostDtos.ChargeView(c.getId(), c.getChargeNo(), c.getAppliesToPoId(),
                poNumber, c.getChargeType(), c.getAmount(), c.getCurrency(), c.getChargeDate(),
                c.getInvoiceRef(), c.getStatus(), c.getAllocationMethod(), c.getNotes(),
                c.getVersion(), als);
    }
}
