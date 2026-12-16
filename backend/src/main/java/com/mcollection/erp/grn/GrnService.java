package com.mcollection.erp.grn;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.costing.CostingService;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.purchase.PurchaseOrder;
import com.mcollection.erp.purchase.PurchaseOrderLine;
import com.mcollection.erp.purchase.PurchaseOrderLineRepository;
import com.mcollection.erp.purchase.PurchaseOrderService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.supplier.SupplierService;
import com.mcollection.erp.warehouse.WarehouseLocation;
import com.mcollection.erp.warehouse.WarehouseLocationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Goods Receipt Note workflow. Key invariant: NOTHING here touches inventory
 * until {@link #post} runs — and post is a single transaction that drives the
 * stock ledger (via StockPostingService), the weighted-average engine (via
 * CostingService) and the PO receiving state machine atomically.
 */
@Service
public class GrnService {

    private final GoodsReceiptRepository receipts;
    private final GoodsReceiptLineRepository lines;
    private final GoodsReceiptInspectionRepository inspections;
    private final PurchaseOrderService poService;
    private final PurchaseOrderLineRepository poLines;
    private final SupplierService suppliers;
    private final StockPostingService stock;
    private final CostingService costing;
    private final WarehouseLocationRepository locations;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public GrnService(GoodsReceiptRepository receipts, GoodsReceiptLineRepository lines,
                      GoodsReceiptInspectionRepository inspections, PurchaseOrderService poService,
                      PurchaseOrderLineRepository poLines, SupplierService suppliers,
                      StockPostingService stock, CostingService costing,
                      WarehouseLocationRepository locations, CompanyRepository companies,
                      DocNumberService docNumbers, IdempotencyService idempotency,
                      AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.receipts = receipts;
        this.lines = lines;
        this.inspections = inspections;
        this.poService = poService;
        this.poLines = poLines;
        this.suppliers = suppliers;
        this.stock = stock;
        this.costing = costing;
        this.locations = locations;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
    }

    // ---------------------------------------------------------------- scaffold

    /** Next-GRN scaffold for a PO: remaining quantities per line (no writes). */
    @Transactional(readOnly = true)
    public GrnDtos.ScaffoldView scaffold(UUID poId) {
        PurchaseOrder po = poService.require(poId);
        if (!List.of(PurchaseOrder.ST_APPROVED, PurchaseOrder.ST_SENT,
                PurchaseOrder.ST_PARTIALLY_RECEIVED).contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Goods can only be received against APPROVED / SENT_TO_SUPPLIER / " +
                    "PARTIALLY_RECEIVED orders (current: " + po.getStatus() + ")");
        }
        String supplierName = jdbc.queryForObject(
                "SELECT name FROM suppliers WHERE id = ?", String.class, po.getSupplierId());
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, po.getWarehouseId());
        List<GrnDtos.ScaffoldLine> out = new ArrayList<>();
        for (PurchaseOrderLine l : poLines.findByPoIdOrderByLineNoAsc(po.getId())) {
            BigDecimal remaining = l.getOrderedQty().subtract(l.getReceivedQty());
            if (remaining.signum() <= 0) continue;
            BigDecimal net = l.getUnitPrice()
                    .multiply(BigDecimal.ONE.subtract(l.getDiscountPercent()
                            .divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)))
                    .setScale(6, RoundingMode.HALF_UP);
            var snap = jdbc.queryForMap("""
                    SELECT p.name AS product_name, pv.size_value FROM product_variants pv
                    JOIN products p ON p.id = pv.product_id WHERE pv.id = ?
                    """, l.getVariantId());
            out.add(new GrnDtos.ScaffoldLine(l.getId(), l.getVariantId(), l.getSku(),
                    (String) snap.get("product_name"), (String) snap.get("size_value"),
                    l.getUnit(), l.getOrigin(), l.getOrderedQty(), l.getReceivedQty(), remaining, net));
        }
        if (out.isEmpty()) {
            throw new ApiExceptions.ValidationException("No remaining quantities to receive on " + po.getPoNumber());
        }
        return new GrnDtos.ScaffoldView(po.getId(), po.getPoNumber(), po.getSupplierId(),
                supplierName, po.getWarehouseId(), warehouseCode, po.getStatus(), out);
    }

    // ------------------------------------------------------------------ create

    /** Create a DRAFT GRN. No inventory effect. Partial receiving supported. */
    @Transactional
    public GrnDtos.View create(GrnDtos.CreateRequest req) {
        PurchaseOrder po = poService.require(req.poId());
        if (!List.of(PurchaseOrder.ST_APPROVED, PurchaseOrder.ST_SENT,
                PurchaseOrder.ST_PARTIALLY_RECEIVED).contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Goods can only be received against approved orders (PO status: " + po.getStatus() + ")");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one receipt line is required");
        }
        var actor = SecurityUtils.requireUser();

        GoodsReceipt grn = new GoodsReceipt();
        grn.setCompanyId(companies.requirePrimary().getId());
        grn.setGrnNumber(docNumbers.next("GRN"));
        grn.setPoId(po.getId());
        grn.setSupplierId(po.getSupplierId());
        grn.setWarehouseId(po.getWarehouseId());
        if (req.receiptDate() != null) grn.setReceiptDate(req.receiptDate());
        grn.setSupplierChallanNo(req.supplierChallanNo());
        grn.setTransportRef(req.transportRef());
        grn.setNotes(req.notes());
        grn.setCreatedBy(actor.userId());
        grn.setReceivedBy(actor.userId());
        grn = receipts.save(grn);

        for (GrnDtos.CreateLineRequest lr : req.lines()) {
            PurchaseOrderLine poLine = poLines.findByIdAndPoId(lr.poLineId(), po.getId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException(
                            "PO line " + lr.poLineId() + " does not belong to " + po.getPoNumber()));
            validateShelf(lr.shelfLocationId(), po.getWarehouseId());
            if (lr.quarantineLocationId() != null) {
                validateShelf(lr.quarantineLocationId(), po.getWarehouseId());
            }
            BigDecimal damaged = nz(lr.damagedQty());
            BigDecimal rejected = nz(lr.rejectedQty());
            if (lr.receivedQty().signum() <= 0) {
                throw new ApiExceptions.ValidationException("receivedQty must be positive");
            }
            if (damaged.signum() < 0 || rejected.signum() < 0) {
                throw new ApiExceptions.ValidationException("damaged/rejected quantities cannot be negative");
            }
            if (damaged.add(rejected).compareTo(lr.receivedQty()) > 0) {
                throw new ApiExceptions.ValidationException(
                        "damaged + rejected cannot exceed receivedQty for " + poLine.getSku());
            }
            BigDecimal accepted = lr.receivedQty().subtract(damaged).subtract(rejected);
            GoodsReceiptLine l = new GoodsReceiptLine();
            l.setGrnId(grn.getId());
            l.setPoLineId(poLine.getId());
            l.setVariantId(poLine.getVariantId());
            l.setSku(poLine.getSku());
            l.setShelfLocationId(lr.shelfLocationId());
            l.setOrderedQty(poLine.getOrderedQty());
            l.setReceivedQty(lr.receivedQty());
            l.setAcceptedQty(accepted);
            l.setDamagedQty(damaged);
            l.setRejectedQty(rejected);
            l.setQuarantineLocationId(lr.quarantineLocationId());
            l.setNotes(lr.notes());
            lines.save(l);
        }
        audit.record("GRN_CREATED", "GOODS_RECEIPT", grn.getId(),
                Map.of("grnNumber", grn.getGrnNumber(), "poNumber", po.getPoNumber(),
                        "lines", req.lines().size()));
        return view(grn.getId());
    }

    // ------------------------------------------------------------------ inspect

    /** Record/adjust a quality inspection on a GRN line (accepted/damaged/rejected split). */
    @Transactional
    public GrnDtos.View inspect(UUID grnId, GrnDtos.InspectRequest req) {
        GoodsReceipt grn = requireDraft(grnId);
        GoodsReceiptLine line = lines.findById(req.lineId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GRN line not found"));
        if (!line.getGrnId().equals(grnId)) {
            throw new ApiExceptions.ValidationException("Line does not belong to this GRN");
        }
        BigDecimal total = req.acceptedQty().add(req.damagedQty()).add(req.rejectedQty());
        if (total.compareTo(line.getReceivedQty()) != 0) {
            throw new ApiExceptions.ValidationException(
                    "accepted + damaged + rejected must equal receivedQty (" + line.getReceivedQty() + ")");
        }
        for (BigDecimal q : List.of(req.acceptedQty(), req.damagedQty(), req.rejectedQty())) {
            if (q.signum() < 0) throw new ApiExceptions.ValidationException("Inspection quantities cannot be negative");
        }
        if (req.rejectedQty().signum() > 0 && req.quarantineLocationId() != null) {
            validateShelf(req.quarantineLocationId(), grn.getWarehouseId());
        }
        line.setAcceptedQty(req.acceptedQty());
        line.setDamagedQty(req.damagedQty());
        line.setRejectedQty(req.rejectedQty());
        line.setQuarantineLocationId(req.quarantineLocationId());
        lines.save(line);

        var actor = SecurityUtils.requireUser();
        GoodsReceiptInspection ins = new GoodsReceiptInspection();
        ins.setGrnLineId(line.getId());
        ins.setInspectedBy(actor.userId());
        ins.setAcceptedQty(req.acceptedQty());
        ins.setDamagedQty(req.damagedQty());
        ins.setRejectedQty(req.rejectedQty());
        ins.setQuarantineLocationId(req.quarantineLocationId());
        ins.setNotes(req.notes());
        inspections.save(ins);
        audit.record("GRN_INSPECTED", "GOODS_RECEIPT", grnId,
                Map.of("grnNumber", grn.getGrnNumber(), "sku", line.getSku(),
                        "accepted", req.acceptedQty(), "damaged", req.damagedQty(),
                        "rejected", req.rejectedQty()));
        return view(grnId);
    }

    // -------------------------------------------------------------------- post

    /**
     * Post the GRN — THE ONLY step that increases inventory. One transaction:
     * stock movements per status bucket, cost layers + WAC update, PO receiving
     * progress, status flip. Idempotent via Idempotency-Key (409 on reuse).
     */
    @Transactional
    public GrnDtos.View post(UUID grnId, String idemKey) {
        idempotency.claim("GRN_POST", grnId + "|" + idemKey);
        GoodsReceipt grn = receipts.lockById(grnId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GRN not found"));
        if (!grn.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("GRN not found");
        }
        if (!GoodsReceipt.ST_DRAFT.equals(grn.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "GRN " + grn.getGrnNumber() + " is " + grn.getStatus() + " and cannot be posted again");
        }
        List<GoodsReceiptLine> grnLines = lines.findByGrnIdOrderByCreatedAtAsc(grnId);
        if (grnLines.isEmpty()) {
            throw new ApiExceptions.ValidationException("GRN has no lines");
        }
        for (GoodsReceiptLine l : grnLines) {
            BigDecimal split = l.getAcceptedQty().add(l.getDamagedQty()).add(l.getRejectedQty());
            if (split.compareTo(l.getReceivedQty()) != 0) {
                throw new ApiExceptions.ValidationException(
                        "Line " + l.getSku() + " is not fully inspected: accepted+damaged+rejected (" +
                        split + ") ≠ received (" + l.getReceivedQty() + ")");
            }
        }

                java.math.BigDecimal acceptedValue = java.math.BigDecimal.ZERO;
for (GoodsReceiptLine l : grnLines) {
            // 1. PO receiving progress (validates over-receipt under lock)
            poService.recordReceipt(l.getPoLineId(), l.getReceivedQty(), grn.getGrnNumber());

            String reason = "GRN " + grn.getGrnNumber();
            // 2. Stock movements per quality bucket (accepted→SELLABLE, damaged→DAMAGED,
            //    rejected→QUARANTINED at quarantine shelf or receipt shelf)
            if (l.getAcceptedQty().signum() > 0) {
                stock.postAdd(grn.getWarehouseId(), l.getShelfLocationId(), l.getVariantId(),
                        StockPostingService.SELLABLE, l.getAcceptedQty(), "STOCK_RECEIPT",
                        grn.getGrnNumber(), reason, null, null);
            }
            if (l.getDamagedQty().signum() > 0) {
                stock.postAdd(grn.getWarehouseId(), l.getShelfLocationId(), l.getVariantId(),
                        StockPostingService.DAMAGED, l.getDamagedQty(), "STOCK_RECEIPT",
                        grn.getGrnNumber(), reason + " (damaged)", null, null);
            }
            if (l.getRejectedQty().signum() > 0) {
                stock.postAdd(grn.getWarehouseId(),
                        l.getQuarantineLocationId() != null ? l.getQuarantineLocationId() : l.getShelfLocationId(),
                        l.getVariantId(), StockPostingService.QUARANTINED, l.getRejectedQty(),
                        "STOCK_RECEIPT", grn.getGrnNumber(), reason + " (rejected/quarantined)", null, null);
            }

            // 3. Costing: accepted goods enter WAC at PO unit price net of discount
            //    (recoverable input tax is NOT capitalized — LANDED_COST_POLICY.md)
            PurchaseOrderLine poLine = poLines.findById(l.getPoLineId())
                    .orElseThrow(() -> new IllegalStateException("PO line vanished"));
            BigDecimal unitCostNet = poLine.getUnitPrice()
                    .multiply(BigDecimal.ONE.subtract(poLine.getDiscountPercent()
                            .divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)))
                    .setScale(6, RoundingMode.HALF_UP);
            if (l.getAcceptedQty().signum() > 0) {
                costing.applyGrnReceipt(l.getVariantId(), l.getAcceptedQty(), unitCostNet,
                        grn.getId(), l.getId(), poLine.getOrigin(), grn.getGrnNumber());
                acceptedValue = acceptedValue.add(l.getAcceptedQty().multiply(unitCostNet)
                        .setScale(4, java.math.RoundingMode.HALF_UP));
            }
        }

        grn.setStatus(GoodsReceipt.ST_POSTED);
        grn.setPostedBy(SecurityUtils.requireUser().userId());
        grn.setPostedAt(OffsetDateTime.now());
        receipts.save(grn);
        audit.record("GRN_POSTED", "GOODS_RECEIPT", grnId,
                Map.of("grnNumber", grn.getGrnNumber(), "poId", grn.getPoId().toString(),
                        "lines", grnLines.size()));
        // Phase 7: inventory / GRN-clearing voucher on the accounting outbox
        if (acceptedValue.signum() > 0) {
            accountingEvents.record("GRN", grnId, "POSTED", Map.of(
                    "grnNo", grn.getGrnNumber(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "amount", acceptedValue.toPlainString(),
                    "ref", grn.getGrnNumber(),
                    "narration", "Goods receipt " + grn.getGrnNumber()
                            + (grn.getSupplierId() == null ? "" : " (supplier " + grn.getSupplierId() + ")")));
        }
        return view(grnId);
    }

    // -------------------------------------------------------------------- reads

    public Page<GoodsReceipt> search(String status, UUID supplierId, UUID poId, String q,
                                     int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return receipts.search(companyId, blankToNull(status), supplierId, poId, blankToNull(q),
                PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional(readOnly = true)
    public GrnDtos.View view(UUID id) {
        GoodsReceipt g = receipts.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GRN not found"));
        var po = poService.require(g.getPoId());
        var supplier = suppliers.get(g.getSupplierId());
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, g.getWarehouseId());
        String receivedByName = g.getReceivedBy() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, g.getReceivedBy());

        List<GrnDtos.LineView> ls = new ArrayList<>();
        BigDecimal totalReceived = BigDecimal.ZERO;
        BigDecimal totalAccepted = BigDecimal.ZERO;
        List<GrnDtos.InspectionView> insViews = new ArrayList<>();
        for (GoodsReceiptLine l : lines.findByGrnIdOrderByCreatedAtAsc(id)) {
            totalReceived = totalReceived.add(nz(l.getReceivedQty()));
            totalAccepted = totalAccepted.add(nz(l.getAcceptedQty()));
            String shelfCode = locationCode(l.getShelfLocationId());
            String quarantineCode = l.getQuarantineLocationId() == null ? null
                    : locationCode(l.getQuarantineLocationId());
            var snap = jdbc.queryForMap("""
                    SELECT p.name AS product_name FROM product_variants pv
                    JOIN products p ON p.id = pv.product_id WHERE pv.id = ?
                    """, l.getVariantId());
            ls.add(new GrnDtos.LineView(l.getId(), l.getPoLineId(), l.getVariantId(), l.getSku(),
                    (String) snap.get("product_name"), l.getShelfLocationId(), shelfCode,
                    l.getOrderedQty(), l.getReceivedQty(), l.getAcceptedQty(), l.getDamagedQty(),
                    l.getRejectedQty(), l.getQuarantineLocationId(), quarantineCode, l.getNotes()));
            for (GoodsReceiptInspection ins : inspections.findByGrnLineIdOrderByInspectedAtAsc(l.getId())) {
                insViews.add(new GrnDtos.InspectionView(ins.getId(), l.getId(),
                        userName(ins.getInspectedBy()), ins.getInspectedAt(), ins.getAcceptedQty(),
                        ins.getDamagedQty(), ins.getRejectedQty(), ins.getQuarantineLocationId(),
                        ins.getNotes()));
            }
        }
        return new GrnDtos.View(g.getId(), g.getGrnNumber(), g.getPoId(), po.getPoNumber(),
                g.getSupplierId(), supplier != null ? supplier.code() : null,
                supplier != null ? supplier.name() : null, g.getWarehouseId(), warehouseCode,
                g.getStatus(), g.getReceiptDate(), receivedByName, g.getSupplierChallanNo(),
                g.getTransportRef(), g.getNotes(), g.getPostedAt(), g.getVersion(),
                totalReceived, totalAccepted, ls, insViews);
    }

    // -------------------------------------------------------------- internals

    private GoodsReceipt requireDraft(UUID grnId) {
        GoodsReceipt g = receipts.findById(grnId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GRN not found"));
        if (!g.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("GRN not found");
        }
        if (!GoodsReceipt.ST_DRAFT.equals(g.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "GRN " + g.getGrnNumber() + " is " + g.getStatus() + " — only DRAFT GRNs can be modified");
        }
        return g;
    }

    private void validateShelf(UUID locationId, UUID warehouseId) {
        WarehouseLocation loc = locations.findById(locationId)
                .orElseThrow(() -> new ApiExceptions.ValidationException("Location not found"));
        if (!loc.getWarehouse().getId().equals(warehouseId)) {
            throw new ApiExceptions.ValidationException(
                    "Location " + loc.getCode() + " is not in the PO warehouse");
        }
        if (!List.of("SHELF", "BIN").contains(loc.getLocationType())) {
            throw new ApiExceptions.ValidationException(
                    "Receiving requires a shelf/bin location (got " + loc.getLocationType() + ")");
        }
        if (!"ACTIVE".equals(loc.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Location " + loc.getCode() + " is " + loc.getStatus());
        }
    }

    private String locationCode(UUID locationId) {
        return jdbc.queryForObject(
                "SELECT code FROM warehouse_locations WHERE id = ?", String.class, locationId);
    }

    private String userName(UUID userId) {
        return jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, userId);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
