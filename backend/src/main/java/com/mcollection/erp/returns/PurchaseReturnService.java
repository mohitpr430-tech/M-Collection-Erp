package com.mcollection.erp.returns;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.costing.CostingService;
import com.mcollection.erp.grn.GoodsReceipt;
import com.mcollection.erp.grn.GoodsReceiptLine;
import com.mcollection.erp.grn.GoodsReceiptLineRepository;
import com.mcollection.erp.grn.GoodsReceiptRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.supplier.SupplierService;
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
 * Purchase returns: goods go back to the supplier OUT of SELLABLE stock at the
 * receipt shelf, valuation is reversed at the current weighted-average cost
 * (approved policy), and a supplier credit-note REFERENCE is created. Posted
 * returns are immutable — corrections are new returns/reversals.
 */
@Service
public class PurchaseReturnService {

    private final PurchaseReturnRepository returns;
    private final PurchaseReturnLineRepository lines;
    private final SupplierCreditNoteRepository creditNotes;
    private final SupplierCreditNoteLineRepository creditNoteLines;
    private final GoodsReceiptRepository grns;
    private final GoodsReceiptLineRepository grnLines;
    private final SupplierService suppliers;
    private final StockPostingService stock;
    private final CostingService costing;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;
    private final JdbcTemplate jdbc;

    public PurchaseReturnService(PurchaseReturnRepository returns,
                                 PurchaseReturnLineRepository lines,
                                 SupplierCreditNoteRepository creditNotes,
                                 SupplierCreditNoteLineRepository creditNoteLines,
                                 GoodsReceiptRepository grns, GoodsReceiptLineRepository grnLines,
                                 SupplierService suppliers, StockPostingService stock,
                                 CostingService costing, CompanyRepository companies,
                                 DocNumberService docNumbers, IdempotencyService idempotency,
                                 AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.returns = returns;
        this.lines = lines;
        this.creditNotes = creditNotes;
        this.creditNoteLines = creditNoteLines;
        this.grns = grns;
        this.grnLines = grnLines;
        this.suppliers = suppliers;
        this.stock = stock;
        this.costing = costing;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
    }

    // ------------------------------------------------------------------ workflow

