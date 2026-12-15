package com.mcollection.erp.purchase;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.supplier.SupplierService;
import com.mcollection.erp.supplier.SupplierService;
import com.mcollection.erp.warehouse.Warehouse;
import com.mcollection.erp.warehouse.WarehouseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class PurchaseOrderService {

    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository lines;
    private final PurchaseOrderApprovalRepository approvals;
    private final PurchaseSupport support;
    private final SupplierService suppliers;
    private final RequisitionService requisitions;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final WarehouseRepository warehouses;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public PurchaseOrderService(PurchaseOrderRepository orders, PurchaseOrderLineRepository lines,
                                PurchaseOrderApprovalRepository approvals, PurchaseSupport support,
                                SupplierService suppliers, RequisitionService requisitions,
                                CompanyRepository companies, DocNumberService docNumbers,
                                WarehouseRepository warehouses, AuditService audit,
                                JdbcTemplate jdbc) {
        this.orders = orders;
        this.lines = lines;
        this.approvals = approvals;
        this.support = support;
        this.suppliers = suppliers;
        this.requisitions = requisitions;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.warehouses = warehouses;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public PurchaseDtos.PoView create(PurchaseDtos.PoCreateRequest req, UUID fromRequisitionId) {
        if (req.supplierId() == null || req.warehouseId() == null) {
            throw new ApiExceptions.ValidationException("supplierId and warehouseId are required");
        }
        UUID companyId = companies.requirePrimary().getId();
        var supplier = suppliers.requireSupplier(req.supplierId());
        if (SupplierService.STATUS_BLOCKED.equals(supplier.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Supplier " + supplier.getCode() + " is BLOCKED — new purchase orders are not allowed");
        }
        Warehouse wh = warehouses.findById(req.warehouseId())
                .orElseThrow(() -> new ApiExceptions.ValidationException("Warehouse not found"));
        if (!"ACTIVE".equals(wh.getStatus())) {
            throw new ApiExceptions.ValidationException("Warehouse " + wh.getCode() + " is not active");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one order line is required");
        }

        var actor = SecurityUtils.requireUser();
        PurchaseOrder po = new PurchaseOrder();
        po.setCompanyId(companyId);
        po.setPoNumber(docNumbers.next("PO"));
        po.setSupplierId(req.supplierId());
        po.setWarehouseId(req.warehouseId());
        if (req.orderDate() != null) po.setOrderDate(req.orderDate());
        po.setExpectedDelivery(req.expectedDelivery());
        po.setSupplierRefNo(req.supplierRefNo());
        po.setOrigin(req.origin() != null ? req.origin()
                : deriveHeaderOrigin(req.lines()));
        po.setPaymentTerms(req.paymentTerms() != null ? req.paymentTerms() : supplier.getPaymentTerms());
        po.setDeliveryTerms(req.deliveryTerms());
        po.setNotes(req.notes());
        po.setCreatedBy(actor.userId());
        po = orders.save(po);
        replaceLines(po, req.lines());
        record(po, "SUBMIT", "Created" + (fromRequisitionId != null ? " from requisition" : ""));
        if (fromRequisitionId != null) {
            requisitions.markConverted(fromRequisitionId, po.getId());
        }
        audit.record("PO_CREATED", "PURCHASE_ORDER", po.getId(),
                Map.of("poNumber", po.getPoNumber(), "supplierId", req.supplierId().toString(),
                        "lines", req.lines().size(),
                        "fromRequisitionId", fromRequisitionId == null ? "" : fromRequisitionId.toString()));
        return view(po.getId());
    }

    // ------------------------------------------------------------------ editing (DRAFT only)

    @Transactional
    public PurchaseDtos.PoView update(UUID id, Long version, PurchaseDtos.PoUpdateRequest req) {
        PurchaseOrder po = require(id);
        requireEditable(po);
        if (version != null && po.getVersion() != version) {
            throw new ApiExceptions.ConflictException("Purchase order was modified by someone else — reload");
        }
        if (req.expectedDelivery() != null) po.setExpectedDelivery(req.expectedDelivery());
        if (req.supplierRefNo() != null) po.setSupplierRefNo(req.supplierRefNo());
        if (req.paymentTerms() != null) po.setPaymentTerms(req.paymentTerms());
        if (req.deliveryTerms() != null) po.setDeliveryTerms(req.deliveryTerms());
        if (req.notes() != null) po.setNotes(req.notes());
        orders.save(po);
        record(po, "AMEND", "Header updated");
        audit.record("PO_UPDATED", "PURCHASE_ORDER", id, Map.of("poNumber", po.getPoNumber()));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView replaceLines(UUID id, Long version, List<PurchaseDtos.PoLineRequest> req) {
        PurchaseOrder po = require(id);
        requireEditable(po);
        if (version != null && po.getVersion() != version) {
            throw new ApiExceptions.ConflictException("Purchase order was modified by someone else — reload");
        }
        replaceLines(po, req);
        record(po, "AMEND", "Lines replaced (" + req.size() + ")");
        audit.record("PO_LINES_UPDATED", "PURCHASE_ORDER", id,
                Map.of("poNumber", po.getPoNumber(), "lines", req.size()));
        return view(id);
    }

    // ------------------------------------------------------------- workflow

    @Transactional
    public PurchaseDtos.PoView submit(UUID id) {
        PurchaseOrder po = require(id);
        if (!List.of(PurchaseOrder.ST_DRAFT, PurchaseOrder.ST_REJECTED).contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only DRAFT or REJECTED orders can be submitted (current: " + po.getStatus() + ")");
        }
        String from = po.getStatus();
        po.setStatus(PurchaseOrder.ST_PENDING_APPROVAL);
        po.setSubmittedBy(SecurityUtils.requireUser().userId());
        po.setSubmittedAt(OffsetDateTime.now());
        orders.save(po);
        record(po, "SUBMIT", "Submitted for approval (" + from + ")");
        audit.record("PO_SUBMITTED", "PURCHASE_ORDER", id,
                Map.of("poNumber", po.getPoNumber(), "from", from));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView approve(UUID id) {
        PurchaseOrder po = require(id);
        if (!List.of(PurchaseOrder.ST_PENDING_APPROVAL, PurchaseOrder.ST_SUBMITTED)
                .contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only orders awaiting approval can be approved (current: " + po.getStatus() + ")");
        }
        po.setStatus(PurchaseOrder.ST_APPROVED);
        po.setApprovedBy(SecurityUtils.requireUser().userId());
        po.setApprovedAt(OffsetDateTime.now());
        po.setRejectionReason(null);
        orders.save(po);
        record(po, "APPROVE", "Approved");
        audit.record("PO_APPROVED", "PURCHASE_ORDER", id, Map.of("poNumber", po.getPoNumber()));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView reject(UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A rejection reason is required");
        }
        PurchaseOrder po = require(id);
        if (!List.of(PurchaseOrder.ST_PENDING_APPROVAL, PurchaseOrder.ST_SUBMITTED)
                .contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only orders awaiting approval can be rejected (current: " + po.getStatus() + ")");
        }
        po.setStatus(PurchaseOrder.ST_REJECTED);
        po.setRejectionReason(reason);
        orders.save(po);
        record(po, "REJECT", reason);
        audit.record("PO_REJECTED", "PURCHASE_ORDER", id,
                Map.of("poNumber", po.getPoNumber(), "reason", reason));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView send(UUID id, String supplierRefNo) {
        PurchaseOrder po = require(id);
        if (!PurchaseOrder.ST_APPROVED.equals(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only APPROVED orders can be sent to supplier (current: " + po.getStatus() + ")");
        }
        po.setStatus(PurchaseOrder.ST_SENT);
        if (supplierRefNo != null && !supplierRefNo.isBlank()) po.setSupplierRefNo(supplierRefNo);
        orders.save(po);
        record(po, "SEND", "Sent to supplier");
        audit.record("PO_SENT_TO_SUPPLIER", "PURCHASE_ORDER", id, Map.of("poNumber", po.getPoNumber()));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView hold(UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A hold reason is required");
        }
        PurchaseOrder po = require(id);
        if (!List.of(PurchaseOrder.ST_PENDING_APPROVAL, PurchaseOrder.ST_APPROVED, PurchaseOrder.ST_SENT)
                .contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Order in status " + po.getStatus() + " cannot be put on hold");
        }
        po.setStatus(PurchaseOrder.ST_ON_HOLD);
        po.setHoldReason(reason);
        orders.save(po);
        record(po, "HOLD", reason);
        audit.record("PO_ON_HOLD", "PURCHASE_ORDER", id,
                Map.of("poNumber", po.getPoNumber(), "reason", reason));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView resume(UUID id) {
        PurchaseOrder po = require(id);
        if (!PurchaseOrder.ST_ON_HOLD.equals(po.getStatus())) {
            throw new ApiExceptions.ValidationException("Only ON_HOLD orders can be resumed");
        }
        po.setStatus(po.getApprovedBy() != null ? PurchaseOrder.ST_APPROVED : PurchaseOrder.ST_PENDING_APPROVAL);
        po.setHoldReason(null);
        orders.save(po);
        record(po, "RESUME", "Resumed from hold");
        audit.record("PO_RESUMED", "PURCHASE_ORDER", id, Map.of("poNumber", po.getPoNumber()));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView cancel(UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A cancellation reason is required");
        }
        PurchaseOrder po = require(id);
        BigDecimal received = jdbc.queryForObject(
                "SELECT COALESCE(SUM(received_qty), 0) FROM purchase_order_lines WHERE po_id = ?",
                BigDecimal.class, id);
        if (received != null && received.signum() > 0) {
            throw new ApiExceptions.ValidationException(
                    "Order has received goods (" + received + ") — cancel is not possible; close it instead");
        }
        if (!List.of(PurchaseOrder.ST_DRAFT, PurchaseOrder.ST_PENDING_APPROVAL, PurchaseOrder.ST_SUBMITTED,
                PurchaseOrder.ST_APPROVED, PurchaseOrder.ST_SENT, PurchaseOrder.ST_REJECTED,
                PurchaseOrder.ST_ON_HOLD).contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Order in status " + po.getStatus() + " cannot be cancelled");
        }
        po.setStatus(PurchaseOrder.ST_CANCELLED);
        po.setCancelledReason(reason);
        po.setCancelledBy(SecurityUtils.requireUser().userId());
        po.setCancelledAt(OffsetDateTime.now());
        orders.save(po);
        record(po, "CANCEL", reason);
        audit.record("PO_CANCELLED", "PURCHASE_ORDER", id,
                Map.of("poNumber", po.getPoNumber(), "reason", reason));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.PoView close(UUID id) {
        PurchaseOrder po = require(id);
        if (!List.of(PurchaseOrder.ST_FULLY_RECEIVED, PurchaseOrder.ST_PARTIALLY_RECEIVED)
                .contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only received orders can be closed (current: " + po.getStatus() + ")");
        }
        po.setStatus(PurchaseOrder.ST_CLOSED);
        po.setClosedAt(OffsetDateTime.now());
        orders.save(po);
        record(po, "CLOSE", "Closed");
        audit.record("PO_CLOSED", "PURCHASE_ORDER", id, Map.of("poNumber", po.getPoNumber()));
        return view(id);
    }

    // ---------------------------------------------------- receiving (GRN hook)

    /**
     * Called by GrnService INSIDE the posting transaction. Locks the PO line,
     * validates remaining quantity and advances the PO status machine.
     */
    @Transactional
    public void recordReceipt(UUID poLineId, BigDecimal qty, String grnNumber) {
        if (qty == null || qty.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Receipt quantity must be positive");
        }
        PurchaseOrderLine line = lines.lockById(poLineId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("PO line not found"));
        BigDecimal remaining = line.getOrderedQty().subtract(line.getReceivedQty());
        if (qty.compareTo(remaining) > 0) {
            throw new ApiExceptions.ValidationException(
                    "Over-receipt: remaining quantity on " + line.getSku() + " is " + remaining +
                    " (ordered " + line.getOrderedQty() + ", already received " + line.getReceivedQty() +
                    "). Excess receiving requires an authorized amendment to the PO.");
        }
        line.setReceivedQty(line.getReceivedQty().add(qty));
        lines.save(line);
        PurchaseOrder po = orders.findById(line.getPoId())
                .orElseThrow(() -> new IllegalStateException("PO missing for line"));
        boolean anyPartial = false;
        boolean allFull = true;
        for (PurchaseOrderLine l : lines.findByPoIdOrderByLineNoAsc(po.getId())) {
            if (l.getReceivedQty().signum() == 0) allFull = false;
            else if (l.getReceivedQty().compareTo(l.getOrderedQty()) < 0) { anyPartial = true; allFull = false; }
        }
        if (allFull) {
            po.setStatus(PurchaseOrder.ST_FULLY_RECEIVED);
        } else if (anyPartial || line.getReceivedQty().signum() > 0) {
            po.setStatus(PurchaseOrder.ST_PARTIALLY_RECEIVED);
        }
        orders.save(po);
        audit.record("PO_GOODS_RECEIVED", "PURCHASE_ORDER", po.getId(),
                Map.of("poNumber", po.getPoNumber(), "sku", line.getSku(), "qty", qty,
                        "grnNumber", grnNumber, "poStatus", po.getStatus()));
    }

    /** Remaining qty for a PO line (used by GRN scaffolding + returns). */
    @Transactional(readOnly = true)
    public BigDecimal remainingForLine(UUID poLineId) {
        PurchaseOrderLine l = lines.findById(poLineId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("PO line not found"));
        return l.getOrderedQty().subtract(l.getReceivedQty());
    }

    // ------------------------------------------------------------------ reads

    public Page<PurchaseOrder> search(String status, UUID supplierId, String q, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return orders.search(companyId, blankToNull(status), supplierId, blankToNull(q),
                PageRequest.of(page, Math.min(size, 100)));
    }

    public PurchaseOrder require(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        PurchaseOrder po = orders.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Purchase order not found"));
        if (!po.getCompanyId().equals(companyId)) {
            throw new ApiExceptions.NotFoundException("Purchase order not found");
        }
        return po;
    }

    @Transactional(readOnly = true)
    public PurchaseDtos.PoView view(UUID id) {
        PurchaseOrder po = require(id);
        List<PurchaseDtos.PoLineView> ls = new ArrayList<>();
        BigDecimal totalOrdered = BigDecimal.ZERO;
        BigDecimal totalReceived = BigDecimal.ZERO;
        for (PurchaseOrderLine l : lines.findByPoIdOrderByLineNoAsc(id)) {
            totalOrdered = totalOrdered.add(l.getOrderedQty());
            totalReceived = totalReceived.add(l.getReceivedQty());
            ls.add(new PurchaseDtos.PoLineView(l.getId(), l.getLineNo(), l.getProductId(),
                    l.getVariantId(), l.getSku(), l.getArticle(), l.getSizeValue(), l.getOrigin(),
                    l.getPackaging(), l.getUnit(), l.getOrderedQty(), l.getReceivedQty(),
                    l.getOrderedQty().subtract(l.getReceivedQty()), l.getUnitPrice(),
                    l.getDiscountPercent(), l.getTaxRatePercent(), l.getLineTotal()));
        }
        var supplier = suppliers.get(po.getSupplierId());
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, po.getWarehouseId());
        List<PurchaseDtos.PoApprovalView> aps = approvals.findByPoIdOrderByActedAtAsc(id).stream()
                .map(a -> new PurchaseDtos.PoApprovalView(a.getId(), a.getAction(), a.getComment(),
                        a.getActorName(), a.getActedAt()))
                .toList();
        return new PurchaseDtos.PoView(po.getId(), po.getPoNumber(), po.getSupplierId(),
                supplier != null ? supplier.code() : null,
                supplier != null ? supplier.name() : null,
                po.getWarehouseId(), warehouseCode, po.getStatus(), po.getOrderDate(),
                po.getExpectedDelivery(), po.getSupplierRefNo(), po.getOrigin(), po.getCurrency(),
                po.getPaymentTerms(), po.getDeliveryTerms(), po.getNotes(),
                po.getSubtotal(), po.getDiscountTotal(), po.getTaxTotal(), po.getGrandTotal(),
                totalOrdered, totalReceived, po.getVersion(), ls, aps);
    }

    // -------------------------------------------------------------- internals

    private void replaceLines(PurchaseOrder po, List<PurchaseDtos.PoLineRequest> req) {
        if (!List.of(PurchaseOrder.ST_DRAFT, PurchaseOrder.ST_REJECTED).contains(po.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Lines can only be edited in DRAFT or REJECTED state (current: " + po.getStatus() + ")");
        }
        lines.deleteAll(lines.findByPoIdOrderByLineNoAsc(po.getId()));
        Set<UUID> seenVariants = new HashSet<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        int no = 1;
        for (PurchaseDtos.PoLineRequest lr : req) {
            support.validateQty(lr.orderedQty(), "orderedQty");
            if (lr.unitPrice() == null || lr.unitPrice().signum() < 0) {
                throw new ApiExceptions.ValidationException("unitPrice must be zero or positive");
            }
            if (!seenVariants.add(lr.variantId())) {
                throw new ApiExceptions.ValidationException("Duplicate variant in order lines");
            }
            var snap = support.requireVariantSnapshot(lr.variantId());
            BigDecimal disc = lr.discountPercent() == null ? BigDecimal.ZERO : lr.discountPercent();
            BigDecimal tax = lr.taxRatePercent() == null ? BigDecimal.ZERO : lr.taxRatePercent();
            if (disc.signum() < 0 || disc.compareTo(new BigDecimal("100")) > 0) {
                throw new ApiExceptions.ValidationException("discountPercent must be between 0 and 100");
            }
            if (tax.signum() < 0 || tax.compareTo(new BigDecimal("100")) > 0) {
                throw new ApiExceptions.ValidationException("taxRatePercent must be between 0 and 100");
            }
            String origin = lr.origin() != null ? lr.origin() : snap.origin();
            if (origin == null) {
                throw new ApiExceptions.ValidationException(
                        "Origin is required (product " + snap.productName() + " has none)");
            }

            PurchaseOrderLine l = new PurchaseOrderLine();
            l.setPoId(po.getId());
            l.setLineNo(no++);
            l.setProductId(snap.productId());
            l.setVariantId(lr.variantId());
            l.setSku(snap.sku());
            l.setArticle(snap.article());
            l.setSizeValue(snap.sizeValue());
            l.setOrigin(origin);
            l.setPackaging(lr.packaging() != null ? lr.packaging() : snap.packaging());
            l.setUnit(snap.unit());
            l.setOrderedQty(lr.orderedQty());
            l.setUnitPrice(lr.unitPrice());
            l.setDiscountPercent(disc);
            l.setTaxRatePercent(tax);

            BigDecimal gross = lr.orderedQty().multiply(lr.unitPrice()).setScale(4, RoundingMode.HALF_UP);
            BigDecimal discAmt = gross.multiply(disc).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
            BigDecimal net = gross.subtract(discAmt);
            BigDecimal taxAmt = net.multiply(tax).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
            l.setLineTotal(net.add(taxAmt));
            lines.save(l);

            subtotal = subtotal.add(gross);
            discountTotal = discountTotal.add(discAmt);
            taxTotal = taxTotal.add(taxAmt);
        }
        po.setSubtotal(subtotal);
        po.setDiscountTotal(discountTotal);
        po.setTaxTotal(taxTotal);
        po.setGrandTotal(subtotal.subtract(discountTotal).add(taxTotal));
        orders.save(po);
    }

    private void requireEditable(PurchaseOrder po) {
        if (!List.of(PurchaseOrder.ST_DRAFT, PurchaseOrder.ST_REJECTED).contains(po.getStatus())) {
            // approved orders are protected: amendments need cancel + recreate (audited)
            throw new ApiExceptions.ValidationException(
                    "Purchase order is " + po.getStatus() + " and can no longer be edited. " +
                    "Cancel it (if eligible) and create a new order, or use a PO amendment workflow.");
        }
    }

    private String deriveHeaderOrigin(List<PurchaseDtos.PoLineRequest> lines) {
        Set<String> origins = new HashSet<>();
        for (PurchaseDtos.PoLineRequest lr : lines) {
            var snap = support.requireVariantSnapshot(lr.variantId());
            origins.add(lr.origin() != null ? lr.origin() : snap.origin());
        }
        if (origins.remove(null)) origins.add("OTHER");
        return origins.size() == 1 ? origins.iterator().next() : null;
    }

    private void record(PurchaseOrder po, String action, String comment) {
        var actor = SecurityUtils.currentUser();
        PurchaseOrderApproval a = new PurchaseOrderApproval();
        a.setPoId(po.getId());
        a.setAction(action);
        a.setComment(comment);
        if (actor != null) {
            a.setActorId(actor.userId());
            a.setActorName(actor.fullName());
        }
        approvals.save(a);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
