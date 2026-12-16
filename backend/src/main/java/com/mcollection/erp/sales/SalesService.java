package com.mcollection.erp.sales;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.pos.PosDtos;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.pos.PosSettings;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sale lifecycle: search, invoice view (with audited reprint), payment
 * verification, cancellation (stock REVERSAL). The original sale is never
 * edited beyond payment status and explicit cancellation.
 */
@Service
public class SalesService {

    private final com.mcollection.erp.costing.CostingService costing;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;


    private final SaleRepository sales;
    private final SaleItemRepository items;
    private final SalePaymentRepository payments;
    private final StockPostingService stock;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper = new ObjectMapper();

    public SalesService(SaleRepository sales, SaleItemRepository items, SalePaymentRepository payments,
                        StockPostingService stock, PosQueryService posQueries, CompanyRepository companies,
                        AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.costing.CostingService costing, com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.sales = sales;
        this.items = items;
        this.payments = payments;
        this.stock = stock;
        this.posQueries = posQueries;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
        this.costing = costing;
        this.accountingEvents = accountingEvents;
    }

    // ------------------------------------------------------------------ reads

    public Page<Sale> search(String status, String paymentStatus, UUID cashierId,
                             String mobile, String q, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return sales.search(companyId, blankToNull(status), blankToNull(paymentStatus),
                cashierId, blankToNull(mobile), blankToNull(q),
                PageRequest.of(page, Math.min(size, 100)));
    }

    public Sale requireSale(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        return sales.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Sale not found"));
    }

    @Transactional
    public PosDtos.SaleView view(UUID id, boolean reprint) {
        Sale s = requireSale(id);
        if (reprint) {
            SecurityUtils.requirePermission(Permissions.POS_REPRINT_INVOICE);
            audit.record("INVOICE_REPRINTED", "SALE", s.getId(), Map.of("invoiceNo", s.getInvoiceNo()));
        }
        return toView(s);
    }