    @Transactional
    public ReturnDtos.ReturnView create(ReturnDtos.ReturnCreateRequest req) {
        if (!PurchaseReturn.REASONS.contains(req.reasonCode())) {
            throw new ApiExceptions.ValidationException("reasonCode must be one of " + PurchaseReturn.REASONS);
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one return line is required");
        }
        GoodsReceipt grn = grns.findById(req.grnId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("GRN not found"));
        if (!grn.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("GRN not found");
        }
        if (!GoodsReceipt.ST_POSTED.equals(grn.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Returns are only possible against POSTED GRNs (current: " + grn.getStatus() + ")");
        }
        var actor = SecurityUtils.requireUser();

        PurchaseReturn r = new PurchaseReturn();
        r.setCompanyId(grn.getCompanyId());
        r.setReturnNo(docNumbers.next("PRET"));
        r.setSupplierId(grn.getSupplierId());
        r.setGrnId(grn.getId());
        r.setReasonCode(req.reasonCode());
        r.setReasonNote(req.reasonNote());
        r.setRequestedBy(actor.userId());
        r = returns.save(r);

        for (ReturnDtos.ReturnLineRequest lr : req.lines()) {
            GoodsReceiptLine gl = grnLines.findById(lr.grnLineId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException("GRN line not found"));
            if (!gl.getGrnId().equals(grn.getId())) {
                throw new ApiExceptions.ValidationException("GRN line does not belong to this GRN");
            }
            BigDecimal eligible = gl.getAcceptedQty()
                    .subtract(lines.sumReturnedForGrnLine(gl.getId()));
            if (eligible.signum() <= 0) {
                throw new ApiExceptions.ValidationException(
                        "Nothing eligible to return for " + gl.getSku() +
                        " (accepted " + gl.getAcceptedQty() + " minus previous returns)");
            }
            if (lr.qty().signum() <= 0 || lr.qty().compareTo(eligible) > 0) {
                throw new ApiExceptions.ValidationException(
                        "Return qty for " + gl.getSku() + " must be between 0 and eligible " +
                        eligible + " (accepted " + gl.getAcceptedQty() + ", already returned/queued " +
                        gl.getAcceptedQty().subtract(eligible) + ")");
            }
            PurchaseReturnLine l = new PurchaseReturnLine();
            l.setReturnId(r.getId());
            l.setGrnLineId(gl.getId());
            l.setVariantId(gl.getVariantId());
            l.setShelfLocationId(gl.getShelfLocationId());
            l.setQty(lr.qty());
            l.setReasonCode(lr.reasonCode() != null ? lr.reasonCode() : req.reasonCode());
            lines.save(l);
        }
        audit.record("PURCHASE_RETURN_CREATED", "PURCHASE_RETURN", r.getId(),
                Map.of("returnNo", r.getReturnNo(), "grnNumber", grnNumber(grn.getId()),
                        "lines", req.lines().size()));
        return view(r.getId());
    }

    @Transactional
    public ReturnDtos.ReturnView approve(UUID id) {
        PurchaseReturn r = require(id);
        if (!PurchaseReturn.ST_DRAFT.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only DRAFT returns can be approved (current: " + r.getStatus() + ")");
        }
        r.setStatus(PurchaseReturn.ST_APPROVED);
        r.setApprovedBy(SecurityUtils.requireUser().userId());
        r.setApprovedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("PURCHASE_RETURN_APPROVED", "PURCHASE_RETURN", id,
                Map.of("returnNo", r.getReturnNo()));
        return view(id);
    }

    /**
     * Post the return: one transaction — stock out (SELLABLE only, from the
     * receipt shelf), valuation reversal at current WAC, layer reduction,
     * origin decrement, credit-note reference + supplier balance entry.
     */
    @Transactional
    public ReturnDtos.ReturnView post(UUID id, String idemKey) {
        idempotency.claim("PURCHASE_RETURN_POST", id + "|" + idemKey);
        PurchaseReturn r = returns.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Return not found");
        }
        if (PurchaseReturn.ST_POSTED.equals(r.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Return " + r.getReturnNo() + " is already posted");
        }
        if (!PurchaseReturn.ST_APPROVED.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Return must be APPROVED before posting (current: " + r.getStatus() + ")");
        }
        List<PurchaseReturnLine> rls = lines.findByReturnIdOrderByCreatedAtAsc(id);
        if (rls.isEmpty()) {
            throw new ApiExceptions.ValidationException("Return has no lines");
        }
        GoodsReceipt grn = grns.findById(r.getGrnId())
                .orElseThrow(() -> new IllegalStateException("Original GRN missing"));
        var actor = SecurityUtils.requireUser();

        SupplierCreditNote cn = null;
        BigDecimal cnTotal = BigDecimal.ZERO;

        for (PurchaseReturnLine l : rls) {
            GoodsReceiptLine gl = grnLines.findById(l.getGrnLineId())
                    .orElseThrow(() -> new IllegalStateException("GRN line missing"));
            // 1. stock out of SELLABLE at the receipt shelf (validates availability)
            stock.postRemove(grn.getWarehouseId(), l.getShelfLocationId(), l.getVariantId(),
                    StockPostingService.SELLABLE, l.getQty(), "PURCHASE_RETURN", r.getReturnNo(),
                    "Return to supplier: " + r.getReasonCode());
            // 2. valuation reversal at current WAC + layer reduction (traceability)
            BigDecimal rate = costing.applyReturn(l.getVariantId(), l.getQty(), r.getId(),
                    r.getReturnNo(), List.of(gl.getId()));
            l.setUnitCost(rate);
            lines.save(l);
            costing.bumpOriginReturned(l.getVariantId(), grnOrigin(gl), l.getQty());
            cnTotal = cnTotal.add(l.getQty().multiply(rate).setScale(4, RoundingMode.HALF_UP));
        }

        // 3. supplier credit-note reference + signed balance entry
        cn = new SupplierCreditNote();
        cn.setCompanyId(r.getCompanyId());
        cn.setCreditNoteNo(docNumbers.next("SCN"));
        cn.setSupplierId(r.getSupplierId());
        cn.setReturnId(r.getId());
        cn.setAmount(cnTotal);
        cn.setNotes("Auto-created from purchase return " + r.getReturnNo());
        cn.setCreatedBy(actor.userId());
        cn = creditNotes.save(cn);
        for (PurchaseReturnLine l : rls) {
            SupplierCreditNoteLine cl = new SupplierCreditNoteLine();
            cl.setCreditNoteId(cn.getId());
            cl.setVariantId(l.getVariantId());
            cl.setQty(l.getQty());
            cl.setUnitRate(l.getUnitCost());
            cl.setAmount(l.getQty().multiply(l.getUnitCost()).setScale(4, RoundingMode.HALF_UP));
            creditNoteLines.save(cl);
        }
        jdbc.update("""
                INSERT INTO supplier_balance_transactions
                    (company_id, supplier_id, txn_type, amount, reference_type, reference_id, txn_date, notes, created_by)
                VALUES (?, ?, 'CREDIT_NOTE', ?, 'SUPPLIER_CREDIT_NOTE', ?, CURRENT_DATE, ?, ?)
                """, r.getCompanyId(), r.getSupplierId(), cnTotal.negate(), cn.getId(),
                "Credit note " + cn.getCreditNoteNo() + " (return " + r.getReturnNo() + ")",
                actor.userId());

        r.setStatus(PurchaseReturn.ST_POSTED);
        r.setPostedBy(actor.userId());
        r.setPostedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("PURCHASE_RETURN_POSTED", "PURCHASE_RETURN", id,
                Map.of("returnNo", r.getReturnNo(), "creditNoteNo", cn.getCreditNoteNo(),
                        "creditAmount", cnTotal, "grnNumber", grnNumber(grn.getId())));
        // Phase 7: AP reduced by the credit note; inventory reversed at the WAC rate
        if (cnTotal.signum() > 0) {
            accountingEvents.record("PURCHASE_RETURN", r.getId(), "POSTED", Map.of(
                    "returnNo", r.getReturnNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "amount", cnTotal.toPlainString(),
                    "supplierId", r.getSupplierId().toString(),
                    "ref", cn.getCreditNoteNo(),
                    "narration", "Purchase return " + r.getReturnNo()
                            + " (credit note " + cn.getCreditNoteNo() + ")"));
        }
        return view(id);
    }

    // -------------------------------------------------------------------- reads

    public Page<PurchaseReturn> search(String status, UUID supplierId, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return returns.search(companyId, status == null || status.isBlank() ? null : status,
                supplierId, PageRequest.of(page, Math.min(size, 100)));
    }

    public PurchaseReturn require(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        PurchaseReturn r = returns.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
        if (!r.getCompanyId().equals(companyId)) {
            throw new ApiExceptions.NotFoundException("Return not found");
        }
        return r;
    }

    @Transactional(readOnly = true)
    public ReturnDtos.ReturnView view(UUID id) {
        PurchaseReturn r = require(id);
        var supplier = suppliers.get(r.getSupplierId());
        String grnNumber = grnNumber(r.getGrnId());
        List<ReturnDtos.ReturnLineView> ls = new ArrayList<>();
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalValue = BigDecimal.ZERO;
        for (PurchaseReturnLine l : lines.findByReturnIdOrderByCreatedAtAsc(id)) {
            totalQty = totalQty.add(l.getQty());
            totalValue = totalValue.add(l.getQty().multiply(l.getUnitCost()).setScale(4, RoundingMode.HALF_UP));
            String shelfCode = jdbc.queryForObject(
                    "SELECT code FROM warehouse_locations WHERE id = ?", String.class, l.getShelfLocationId());
            ls.add(new ReturnDtos.ReturnLineView(l.getId(), l.getGrnLineId(), l.getVariantId(),
                    jdbc.queryForObject("SELECT sku FROM goods_receipt_lines WHERE id = ?",
                            String.class, l.getGrnLineId()),
                    l.getShelfLocationId(), shelfCode, l.getQty(), l.getUnitCost(), l.getReasonCode()));
        }
        return new ReturnDtos.ReturnView(r.getId(), r.getReturnNo(), r.getSupplierId(),
                supplier != null ? supplier.code() : null, supplier != null ? supplier.name() : null,
                r.getGrnId(), grnNumber, r.getStatus(), r.getReasonCode(), r.getReasonNote(),
                totalQty, totalValue, r.getPostedAt(), r.getVersion(), ls);
    }

    @Transactional(readOnly = true)
    public Page<SupplierCreditNote> creditNotes(String status, UUID supplierId, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return creditNotes.search(companyId, supplierId,
                status == null || status.isBlank() ? null : status,
                PageRequest.of(page, Math.min(size, 100)));
    }

    // -------------------------------------------------------------- internals

    private String grnNumber(UUID grnId) {
        return jdbc.queryForObject("SELECT grn_number FROM goods_receipts WHERE id = ?",
                String.class, grnId);
    }

    private String grnOrigin(GoodsReceiptLine gl) {
        // origin of the returned goods = PO line origin (snapshot at ordering)
        String o = jdbc.queryForObject(
                "SELECT origin FROM purchase_order_lines WHERE id = ?", String.class, gl.getPoLineId());
        return o == null ? "OTHER" : o;
    }
}
