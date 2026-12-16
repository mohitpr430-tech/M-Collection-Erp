package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wholesale returns + credit notes — mirrors the proven Phase 4 return
 * architecture against wholesale invoices: eligibility-capped lines,
 * condition-based restock at the original fulfillment location, approval
 * (recording refund method/reference), posting issues RETURN_TO_STOCK
 * movements and issues exactly one credit note per return which reduces the
 * invoice outstanding (capped). Original invoices and ledger rows are never edited.
 */
@Service
public class WholesaleReturnService {

    private final WholesaleReturnRepository returns;
    private final WholesaleReturnItemRepository lines;
    private final WholesaleInvoiceRepository invoices;
    private final WholesaleInvoiceItemRepository invoiceItems;
    private final WholesaleCreditNoteRepository creditNotes;
    private final WholesaleFulfillmentItemRepository fulfillmentItems;
    private final CustomerRepository customers;
    private final StockPostingService stock;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;
    private final com.mcollection.erp.costing.CostingService costing;
    private final JdbcTemplate jdbc;

    public WholesaleReturnService(WholesaleReturnRepository returns, WholesaleReturnItemRepository lines,
                                  WholesaleInvoiceRepository invoices, WholesaleInvoiceItemRepository invoiceItems,
                                  WholesaleCreditNoteRepository creditNotes,
                                  WholesaleFulfillmentItemRepository fulfillmentItems,
                                  CustomerRepository customers, StockPostingService stock,
                                  PosQueryService posQueries, CompanyRepository companies,
                                  DocNumberService docNumbers, IdempotencyService idempotency,
                                  AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents, com.mcollection.erp.costing.CostingService costing) {
        this.returns = returns;
        this.lines = lines;
        this.invoices = invoices;
        this.invoiceItems = invoiceItems;
        this.creditNotes = creditNotes;
        this.fulfillmentItems = fulfillmentItems;
        this.customers = customers;
        this.stock = stock;
        this.posQueries = posQueries;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
        this.costing = costing;
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public WholesaleDtos.WReturnView create(UUID invoiceId, WholesaleDtos.WReturnCreateRequest req) {
        SecurityUtils.requirePermission(Permissions.WHOLESALE_RETURN_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        WholesaleInvoice invoice = invoices.findByIdAndCompanyId(invoiceId, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));
        if (!WholesaleInvoice.ST_COMPLETED.equals(invoice.getStatus())) {
            throw new ApiExceptions.ValidationException("Only COMPLETED invoices can be returned against");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one return line is required");
        }
        Customer customer = customers.findById(invoice.getCustomerId()).orElseThrow();
        var actor = SecurityUtils.requireUser();

        WholesaleReturn r = new WholesaleReturn();
        r.setCompanyId(companyId);
        r.setReturnNo(docNumbers.next("SRET"));
        r.setInvoiceId(invoice.getId());
        r.setCustomerId(customer.getId());
        r.setWarehouseId(warehouseFor(invoice));
        r.setReason(req.reason());
        r.setRequestedBy(actor.userId());
        r = returns.save(r);

        BigDecimal refundTotal = BigDecimal.ZERO;
        for (WholesaleDtos.WReturnLineRequest lr : req.lines()) {
            WholesaleInvoiceItem ii = invoiceItems.findById(lr.invoiceItemId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Invoice line not found"));
            if (!ii.getInvoiceId().equals(invoice.getId())) {
                throw new ApiExceptions.ValidationException("Invoice line does not belong to this invoice");
            }
            if (!List.of("RESALABLE", "DAMAGED", "REJECTED").contains(lr.condition())) {
                throw new ApiExceptions.ValidationException("condition must be RESALABLE, DAMAGED or REJECTED");
            }
            BigDecimal returned = returnedFor(ii.getId());
            BigDecimal eligible = ii.getQty().subtract(returned);
            if (lr.qty() == null || lr.qty().signum() <= 0 || lr.qty().compareTo(eligible) > 0) {
                throw new ApiExceptions.ValidationException(
                        "Return qty for " + ii.getSku() + " must be between 0 and eligible " + eligible
                        + " (invoiced " + ii.getQty() + ", already returned/queued " + returned + ")");
            }
            BigDecimal effectiveUnit = ii.getQty().signum() == 0 ? BigDecimal.ZERO
                    : ii.getLineTotal().divide(ii.getQty(), 4, RoundingMode.HALF_UP);
            WholesaleReturnItem li = lines.findByReturnIdOrderByCreatedAtAsc(r.getId()).stream()
                    .filter(x -> x.getInvoiceItemId().equals(ii.getId()) && x.getCondition().equals(lr.condition()))
                    .findFirst().orElse(null);
            if (li == null) {
                li = new WholesaleReturnItem();
                li.setReturnId(r.getId());
                li.setInvoiceItemId(ii.getId());
                li.setVariantId(ii.getVariantId());
                li.setCondition(lr.condition());
                li.setUnitRate(effectiveUnit);
                li.setReasonCode(lr.reasonCode());
                li.setQty(lr.qty());
            } else {
                li.setQty(li.getQty().add(lr.qty()));
            }
            lines.save(li);
            refundTotal = refundTotal.add(lr.qty().multiply(li.getUnitRate()).setScale(4, RoundingMode.HALF_UP));
        }
        r.setRefundAmount(refundTotal);
        returns.save(r);
        audit.record("WHOLESALE_RETURN_CREATED", "WHOLESALE_RETURN", r.getId(),
                Map.of("returnNo", r.getReturnNo(), "invoiceNo", invoice.getInvoiceNo(),
                        "refundAmount", refundTotal));
        return view(r.getId());
    }

    private UUID warehouseFor(WholesaleInvoice invoice) {
        // warehouse of the originating order, else WH01
        if (invoice.getOrderId() != null) {
            List<UUID> ids = jdbc.query("""
                    SELECT warehouse_id::text FROM wholesale_sales_orders WHERE id = ?::uuid
                    """, (rs, i) -> UUID.fromString(rs.getString("warehouse_id")), invoice.getOrderId());
            if (!ids.isEmpty()) return ids.get(0);
        }
        return jdbc.queryForObject(
                "SELECT id FROM warehouses WHERE company_id = ?::uuid AND code = 'WH01'", UUID.class,
                invoice.getCompanyId());
    }

    private BigDecimal returnedFor(UUID invoiceItemId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(ri.qty), 0) FROM wholesale_return_items ri
                JOIN wholesale_returns r ON r.id = ri.return_id
                WHERE ri.invoice_item_id = ?::uuid AND r.status IN ('DRAFT','APPROVED','POSTED')
                """, BigDecimal.class, invoiceItemId);
        return v == null ? BigDecimal.ZERO : v;
    }

    // ----------------------------------------------------------------- approve

    @Transactional
    public WholesaleDtos.WReturnView approve(UUID id, String refundMethod, String refundReference) {
        SecurityUtils.requirePermission(Permissions.WHOLESALE_RETURN_APPROVE);
        WholesaleReturn r = require(id);
        if (!WholesaleReturn.ST_DRAFT.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only DRAFT returns can be approved (current: " + r.getStatus() + ")");
        }
        var actor = SecurityUtils.requireUser();
        if (refundMethod != null && !refundMethod.isBlank()) {
            if (!List.of("CASH", "UPI", "BANK_TRANSFER", "CARD", "CREDIT_NOTE", "ADJUSTMENT").contains(refundMethod)) {
                throw new ApiExceptions.ValidationException("Invalid refund method");
            }
            r.setRefundMethod(refundMethod);
            r.setRefundReference(refundReference);
        }
        r.setStatus(WholesaleReturn.ST_APPROVED);
        r.setApprovedBy(actor.userId());
        r.setApprovedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("WHOLESALE_RETURN_APPROVED", "WHOLESALE_RETURN", id,
                Map.of("returnNo", r.getReturnNo(),
                        "refundMethod", r.getRefundMethod() == null ? "" : r.getRefundMethod()));
        return view(id);
    }

    // -------------------------------------------------------------------- post

    /**
     * Post the return: RETURN_TO_STOCK per condition at the original
     * fulfillment location, then issue exactly one credit note and apply it
     * against the invoice outstanding (capped). Idempotent via key.
     */
    @Transactional
    public WholesaleDtos.WReturnView post(UUID id, String idemKey) {
        idempotency.claim("WHOLESALE_RETURN_POST", id + "|" + (idemKey == null ? "" : idemKey));
        WholesaleReturn r = returns.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Return not found");
        }
        if (WholesaleReturn.ST_POSTED.equals(r.getStatus())) {
            throw new ApiExceptions.ConflictException("Return " + r.getReturnNo() + " is already posted");
        }
        if (!WholesaleReturn.ST_APPROVED.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Return must be APPROVED before posting (current: " + r.getStatus() + ")");
        }
        SecurityUtils.requirePermission(Permissions.CREDIT_NOTE_CREATE);
        if (r.getRefundMethod() == null) {
            throw new ApiExceptions.ValidationException(
                    "A refund method/reference must be recorded at approval before posting");
        }
        var actor = SecurityUtils.requireUser();
        WholesaleInvoice invoice = invoices.lockById(r.getInvoiceId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));

        for (WholesaleReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(id)) {
            UUID locationId = fulfillmentLocationFor(li.getInvoiceItemId(), li.getVariantId());
            if (locationId == null) {
                locationId = posQueries.returnLocation(li.getVariantId(), r.getWarehouseId());
            }
            String status = switch (li.getCondition()) {
                case "RESALABLE" -> StockPostingService.SELLABLE;
                case "DAMAGED" -> StockPostingService.DAMAGED;
                default -> StockPostingService.QUARANTINED;
            };
            stock.postAdd(r.getWarehouseId(), locationId, li.getVariantId(), status, li.getQty(),
                    "RETURN_TO_STOCK", r.getReturnNo(),
                    "Wholesale return " + r.getReturnNo() + " (" + li.getCondition() + ")", null, null);
        }

        // credit note: one per approved return (partial-unique in the schema)
        if (creditNotes.findByReturnIdAndStatusNot(id, "CANCELLED").isPresent()) {
            throw new ApiExceptions.ConflictException("A credit note already exists for this return");
        }
        BigDecimal taxAdjustment = refundTotalTaxPortion(r);
        BigDecimal amount = r.getRefundAmount();
        BigDecimal outstanding = invoice.outstanding();
        BigDecimal applied = amount.min(outstanding);
        WholesaleCreditNote cn = new WholesaleCreditNote();
        cn.setCompanyId(r.getCompanyId());
        cn.setCreditNo(docNumbers.next("CNT"));
        cn.setInvoiceId(invoice.getId());
        cn.setReturnId(r.getId());
        cn.setCustomerId(r.getCustomerId());
        cn.setAmount(amount);
        cn.setTaxAdjustment(taxAdjustment);
        cn.setStatus(applied.signum() > 0 ? WholesaleCreditNote.ST_APPLIED : WholesaleCreditNote.ST_ISSUED);
        cn.setReason(r.getReason());
        cn.setIssuedBy(actor.userId());
        cn = creditNotes.save(cn);
        if (applied.signum() > 0) {
            invoice.setCreditNoteTotal(invoice.getCreditNoteTotal().add(applied));
            invoices.save(invoice);
            cn.setAppliedAt(OffsetDateTime.now());
            creditNotes.save(cn);
        }
        // Phase 7: valuation restock at current WAC (mirrors RETURN_TO_STOCK movements)
        java.math.BigDecimal restockTotal = java.math.BigDecimal.ZERO;
        for (var rli : lines.findByReturnIdOrderByCreatedAtAsc(id)) {
            java.math.BigDecimal rate = costing.restockForReturn(rli.getVariantId(), rli.getQty(),
                    id, r.getReturnNo());
            restockTotal = restockTotal.add(rli.getQty().multiply(rate)
                    .setScale(4, java.math.RoundingMode.HALF_UP));
        }
        // Phase 7: sales-returns / output-tax reversal / AR credit note
        java.math.BigDecimal taxAdj = cn.getTaxAdjustment() == null
                ? java.math.BigDecimal.ZERO : cn.getTaxAdjustment();
        accountingEvents.record("WHOLESALE_CREDIT_NOTE", cn.getId(), "POSTED", Map.of(
                "creditNoteNo", cn.getCreditNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "subtotal", cn.getAmount().subtract(taxAdj).toPlainString(),
                "cgst", taxAdj.toPlainString(), "sgst", java.math.BigDecimal.ZERO.toPlainString(),
                "igst", java.math.BigDecimal.ZERO.toPlainString(),
                "total", cn.getAmount().toPlainString(),
                "cogs", restockTotal.toPlainString(),
                "ref", cn.getCreditNo(),
                "narration", "Credit note " + cn.getCreditNo() + " (return " + r.getReturnNo() + ")"));
        r.setStatus(WholesaleReturn.ST_POSTED);
        r.setCreditNoteId(cn.getId());
        r.setPostedBy(actor.userId());
        r.setPostedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("WHOLESALE_RETURN_POSTED", "WHOLESALE_RETURN", id,
                Map.of("returnNo", r.getReturnNo(), "creditNo", cn.getCreditNo(),
                        "amount", amount, "applied", applied,
                        "refundMethod", r.getRefundMethod()));
        return view(id);
    }

    private BigDecimal refundTotalTaxPortion(WholesaleReturn r) {
        BigDecimal tax = BigDecimal.ZERO;
        for (WholesaleReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(r.getId())) {
            WholesaleInvoiceItem ii = invoiceItems.findById(li.getInvoiceItemId()).orElse(null);
            if (ii == null) continue;
            BigDecimal unitTax = ii.getQty().signum() == 0 ? BigDecimal.ZERO
                    : ii.getCgst().add(ii.getSgst()).add(ii.getIgst()).divide(ii.getQty(), 4, RoundingMode.HALF_UP);
            tax = tax.add(unitTax.multiply(li.getQty()).setScale(4, RoundingMode.HALF_UP));
        }
        return tax;
    }

    /** Original fulfillment location for the invoice line (returns restock where goods shipped from). */
    private UUID fulfillmentLocationFor(UUID invoiceItemId, UUID variantId) {
        List<UUID> ids = jdbc.query("""
                SELECT fi.location_id::text FROM wholesale_fulfillment_items fi
                JOIN wholesale_sales_order_items oi ON oi.id = fi.order_item_id
                WHERE oi.id = (
                    SELECT i.order_item_id FROM wholesale_invoice_items i WHERE i.id = ?::uuid
                )
                ORDER BY fi.created_at DESC LIMIT 1
                """, (rs, i) -> UUID.fromString(rs.getString("location_id")), invoiceItemId);
        if (ids.isEmpty()) return null;
        return ids.get(0);
    }

    // ------------------------------------------------------------------- reads

    public WholesaleReturn require(UUID id) {
        return returns.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
    }

    public Page<WholesaleReturn> search(String status, UUID invoiceId, int page, int size) {
        return returns.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, invoiceId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    public List<WholesaleDtos.WReturnEligibilityRow> eligibility(UUID invoiceId) {
        WholesaleInvoice invoice = requireInvoice(invoiceId);
        List<WholesaleDtos.WReturnEligibilityRow> out = new ArrayList<>();
        for (WholesaleInvoiceItem ii : invoiceItems.findByInvoiceIdOrderByLineNoAsc(invoice.getId())) {
            BigDecimal returned = returnedFor(ii.getId());
            out.add(new WholesaleDtos.WReturnEligibilityRow(ii.getId(), ii.getVariantId(), ii.getSku(),
                    ii.getProductName(), ii.getQty(), returned,
                    ii.getQty().subtract(returned), ii.getUnitPrice()));
        }
        return out;
    }

    private WholesaleInvoice requireInvoice(UUID id) {
        return invoices.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));
    }

    public WholesaleDtos.WReturnView view(UUID id) {
        return view(require(id));
    }

    private WholesaleDtos.WReturnView view(WholesaleReturn r) {
        String invoiceNo = jdbc.queryForObject(
                "SELECT invoice_no FROM wholesale_invoices WHERE id = ?", String.class, r.getInvoiceId());
        String customerName = jdbc.queryForObject(
                "SELECT business_name FROM customers WHERE id = ?", String.class, r.getCustomerId());
        String requestedByName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getRequestedBy());
        String approvedByName = r.getApprovedBy() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getApprovedBy());
        String creditNo = r.getCreditNoteId() == null ? null : jdbc.queryForObject(
                "SELECT credit_no FROM wholesale_credit_notes WHERE id = ?", String.class, r.getCreditNoteId());
        List<WholesaleDtos.WReturnItemView> items = new ArrayList<>();
        for (WholesaleReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(r.getId())) {
            WholesaleInvoiceItem ii = invoiceItems.findById(li.getInvoiceItemId()).orElse(null);
            items.add(new WholesaleDtos.WReturnItemView(li.getId(), li.getInvoiceItemId(), li.getVariantId(),
                    ii == null ? "?" : ii.getSku(), ii == null ? "?" : ii.getProductName(),
                    li.getQty(), li.getCondition(), li.getUnitRate(), li.getReasonCode()));
        }
        return new WholesaleDtos.WReturnView(r.getId(), r.getReturnNo(), r.getInvoiceId(), invoiceNo,
                customerName, r.getStatus(), r.getReason(), r.getRefundMethod(), r.getRefundReference(),
                r.getRefundAmount(), r.getCreditNoteId(), creditNo, requestedByName, approvedByName,
                r.getPostedAt() == null ? null : r.getPostedAt().toString(), r.getVersion(), items);
    }

    public WholesaleDtos.CreditNoteView creditNoteView(WholesaleCreditNote cn) {
        String invoiceNo = jdbc.queryForObject(
                "SELECT invoice_no FROM wholesale_invoices WHERE id = ?", String.class, cn.getInvoiceId());
        String returnNo = jdbc.queryForObject(
                "SELECT return_no FROM wholesale_returns WHERE id = ?", String.class, cn.getReturnId());
        String customerName = jdbc.queryForObject(
                "SELECT business_name FROM customers WHERE id = ?", String.class, cn.getCustomerId());
        String issuedBy = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, cn.getIssuedBy());
        return new WholesaleDtos.CreditNoteView(cn.getId(), cn.getCreditNo(), cn.getInvoiceId(), invoiceNo,
                cn.getReturnId(), returnNo, customerName, cn.getAmount(), cn.getTaxAdjustment(),
                cn.getStatus(), cn.getReason(), issuedBy, cn.getIssuedAt().toString());
    }
}
