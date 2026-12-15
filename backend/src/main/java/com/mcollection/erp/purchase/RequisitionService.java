package com.mcollection.erp.purchase;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.supplier.SupplierService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class RequisitionService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_SUBMITTED = "SUBMITTED";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CONVERTED = "CONVERTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public static final List<String> PRIORITIES = List.of("LOW", "NORMAL", "HIGH", "URGENT");

    private final PurchaseRequisitionRepository requisitions;
    private final PurchaseRequisitionLineRepository lines;
    private final PurchaseSupport support;
    private final SupplierService suppliers;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public RequisitionService(PurchaseRequisitionRepository requisitions,
                              PurchaseRequisitionLineRepository lines, PurchaseSupport support,
                              SupplierService suppliers, CompanyRepository companies,
                              DocNumberService docNumbers, AuditService audit, JdbcTemplate jdbc) {
        this.requisitions = requisitions;
        this.lines = lines;
        this.support = support;
        this.suppliers = suppliers;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Transactional
    public PurchaseDtos.RequisitionView create(PurchaseDtos.RequisitionCreateRequest req) {
        if (!PRIORITIES.contains(req.priority())) {
            throw new ApiExceptions.ValidationException("priority must be one of " + PRIORITIES);
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one line is required");
        }
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.requireUser();

        PurchaseRequisition r = new PurchaseRequisition();
        r.setCompanyId(companyId);
        r.setRequisitionNo(docNumbers.next("REQ"));
        r.setPriority(req.priority());
        r.setExpectedDate(req.expectedDate());
        r.setNotes(req.notes());
        r.setRequestedBy(actor.userId());
        r = requisitions.save(r);

        Set<UUID> seenVariants = new HashSet<>();
        for (PurchaseDtos.RequisitionLineRequest lr : req.lines()) {
            if (!seenVariants.add(lr.variantId())) {
                throw new ApiExceptions.ValidationException(
                        "Duplicate variant in requisition lines: " + lr.variantId());
            }
            support.validateQty(lr.requestedQty(), "requestedQty");
            if (lr.preferredSupplierId() != null) {
                suppliers.requireSupplier(lr.preferredSupplierId()); // tenant + existence check
            }
            PurchaseRequisitionLine l = new PurchaseRequisitionLine();
            l.setRequisitionId(r.getId());
            l.setVariantId(lr.variantId());
            l.setProductId(support.requireVariantSnapshot(lr.variantId()).productId());
            l.setRequestedQty(lr.requestedQty());
            l.setPreferredSupplierId(lr.preferredSupplierId());
            if (lr.expectedUnitPrice() != null && lr.expectedUnitPrice().signum() < 0) {
                throw new ApiExceptions.ValidationException("expectedUnitPrice cannot be negative");
            }
            l.setExpectedUnitPrice(lr.expectedUnitPrice());
            l.setLineNotes(lr.lineNotes());
            lines.save(l);
        }
        audit.record("REQUISITION_CREATED", "PURCHASE_REQUISITION", r.getId(),
                Map.of("requisitionNo", r.getRequisitionNo(), "lines", req.lines().size()));
        return view(r.getId());
    }

    @Transactional
    public PurchaseDtos.RequisitionView update(UUID id, Long version, PurchaseDtos.RequisitionCreateRequest req) {
        PurchaseRequisition r = require(id);
        if (!STATUS_DRAFT.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT requisitions can be edited");
        }
        if (version != null && r.getVersion() != version) {
            throw new ApiExceptions.ConflictException("Requisition was modified by someone else — reload");
        }
        if (!PRIORITIES.contains(req.priority())) {
            throw new ApiExceptions.ValidationException("priority must be one of " + PRIORITIES);
        }
        r.setPriority(req.priority());
        r.setExpectedDate(req.expectedDate());
        r.setNotes(req.notes());
        requisitions.save(r);
        lines.deleteByRequisitionId(id);
        Set<UUID> seen = new HashSet<>();
        for (PurchaseDtos.RequisitionLineRequest lr : req.lines()) {
            if (!seen.add(lr.variantId())) {
                throw new ApiExceptions.ValidationException("Duplicate variant in requisition lines");
            }
            support.validateQty(lr.requestedQty(), "requestedQty");
            PurchaseRequisitionLine l = new PurchaseRequisitionLine();
            l.setRequisitionId(id);
            l.setVariantId(lr.variantId());
            l.setProductId(support.requireVariantSnapshot(lr.variantId()).productId());
            l.setRequestedQty(lr.requestedQty());
            l.setPreferredSupplierId(lr.preferredSupplierId());
            l.setExpectedUnitPrice(lr.expectedUnitPrice());
            l.setLineNotes(lr.lineNotes());
            lines.save(l);
        }
        audit.record("REQUISITION_UPDATED", "PURCHASE_REQUISITION", id,
                Map.of("requisitionNo", r.getRequisitionNo()));
        return view(id);
    }

    @Transactional
    public PurchaseDtos.RequisitionView submit(UUID id) {
        PurchaseRequisition r = require(id);
        transition(r, STATUS_DRAFT, STATUS_SUBMITTED, "REQUISITION_SUBMITTED", null);
        r.setSubmittedBy(SecurityUtils.requireUser().userId());
        r.setSubmittedAt(OffsetDateTime.now());
        requisitions.save(r);
        return view(id);
    }

    @Transactional
    public PurchaseDtos.RequisitionView approve(UUID id) {
        PurchaseRequisition r = require(id);
        transition(r, STATUS_SUBMITTED, STATUS_APPROVED, "REQUISITION_APPROVED", null);
        r.setApprovedBy(SecurityUtils.requireUser().userId());
        r.setApprovedAt(OffsetDateTime.now());
        requisitions.save(r);
        return view(id);
    }

    @Transactional
    public PurchaseDtos.RequisitionView reject(UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A rejection reason is required");
        }
        PurchaseRequisition r = require(id);
        transition(r, STATUS_SUBMITTED, STATUS_REJECTED, "REQUISITION_REJECTED", reason);
        r.setRejectionReason(reason);
        requisitions.save(r);
        return view(id);
    }

    @Transactional
    public PurchaseDtos.RequisitionView cancel(UUID id, String reason) {
        PurchaseRequisition r = require(id);
        if (!List.of(STATUS_DRAFT, STATUS_SUBMITTED, STATUS_APPROVED).contains(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Requisition in status " + r.getStatus() + " cannot be cancelled");
        }
        String from = r.getStatus();
        r.setStatus(STATUS_CANCELLED);
        r.setCancelledReason(reason);
        requisitions.save(r);
        audit.record("REQUISITION_CANCELLED", "PURCHASE_REQUISITION", id,
                Map.of("requisitionNo", r.getRequisitionNo(), "from", from,
                        "reason", reason == null ? "" : reason));
        return view(id);
    }

    @Transactional
    public void markConverted(UUID id, UUID poId) {
        PurchaseRequisition r = require(id);
        if (!STATUS_APPROVED.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException("Only APPROVED requisitions can be converted");
        }
        r.setStatus(STATUS_CONVERTED);
        r.setConvertedPoId(poId);
        requisitions.save(r);
        audit.record("REQUISITION_CONVERTED", "PURCHASE_REQUISITION", id,
                Map.of("requisitionNo", r.getRequisitionNo(), "poId", poId.toString()));
    }

    // ------------------------------------------------------------------ reads

    public Page<PurchaseRequisition> search(String status, String q, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return requisitions.search(companyId, blankToNull(status), blankToNull(q),
                PageRequest.of(page, Math.min(size, 100)));
    }

    public PurchaseRequisition require(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        PurchaseRequisition r = requisitions.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Requisition not found"));
        if (!r.getCompanyId().equals(companyId)) {
            throw new ApiExceptions.NotFoundException("Requisition not found");
        }
        return r;
    }

    public List<PurchaseRequisitionLine> linesOf(UUID requisitionId) {
        return lines.findByRequisitionIdOrderByCreatedAtAsc(requisitionId);
    }

    public PurchaseDtos.RequisitionView view(UUID id) {
        PurchaseRequisition r = require(id);
        String poNumber = null;
        if (r.getConvertedPoId() != null) {
            poNumber = jdbc.queryForObject(
                    "SELECT po_number FROM purchase_orders WHERE id = ?", String.class, r.getConvertedPoId());
        }
        List<PurchaseDtos.RequisitionLineView> ls = new ArrayList<>();
        for (PurchaseRequisitionLine l : linesOf(id)) {
            var snap = support.requireVariantSnapshot(l.getVariantId());
            String supplierName = null;
            if (l.getPreferredSupplierId() != null) {
                var s = suppliers.get(l.getPreferredSupplierId());
                supplierName = s != null ? s.name() : null;
            }
            ls.add(new PurchaseDtos.RequisitionLineView(l.getId(), l.getProductId(), l.getVariantId(),
                    snap.sku(), snap.productName(), snap.sizeValue(), l.getRequestedQty(),
                    l.getPreferredSupplierId(), supplierName, l.getExpectedUnitPrice(), l.getLineNotes()));
        }
        String requestedByName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getRequestedBy());
        return new PurchaseDtos.RequisitionView(r.getId(), r.getRequisitionNo(), r.getStatus(),
                r.getPriority(), requestedByName, r.getExpectedDate(), r.getNotes(),
                r.getSubmittedAt(), r.getApprovedAt(), r.getRejectionReason(), r.getConvertedPoId(),
                poNumber, r.getVersion(), ls);
    }

    // -------------------------------------------------------------- internals

    private void transition(PurchaseRequisition r, String from, String to, String auditAction, String reason) {
        if (!from.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Requisition must be " + from + " (current: " + r.getStatus() + ")");
        }
        r.setStatus(to);
        audit.record(auditAction, "PURCHASE_REQUISITION", r.getId(),
                Map.of("requisitionNo", r.getRequisitionNo(), "from", from, "to", to,
                        "reason", reason == null ? "" : reason));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