    private PosDtos.SaleView toView(Sale s) {
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, s.getWarehouseId());
        String terminalCode = s.getTerminalId() == null ? null : jdbc.queryForObject(
                "SELECT code FROM pos_terminals WHERE id = ?", String.class, s.getTerminalId());
        String cashierName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, s.getCashierId());
        PosSettings cfg = posQueries.requireSettings(s.getCompanyId());

        List<PosDtos.SaleItemView> lines = new ArrayList<>();
        for (SaleItem it : items.findBySaleIdOrderByLineNoAsc(s.getId())) {
            lines.add(new PosDtos.SaleItemView(it.getId(), it.getLineNo(), it.getVariantId(), it.getSku(),
                    it.getProductName(), it.getSizeValue(), it.getColorName(), it.getHsn(),
                    it.getQty(), it.getUnitPrice(), it.isPriceOverridden(), it.getDiscountPercent(),
                    it.getDiscountAmount(), it.getTaxRatePercent(), it.getTaxableValue(),
                    it.getCgst(), it.getSgst(), it.getIgst(), it.getLineTotal()));
        }
        List<PosDtos.PaymentView> pays = new ArrayList<>();
        for (SalePayment p : payments.findBySaleIdOrderByCreatedAtAsc(s.getId())) {
            String verifiedByName = p.getVerifiedBy() == null ? null : jdbc.queryForObject(
                    "SELECT full_name FROM users WHERE id = ?", String.class, p.getVerifiedBy());
            pays.add(new PosDtos.PaymentView(p.getId(), p.getMethod(), p.getAmount(), p.getTenderedAmount(),
                    p.getStatus(), p.getReferenceNo(), p.getTxnId(), verifiedByName,
                    p.getVerifiedAt() == null ? null : p.getVerifiedAt().toString()));
        }
        String methods = String.join("+", pays.stream().map(PosDtos.PaymentView::method).distinct().toList());
        boolean canCancel = Sale.ST_COMPLETED.equals(s.getStatus())
                && !hasReturns(s.getId())
                && SecurityUtils.hasPermission(Permissions.POS_CANCEL_SALE);
        return new PosDtos.SaleView(s.getId(), s.getInvoiceNo(), s.getStatus(), s.getPaymentStatus(),
                s.getWarehouseId(), warehouseCode, s.getTerminalId(), terminalCode, s.getShiftId(),
                cashierName, s.getCustomerName(), s.getCustomerMobile(), s.getCustomerGstin(),
                s.getCustomerState(), s.getSubtotal(), s.getItemDiscountTotal(), s.getInvoiceDiscount(),
                s.getTaxTotal(), s.getCgstTotal(), s.getSgstTotal(), s.getIgstTotal(),
                s.getGrandTotal(), s.getPaidTotal(), s.getBalanceDue(), s.getChangeDue(), s.getNotes(),
                cfg.isGstEnabled() ? "ON" : "OFF", cfg.getDefaultGstRatePercent(), cfg.getSellerState(),
                cfg.getReturnPolicyText(), cfg.getInvoiceFooter(),
                s.getCreatedAt().toString(), s.getVersion(), canCancel, lines, pays);
    }

    public boolean hasReturns(UUID saleId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sales_returns WHERE sale_id = ?::uuid AND status <> 'CANCELLED'",
                Integer.class, saleId);
        return n != null && n > 0;
    }

    /** Eligible-to-return rows for the return screen. */
    public List<PosDtos.ReturnEligibilityRow> returnEligibility(UUID saleId) {
        Sale s = requireSale(saleId);
        List<PosDtos.ReturnEligibilityRow> out = new ArrayList<>();
        for (SaleItem it : items.findBySaleIdOrderByLineNoAsc(saleId)) {
            BigDecimal returned = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(ri.qty), 0) FROM sales_return_items ri
                    JOIN sales_returns r ON r.id = ri.return_id
                    WHERE ri.sale_item_id = ?::uuid AND r.status IN ('DRAFT','APPROVED','POSTED')
                    """, BigDecimal.class, it.getId());
            BigDecimal sold = it.getQty();
            out.add(new PosDtos.ReturnEligibilityRow(it.getId(), it.getVariantId(), it.getSku(),
                    it.getProductName(), it.getSizeValue(), sold,
                    returned == null ? BigDecimal.ZERO : returned,
                    sold.subtract(returned == null ? BigDecimal.ZERO : returned),
                    it.getUnitPrice()));
        }
        return out;
    }

    // ------------------------------------------------------------- mutations

    /** Verify a pending UPI/card payment: → PAID or FAILED; sale status recomputed. */
    @Transactional
    public PosDtos.SaleView verifyPayment(UUID saleId, UUID paymentId, boolean approve) {
        SecurityUtils.requirePermission(Permissions.POS_VERIFY_UPI);
        Sale sale = sales.lockById(saleId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Sale not found"));
        if (!sale.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Sale not found");
        }
        if (!Sale.ST_COMPLETED.equals(sale.getStatus())) {
            throw new ApiExceptions.ValidationException("Sale is cancelled — payments can no longer change");
        }
        SalePayment p = payments.findByIdAndSaleId(paymentId, saleId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Payment not found"));
        if (!SalePayment.ST_PENDING.equals(p.getStatus())) {
            throw new ApiExceptions.ConflictException("Payment is " + p.getStatus() + " — only PENDING can be verified");
        }
        var actor = SecurityUtils.requireUser();
        p.setStatus(approve ? SalePayment.ST_PAID : SalePayment.ST_FAILED);
        p.setVerifiedBy(actor.userId());
        p.setVerifiedAt(OffsetDateTime.now());
        payments.save(p);
        recomputePaymentStatus(sale);
        audit.record(approve ? "PAYMENT_VERIFIED" : "PAYMENT_MARKED_FAILED", "SALE_PAYMENT", p.getId(),
                Map.of("saleId", saleId.toString(), "method", p.getMethod(), "amount", p.getAmount(),
                        "invoiceNo", sale.getInvoiceNo()));
        // Phase 7: verified digital money hits the bank and settles the receivable
        if (approve && !SalePayment.M_CASH.equals(p.getMethod())) {
            accountingEvents.record("POS_SALE", sale.getId(), "PAYMENT_VERIFIED", Map.of(
                    "saleNo", sale.getInvoiceNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "amount", p.getAmount().toPlainString(),
                    "ref", sale.getInvoiceNo() + "/" + p.getId(),
                    "narration", "Verified " + p.getMethod() + " payment for " + sale.getInvoiceNo()));
        }
        return toView(sale);
    }

    /** Manager cancellation: stock returns via REVERSAL to the original pick locations. */
    @Transactional
    public PosDtos.SaleView cancel(UUID saleId, String reason) {
        SecurityUtils.requirePermission(Permissions.POS_CANCEL_SALE);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A cancellation reason is required");
        }
        Sale sale = sales.lockById(saleId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Sale not found"));
        if (!sale.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Sale not found");
        }
        if (!Sale.ST_COMPLETED.equals(sale.getStatus())) {
            throw new ApiExceptions.ConflictException("Sale is " + sale.getStatus());
        }
        if (hasReturns(saleId)) {
            throw new ApiExceptions.ValidationException("Sale has returns — cancel is not possible");
        }
        var actor = SecurityUtils.requireUser();
        // reverse stock exactly once, to the recorded pick locations
        JsonNode allocations = parseAllocations(sale.getStockAllocations());
        for (JsonNode a : allocations) {
            stock.postAdd(sale.getWarehouseId(), UUID.fromString(a.path("locationId").asText()),
                    UUID.fromString(a.path("variantId").asText()), StockPostingService.SELLABLE,
                    a.path("qty").decimalValue(), "REVERSAL", sale.getInvoiceNo(),
                    "Sale cancelled: " + reason, null, null);
        }
        for (SalePayment p : payments.findBySaleIdOrderByCreatedAtAsc(saleId)) {
            if (SalePayment.ST_PAID.equals(p.getStatus()) || SalePayment.ST_PENDING.equals(p.getStatus())) {
                p.setStatus(SalePayment.ST_CANCELLED);
                payments.save(p);
            }
        }
        // Phase 7: reverse the sale's accounting (consumed cost returns at current WAC)
        BigDecimal restockTotal = BigDecimal.ZERO;
        for (SaleItem si : items.findBySaleIdOrderByLineNoAsc(saleId)) {
            BigDecimal rate = costing.restockForReturn(si.getVariantId(), si.getQty(), saleId,
                    sale.getInvoiceNo());
            restockTotal = restockTotal.add(si.getQty().multiply(rate)
                    .setScale(4, java.math.RoundingMode.HALF_UP));
        }
        BigDecimal cashRefund = sale.getPaidTotal() == null ? BigDecimal.ZERO : sale.getPaidTotal();
        BigDecimal receivableRev = sale.getBalanceDue() == null ? BigDecimal.ZERO : sale.getBalanceDue();
        BigDecimal taxable = (sale.getSubtotal() == null ? BigDecimal.ZERO : sale.getSubtotal())
                .subtract(sale.getItemDiscountTotal() == null ? BigDecimal.ZERO : sale.getItemDiscountTotal());
        BigDecimal invoiceDiscount = sale.getInvoiceDiscount() == null
                ? BigDecimal.ZERO : sale.getInvoiceDiscount();
        accountingEvents.record("POS_SALE", sale.getId(), "CANCELLED",
                com.mcollection.erp.accounting.Payload.of(
                "saleNo", sale.getInvoiceNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "netSales", taxable.toPlainString(),
                "cgst", (sale.getCgstTotal() == null ? BigDecimal.ZERO : sale.getCgstTotal()).toPlainString(),
                "sgst", (sale.getSgstTotal() == null ? BigDecimal.ZERO : sale.getSgstTotal()).toPlainString(),
                "igst", (sale.getIgstTotal() == null ? BigDecimal.ZERO : sale.getIgstTotal()).toPlainString(),
                "cogs", restockTotal.toPlainString(),
                "refundCash", cashRefund.toPlainString(),
                "refundGateway", BigDecimal.ZERO.toPlainString(),
                "receivable", receivableRev.toPlainString(),
                "discount", invoiceDiscount.min(taxable).toPlainString(),
                "ref", sale.getInvoiceNo(),
                "narration", "Sale cancelled: " + reason));
        sale.setStatus(Sale.ST_CANCELLED);
        sale.setCancelledReason(reason);
        sale.setCancelledBy(actor.userId());
        sale.setCancelledAt(OffsetDateTime.now());
        sale.setPaymentStatus(Sale.PAY_PENDING);
        sale.setPaidTotal(BigDecimal.ZERO);
        sale.setBalanceDue(BigDecimal.ZERO);
        sales.save(sale);
        audit.record("SALE_CANCELLED", "SALE", saleId,
                Map.of("invoiceNo", sale.getInvoiceNo(), "reason", reason));
        return toView(sale);
    }

    /** Recompute paid/balance/status after a payment transition. */
    private void recomputePaymentStatus(Sale sale) {
        BigDecimal paid = BigDecimal.ZERO;
        for (SalePayment p : payments.findBySaleIdOrderByCreatedAtAsc(sale.getId())) {
            if (SalePayment.ST_PAID.equals(p.getStatus())) paid = paid.add(p.getAmount());
        }
        sale.setPaidTotal(paid);
        sale.setBalanceDue(sale.getGrandTotal().subtract(paid).max(BigDecimal.ZERO));
        sale.setPaymentStatus(sale.getBalanceDue().signum() == 0 ? Sale.PAY_PAID : Sale.PAY_PARTIALLY_PAID);
        sales.save(sale);
    }

    private JsonNode parseAllocations(String json) {
        try {
            return mapper.readTree(json == null || json.isBlank() ? "[]" : json);
        } catch (Exception e) {
            throw new IllegalStateException("Corrupt stock allocations JSON", e);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
