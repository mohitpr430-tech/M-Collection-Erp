package com.mcollection.erp.sales;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.pos.PosDtos;
import com.mcollection.erp.pos.PosQueryService;
import org.springframework.data.domain.Page;
import com.mcollection.erp.shared.api.ApiExceptions;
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
 * Sales returns: eligibility-checked lines against the original invoice,
 * inspection condition decides the restock status (RESALABLE → SELLABLE,
 * DAMAGED → DAMAGED, REJECTED → QUARANTINED) at the original pick location.
 * Refunds require POS_PROCESS_REFUND and a method + reference. Original sale
 * and ledger entries are never edited.
 */
@Service
public class SalesReturnService {

    private final SalesReturnRepository returns;
    private final SalesReturnItemRepository lines;
    private final SaleRepository sales;
    private final SaleItemRepository saleItems;
    private final SalePaymentRepository salePayments;
    private final StockPostingService stock;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.costing.CostingService costing;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public SalesReturnService(SalesReturnRepository returns, SalesReturnItemRepository lines,
                              SaleRepository sales, SaleItemRepository saleItems,
                              SalePaymentRepository salePayments, StockPostingService stock,
                              PosQueryService posQueries, CompanyRepository companies,
                              DocNumberService docNumbers, IdempotencyService idempotency,
                              AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.costing.CostingService costing, com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.returns = returns;
        this.lines = lines;
        this.sales = sales;
        this.saleItems = saleItems;
        this.salePayments = salePayments;
        this.stock = stock;
        this.posQueries = posQueries;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.costing = costing;
        this.accountingEvents = accountingEvents;
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public PosDtos.ReturnView create(UUID saleId, PosDtos.ReturnCreateRequest req) {
        SecurityUtils.requirePermission(Permissions.POS_CREATE_RETURN);
        UUID companyId = companies.requirePrimary().getId();
        Sale sale = sales.findByIdAndCompanyId(saleId, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Sale not found"));
        if (!Sale.ST_COMPLETED.equals(sale.getStatus())) {
            throw new ApiExceptions.ValidationException("Only COMPLETED sales can be returned");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one return line is required");
        }
        var actor = SecurityUtils.requireUser();

        SalesReturn r = new SalesReturn();
        r.setCompanyId(companyId);
        r.setReturnNo(docNumbers.next("SRET"));
        r.setSaleId(saleId);
        r.setWarehouseId(sale.getWarehouseId());
        r.setReason(req.reason());
        r.setRequestedBy(actor.userId());
        if (req.refundMethod() != null) {
            applyRefund(r, req.refundMethod(), req.refundReference(), actor.userId());
        }
        r.setExchangeNote(req.exchangeNote());
        r = returns.save(r);

        BigDecimal refundTotal = BigDecimal.ZERO;
        for (PosDtos.ReturnLineRequest lr : req.lines()) {
            SaleItem si = saleItems.findByIdAndSaleId(lr.saleItemId(), saleId)
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Sale line not found on this invoice"));
            if (!"RESALABLE".equals(lr.condition()) && !"DAMAGED".equals(lr.condition())
                    && !"REJECTED".equals(lr.condition())) {
                throw new ApiExceptions.ValidationException("condition must be RESALABLE, DAMAGED or REJECTED");
            }
            BigDecimal returned = returnedFor(si.getId());
            BigDecimal eligible = si.getQty().subtract(returned);
            if (lr.qty() == null || lr.qty().signum() <= 0 || lr.qty().compareTo(eligible) > 0) {
                throw new ApiExceptions.ValidationException(
                        "Return qty for " + si.getSku() + " must be between 0 and eligible " +
                        eligible + " (sold " + si.getQty() + ", already returned/queued " + returned + ")");
            }
            BigDecimal effectiveUnit = si.getQty().signum() == 0 ? BigDecimal.ZERO
                    : si.getLineTotal().divide(si.getQty(), 4, RoundingMode.HALF_UP);
            // same sale item can split into resalable + damaged rows — merge per condition
            SalesReturnItem li = lines.findByReturnIdOrderByCreatedAtAsc(r.getId()).stream()
                    .filter(x -> x.getSaleItemId().equals(si.getId()) && x.getCondition().equals(lr.condition()))
                    .findFirst().orElse(null);
            if (li == null) {
                li = new SalesReturnItem();
                li.setReturnId(r.getId());
                li.setSaleItemId(si.getId());
                li.setVariantId(si.getVariantId());
                li.setQty(lr.qty());
                li.setCondition(lr.condition());
                li.setUnitRate(effectiveUnit);
                li.setReasonCode(lr.reasonCode());
            } else {
                li.setQty(li.getQty().add(lr.qty()));
            }
            lines.save(li);
            refundTotal = refundTotal.add(lr.qty().multiply(li.getUnitRate()).setScale(4, RoundingMode.HALF_UP));
        }
        r.setRefundAmount(refundTotal);
        returns.save(r);
        audit.record("SALES_RETURN_CREATED", "SALES_RETURN", r.getId(),
                Map.of("returnNo", r.getReturnNo(), "invoiceNo", sale.getInvoiceNo(),
                        "refundAmount", refundTotal));
        return view(r.getId());
    }

    private void applyRefund(SalesReturn r, String method, String reference, UUID actorId) {
        SecurityUtils.requirePermission(Permissions.POS_PROCESS_REFUND);
        if (!List.of("CASH", "UPI", "CARD", "CREDIT_NOTE").contains(method)) {
            throw new ApiExceptions.ValidationException("refundMethod must be CASH, UPI, CARD or CREDIT_NOTE");
        }
        r.setRefundMethod(method);
        r.setRefundReference(reference);
    }

    private BigDecimal returnedFor(UUID saleItemId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(ri.qty), 0) FROM sales_return_items ri
                JOIN sales_returns r ON r.id = ri.return_id
                WHERE ri.sale_item_id = ?::uuid AND r.status IN ('DRAFT','APPROVED','POSTED')
                """, BigDecimal.class, saleItemId);
        return v == null ? BigDecimal.ZERO : v;
    }

    // ----------------------------------------------------------------- approve

    /** Approve; the approver may record the refund method + reference (audited). */
    @Transactional
    public PosDtos.ReturnView approve(UUID id, String refundMethod, String refundReference) {
        SecurityUtils.requirePermission(Permissions.POS_APPROVE_RETURN);
        SalesReturn r = require(id);
        if (!SalesReturn.ST_DRAFT.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only DRAFT returns can be approved (current: " + r.getStatus() + ")");
        }
        var actor = SecurityUtils.requireUser();
        if (refundMethod != null && !refundMethod.isBlank()) {
            if (r.getRefundMethod() != null && !r.getRefundMethod().equals(refundMethod)) {
                throw new ApiExceptions.ValidationException("Refund method was already recorded at creation");
            }
            applyRefund(r, refundMethod, refundReference, actor.userId());
        }
        r.setStatus(SalesReturn.ST_APPROVED);
        r.setApprovedBy(actor.userId());
        r.setApprovedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("SALES_RETURN_APPROVED", "SALES_RETURN", id,
                Map.of("returnNo", r.getReturnNo(),
                        "refundMethod", r.getRefundMethod() == null ? "" : r.getRefundMethod()));
        return view(id);
    }

    // -------------------------------------------------------------------- post

    /**
     * Post the return: stock back per condition at the original pick location
     * (RETURN_TO_STOCK movements), original electronic payments flip to
     * REFUND_PROCESSING when the refund is monetary. Idempotent via key.
     */
    @Transactional
    public PosDtos.ReturnView post(UUID id, String idemKey) {
        idempotency.claim("SALES_RETURN_POST", id + "|" + (idemKey == null ? "" : idemKey));
        SalesReturn r = returns.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Return not found");
        }
        if (SalesReturn.ST_POSTED.equals(r.getStatus())) {
            throw new ApiExceptions.ConflictException("Return " + r.getReturnNo() + " is already posted");
        }
        if (!SalesReturn.ST_APPROVED.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Return must be APPROVED before posting (current: " + r.getStatus() + ")");
        }
        SecurityUtils.requirePermission(Permissions.POS_PROCESS_REFUND);
        var actor = SecurityUtils.requireUser();
        Sale sale = sales.findById(r.getSaleId()).orElseThrow();
        if (r.getRefundMethod() == null) {
            throw new ApiExceptions.ValidationException(
                    "A refund method and reference must be recorded before posting (POS_PROCESS_REFUND)");
        }

        List<Map<String, Object>> allocations = jdbc.queryForList(
                "SELECT jsonb_array_elements(stock_allocations::jsonb) AS a FROM sales WHERE id = ?::uuid",
                sale.getId());
        for (SalesReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(id)) {
            UUID locationId = allocationFor(allocations, li.getVariantId());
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
                    "Sales return " + r.getReturnNo() + " (" + li.getCondition() + ")", null, null);
        }
        // monetary refunds put the affected original payment into REFUND_PROCESSING
        if ("CASH".equals(r.getRefundMethod()) || "UPI".equals(r.getRefundMethod()) || "CARD".equals(r.getRefundMethod())) {
            for (SalePayment p : salePayments.findBySaleIdOrderByCreatedAtAsc(sale.getId())) {
                if (SalePayment.ST_PAID.equals(p.getStatus())
                        && (SalePayment.M_UPI.equals(p.getMethod()) || SalePayment.M_CARD.equals(p.getMethod()))) {
                    p.setStatus(SalePayment.ST_REFUND_PROCESSING);
                    salePayments.save(p);
                }
            }
        }
        // Phase 7: valuation restock (current WAC) + return voucher on the outbox
        BigDecimal netSales = BigDecimal.ZERO;
        BigDecimal cgstR = BigDecimal.ZERO;
        BigDecimal sgstR = BigDecimal.ZERO;
        BigDecimal igstR = BigDecimal.ZERO;
        BigDecimal restockTotal = BigDecimal.ZERO;
        for (SalesReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(id)) {
            SaleItem si = saleItems.findById(li.getSaleItemId()).orElseThrow();
            BigDecimal sq = si.getQty().signum() == 0 ? BigDecimal.ONE : si.getQty();
            BigDecimal rq = li.getQty();
            netSales = netSales.add(si.getTaxableValue().divide(sq, 6, java.math.RoundingMode.HALF_UP)
                    .multiply(rq).setScale(4, java.math.RoundingMode.HALF_UP));
            cgstR = cgstR.add(si.getCgst().divide(sq, 6, java.math.RoundingMode.HALF_UP)
                    .multiply(rq).setScale(4, java.math.RoundingMode.HALF_UP));
            sgstR = sgstR.add(si.getSgst().divide(sq, 6, java.math.RoundingMode.HALF_UP)
                    .multiply(rq).setScale(4, java.math.RoundingMode.HALF_UP));
            igstR = igstR.add(si.getIgst().divide(sq, 6, java.math.RoundingMode.HALF_UP)
                    .multiply(rq).setScale(4, java.math.RoundingMode.HALF_UP));
            BigDecimal rate = costing.restockForReturn(li.getVariantId(), rq, id, r.getReturnNo());
            restockTotal = restockTotal.add(rq.multiply(rate)
                    .setScale(4, java.math.RoundingMode.HALF_UP));
        }
        BigDecimal refund = r.getRefundAmount() == null ? BigDecimal.ZERO : r.getRefundAmount();
        boolean cashRefund = "CASH".equals(r.getRefundMethod());
        BigDecimal rounding = refund.subtract(netSales.add(cgstR).add(sgstR).add(igstR));
        accountingEvents.record("POS_SALE", r.getId(), "RETURN_POSTED",
                com.mcollection.erp.accounting.Payload.of(
                "returnNo", r.getReturnNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "netSales", netSales.toPlainString(),
                "cgst", cgstR.toPlainString(), "sgst", sgstR.toPlainString(),
                "igst", igstR.toPlainString(),
                "cogs", restockTotal.toPlainString(),
                "refundCash", (cashRefund ? refund : BigDecimal.ZERO).toPlainString(),
                "refundGateway", (cashRefund ? BigDecimal.ZERO : refund).toPlainString(),
                "rounding", rounding.toPlainString(),
                "ref", r.getReturnNo(),
                "narration", "Sales return " + r.getReturnNo() + " on " + sale.getInvoiceNo()));
        r.setStatus(SalesReturn.ST_POSTED);
        r.setPostedBy(actor.userId());
        r.setPostedAt(OffsetDateTime.now());
        returns.save(r);
        audit.record("SALES_RETURN_POSTED", "SALES_RETURN", id,
                Map.of("returnNo", r.getReturnNo(), "invoiceNo", sale.getInvoiceNo(),
                        "refundAmount", r.getRefundAmount(), "refundMethod", r.getRefundMethod()));
        return view(id);
    }

    private UUID allocationFor(List<Map<String, Object>> allocations, UUID variantId) {
        for (Map<String, Object> row : allocations) {
            Object a = row.get("a");
            if (a instanceof tools.jackson.databind.JsonNode n
                    && variantId.toString().equals(n.path("variantId").asText(null))) {
                return UUID.fromString(n.path("locationId").asText());
            }
        }
        return null;
    }

    // ------------------------------------------------------------------- reads

    public Page<SalesReturn> search(String status, UUID saleId, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return returns.search(companyId, status == null || status.isBlank() ? null : status, saleId,
                org.springframework.data.domain.PageRequest.of(page, Math.min(size, 100)));
    }

    public SalesReturn require(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        return returns.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Return not found"));
    }

    @Transactional(readOnly = true)
    public PosDtos.ReturnView view(UUID id) {
        SalesReturn r = require(id);
        return view(r);
    }

    private PosDtos.ReturnView view(SalesReturn r) {
        Sale sale = sales.findById(r.getSaleId()).orElseThrow();
        String invoiceNo = sale.getInvoiceNo();
        String requestedByName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getRequestedBy());
        String approvedByName = r.getApprovedBy() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getApprovedBy());
        List<PosDtos.ReturnItemView> items = new ArrayList<>();
        for (SalesReturnItem li : lines.findByReturnIdOrderByCreatedAtAsc(r.getId())) {
            SaleItem si = saleItems.findById(li.getSaleItemId()).orElse(null);
            items.add(new PosDtos.ReturnItemView(li.getId(), li.getSaleItemId(), li.getVariantId(),
                    si == null ? "?" : si.getSku(), si == null ? "?" : si.getProductName(),
                    li.getQty(), li.getCondition(), li.getUnitRate(), li.getReasonCode()));
        }
        return new PosDtos.ReturnView(r.getId(), r.getReturnNo(), r.getSaleId(), invoiceNo,
                r.getStatus(), r.getReason(), r.getRefundMethod(), r.getRefundReference(),
                r.getRefundAmount(), r.getExchangeNote(), r.getRelatedNewSaleId(),
                requestedByName, approvedByName,
                r.getPostedAt() == null ? null : r.getPostedAt().toString(),
                r.getVersion(), items);
    }
}
