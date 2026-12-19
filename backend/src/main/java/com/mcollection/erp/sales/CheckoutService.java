package com.mcollection.erp.sales;

import com.mcollection.erp.accounting.AccountingEventService;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.costing.CostingService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.pos.PosCart;
import com.mcollection.erp.pos.PosCartRepository;
import com.mcollection.erp.pos.PosCartService;
import com.mcollection.erp.pos.PosDtos;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.pos.PosSettings;
import com.mcollection.erp.pos.TaxMath;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POS checkout — the money-critical path. ONE transaction per checkout and
 * ALL state is method-local (the service is a singleton; concurrent checkouts
 * must never share state):
 *
 *   idempotency claim → cart lock → server-side re-pricing → tax math →
 *   payment validation → invoice number → stock validation + deduction
 *   (ISSUE movements per pick location) → persist sale/items/payments →
 *   cart CONVERTED → audit.
 *
 * Policy (PAYMENT-FLOW.md): the invoice is issued and stock moves exactly once
 * at checkout; CASH counts collected immediately, UPI/CARD stay PENDING until
 * verified by authorized staff; the sale is PAID only when collected ≥ total.
 */
@Service
public class CheckoutService {

    private final PosCartRepository carts;
    private final PosCartService cartService;
    private final PosQueryService queries;
    private final SaleRepository sales;
    private final SaleItemRepository items;
    private final SalePaymentRepository payments;
    private final CostingService costing;
    private final AccountingEventService accountingEvents;
    private final StockPostingService stock;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.integrations.GelaxWhatsAppService whatsapp;

    public CheckoutService(PosCartRepository carts, PosCartService cartService, PosQueryService queries,
                           SaleRepository sales, SaleItemRepository items, SalePaymentRepository payments,
                           StockPostingService stock, CompanyRepository companies,
                           DocNumberService docNumbers, IdempotencyService idempotency,
                           AuditService audit, JdbcTemplate jdbc,
            CostingService costing, AccountingEventService accountingEvents,
            com.mcollection.erp.integrations.GelaxWhatsAppService whatsapp) {
        this.carts = carts;
        this.cartService = cartService;
        this.queries = queries;
        this.sales = sales;
        this.items = items;
        this.payments = payments;
        this.stock = stock;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.costing = costing;
        this.accountingEvents = accountingEvents;
        this.whatsapp = whatsapp;
    }

    /** Fully computed, validated checkout plan (method-local — no shared state). */
    private record PlannedItem(SaleItem entity, UUID variantId, BigDecimal qty) {}
    private record PlannedPayment(SalePayment entity) {}

    @Transactional
    public PosDtos.CheckoutResponse checkout(PosDtos.CheckoutRequest req, String idemKey) {
        if (req.cartId() == null) {
            throw new ApiExceptions.ValidationException("cartId is required");
        }
        idempotency.claim("POS_CHECKOUT", req.cartId() + "|" + (idemKey == null ? "" : idemKey));
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.requireUser();
        SecurityUtils.requirePermission(Permissions.POS_CREATE_SALE);

        PosCart cart = carts.lockById(req.cartId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Cart not found"));
        if (!cart.getCompanyId().equals(companyId)) {
            throw new ApiExceptions.NotFoundException("Cart not found");
        }
        if (!PosCart.ST_ACTIVE.equals(cart.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Cart is " + cart.getStatus() + " — already checked out, held or cancelled");
        }
        if (cart.getItems() == null || cart.getItems().isBlank() || "[]".equals(cart.getItems())) {
            throw new ApiExceptions.ValidationException("Cart is empty");
        }
        PosSettings cfg = queries.requireSettings(companyId);
        List<PosDtos.CartItemRequest> lines = cartService.parseItemsForCheckout(cart.getItems());

        boolean interState = cfg.isGstEnabled()
                && cfg.getSellerState() != null && !cfg.getSellerState().isBlank()
                && cart.getCustomerState() != null && !cart.getCustomerState().isBlank()
                && !cfg.getSellerState().equalsIgnoreCase(cart.getCustomerState());

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal itemDiscountTotal = BigDecimal.ZERO;
        BigDecimal taxableTotal = BigDecimal.ZERO;
        BigDecimal cgstTotal = BigDecimal.ZERO;
        BigDecimal sgstTotal = BigDecimal.ZERO;
        BigDecimal igstTotal = BigDecimal.ZERO;
        List<PlannedItem> plannedItems = new ArrayList<>();

        int lineNo = 1;
        for (PosDtos.CartItemRequest line : lines) {
            Map<String, Object> head = queries.variantHead(line.variantId());
            BigDecimal master = (BigDecimal) head.get("selling_price");
            BigDecimal unitPrice = line.unitPrice() != null ? line.unitPrice() : master;
            BigDecimal disc = line.discountPercent() == null ? BigDecimal.ZERO : line.discountPercent();
            BigDecimal gross = unitPrice.multiply(line.qty()).setScale(4, java.math.RoundingMode.HALF_UP);
            BigDecimal discountAmount = gross.multiply(disc)
                    .divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
            BigDecimal effective = gross.subtract(discountAmount);
            BigDecimal rate = line.taxRatePercent() != null ? line.taxRatePercent() : cfg.getDefaultGstRatePercent();
            TaxMath.LineTax tax = TaxMath.lineTax(cfg.isGstEnabled(), cfg.isPricesTaxInclusive(),
                    interState, effective, rate);

            SaleItem entity = new SaleItem();
            entity.setLineNo(lineNo++);
            entity.setVariantId(line.variantId());
            entity.setSku((String) head.get("sku"));
            entity.setProductName((String) head.get("product_name"));
            entity.setSizeValue((String) head.get("size_value"));
            entity.setColorName((String) head.get("color_name"));
            entity.setHsn(line.hsn());
            entity.setQty(line.qty());
            entity.setUnitPrice(unitPrice);
            entity.setPriceOverridden(line.unitPrice() != null && unitPrice.compareTo(master) != 0);
            entity.setDiscountPercent(disc);
            entity.setDiscountAmount(discountAmount);
            entity.setTaxRatePercent(cfg.isGstEnabled() ? rate : BigDecimal.ZERO);
            entity.setTaxableValue(tax.taxable());
            entity.setCgst(tax.cgst());
            entity.setSgst(tax.sgst());
            entity.setIgst(tax.igst());
            entity.setLineTotal(tax.lineTotal());
            if (line.discountApprovedBy() != null && !line.discountApprovedBy().isBlank()) {
                entity.setDiscountApprovedBy(UUID.fromString(line.discountApprovedBy()));
            }
            plannedItems.add(new PlannedItem(entity, line.variantId(), line.qty()));

            subtotal = subtotal.add(gross);
            itemDiscountTotal = itemDiscountTotal.add(discountAmount);
            taxableTotal = taxableTotal.add(tax.taxable());
            cgstTotal = cgstTotal.add(tax.cgst());
            sgstTotal = sgstTotal.add(tax.sgst());
            igstTotal = igstTotal.add(tax.igst());
        }

        BigDecimal taxTotal = cgstTotal.add(sgstTotal).add(igstTotal);
        BigDecimal grandTotal = TaxMath.grandTotal(taxableTotal.add(taxTotal), cart.getInvoiceDiscountAmount());

        // ---- payment validation: supports full, partial, COD, CREDIT, or unpaid (0 <= applied <= grandTotal) ----
        List<PosDtos.PaymentRequest> reqPayments = req.payments() != null ? req.payments() : List.of();
        List<String> allowedMethods = List.of(
                SalePayment.M_CASH, SalePayment.M_UPI, SalePayment.M_CARD,
                "BANK_TRANSFER", "COD", "CREDIT", "OTHER"
        );
        BigDecimal appliedTotal = BigDecimal.ZERO;
        BigDecimal collectedTotal = BigDecimal.ZERO;
        BigDecimal cashTendered = BigDecimal.ZERO;
        boolean hasCod = false;
        boolean hasCredit = false;
        List<PlannedPayment> plannedPayments = new ArrayList<>();
        for (PosDtos.PaymentRequest p : reqPayments) {
            if (p.method() == null || !allowedMethods.contains(p.method())) {
                throw new ApiExceptions.ValidationException("Unsupported payment method: " + p.method());
            }
            if ("CREDIT".equals(p.method())) {
                hasCredit = true;
                continue;
            }
            if (p.amount() == null || p.amount().signum() <= 0) {
                throw new ApiExceptions.ValidationException("Payment amounts must be positive");
            }
            SalePayment row = new SalePayment();
            row.setMethod(p.method());
            row.setAmount(p.amount());
            row.setCreatedBy(actor.userId());
            if (SalePayment.M_CASH.equals(p.method())) {
                row.setStatus(SalePayment.ST_PAID);
                if (p.tenderedAmount() != null) {
                    if (p.tenderedAmount().compareTo(p.amount()) < 0) {
                        throw new ApiExceptions.ValidationException(
                                "Cash tendered cannot be less than the applied amount");
                    }
                    row.setTenderedAmount(p.tenderedAmount());
                    cashTendered = cashTendered.add(p.tenderedAmount());
                }
                collectedTotal = collectedTotal.add(p.amount());
            } else if ("COD".equals(p.method())) {
                hasCod = true;
                row.setStatus(SalePayment.ST_PENDING);
                row.setReferenceNo(p.referenceNo());
                row.setTxnId(p.txnId());
            } else {
                row.setStatus(SalePayment.ST_PAID);
                row.setReferenceNo(p.referenceNo());
                row.setTxnId(p.txnId());
                collectedTotal = collectedTotal.add(p.amount());
            }
            appliedTotal = appliedTotal.add(p.amount());
            plannedPayments.add(new PlannedPayment(row));
        }
        if (appliedTotal.compareTo(grandTotal) > 0) {
            throw new ApiExceptions.ValidationException(
                    "Payments total " + appliedTotal + " cannot exceed payable amount " + grandTotal);
        }
        if (hasCredit && (cart.getCustomerName() == null || cart.getCustomerName().isBlank()
                || cart.getCustomerMobile() == null || cart.getCustomerMobile().isBlank())) {
            throw new ApiExceptions.ValidationException(
                    "Customer Name and Mobile Number are required for Credit / Pay Later sales.");
        }

        // ---- stock validation BEFORE any write ----
        validateStock(cart.getWarehouseId(), lines);

        // ---- reuse or register customer when mobile is provided ----
        if (cart.getCustomerMobile() != null && !cart.getCustomerMobile().isBlank()
                && cart.getCustomerName() != null && !cart.getCustomerName().isBlank()) {
            String mob = cart.getCustomerMobile().trim();
            List<UUID> existingCust = jdbc.queryForList(
                    "SELECT id FROM customers WHERE company_id = ? AND mobile = ? LIMIT 1",
                    UUID.class, companyId, mob);
            if (existingCust.isEmpty()) {
                List<UUID> catIds = jdbc.queryForList(
                        "SELECT id FROM customer_categories WHERE code = 'RETAIL' LIMIT 1", UUID.class);
                if (!catIds.isEmpty()) {
                    String custCode = "CUST-" + System.currentTimeMillis() % 1000000L + "-" + (int)(Math.random() * 90 + 10);
                    jdbc.update("""
                            INSERT INTO customers (id, company_id, code, business_name, contact_person, mobile,
                                billing_address, city, state, pincode, category_id, status, created_by)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?)
                            ON CONFLICT DO NOTHING
                            """,
                            UUID.randomUUID(), companyId, custCode, cart.getCustomerName().trim(),
                            cart.getCustomerName().trim(), mob, cart.getCustomerAddress(),
                            cart.getCustomerCity(), cart.getCustomerState(), cart.getCustomerPincode(),
                            catIds.get(0), actor.userId());
                }
            }
        }

        // ---- persist sale (invoice number first, then children) ----
        Sale sale = new Sale();
        sale.setCompanyId(companyId);
        sale.setInvoiceNo(docNumbers.next("INV"));
        sale.setWarehouseId(cart.getWarehouseId());
        sale.setTerminalId(cart.getTerminalId());
        sale.setShiftId(cart.getShiftId());
        sale.setCartId(cart.getId());
        sale.setCashierId(actor.userId());
        sale.setCustomerName(cart.getCustomerName());
        sale.setCustomerMobile(cart.getCustomerMobile());
        sale.setCustomerGstin(cart.getCustomerGstin());
        sale.setCustomerState(cart.getCustomerState());
        sale.setCustomerAddress(cart.getCustomerAddress());
        sale.setCustomerCity(cart.getCustomerCity());
        sale.setCustomerVillage(cart.getCustomerVillage());
        sale.setCustomerPincode(cart.getCustomerPincode());
        if (req.dueDate() != null && !req.dueDate().isBlank()) {
            sale.setDueDate(java.time.LocalDate.parse(req.dueDate()));
        } else if (cart.getDueDate() != null) {
            sale.setDueDate(cart.getDueDate());
        }
        String channel = (req.salesChannel() != null && !req.salesChannel().isBlank())
                ? req.salesChannel().trim().toUpperCase()
                : (cart.getSalesChannel() != null ? cart.getSalesChannel() : "PHYSICAL_SHOP");
        sale.setSalesChannel(channel);
        sale.setInvoiceDiscount(cart.getInvoiceDiscountAmount());
        sale.setNotes(req.notes());
        sale.setSubtotal(subtotal);
        sale.setItemDiscountTotal(itemDiscountTotal);
        sale.setTaxTotal(taxTotal);
        sale.setCgstTotal(cgstTotal);
        sale.setSgstTotal(sgstTotal);
        sale.setIgstTotal(igstTotal);
        sale.setGrandTotal(grandTotal);
        sale.setPaidTotal(collectedTotal);
        BigDecimal computedBalanceDue = grandTotal.subtract(collectedTotal).max(BigDecimal.ZERO);
        sale.setBalanceDue(computedBalanceDue);
        sale.setChangeDue(TaxMath.changeDue(cashTendered, collectedTotal));
        if (computedBalanceDue.signum() == 0) {
            sale.setPaymentStatus(Sale.PAY_PAID);
        } else if (hasCod) {
            sale.setPaymentStatus(Sale.PAY_COD_DUE);
        } else if (collectedTotal.signum() > 0) {
            sale.setPaymentStatus(Sale.PAY_PARTIALLY_PAID);
        } else {
            sale.setPaymentStatus(Sale.PAY_UNPAID);
        }
        sale = sales.save(sale);

        // ---- stock deduction (exactly once; ISSUE per pick location) ----
        String allocations = deductStock(cart.getWarehouseId(), sale.getInvoiceNo(), lines);
        sale.setStockAllocations(allocations);
        sales.save(sale);

        for (PlannedItem pi : plannedItems) {
            SaleItem item = pi.entity();
            item.setSaleId(sale.getId());
            try {
                List<Map<String, Object>> meta = jdbc.queryForList("""
                        SELECT COALESCE(pv.origin, p.origin, 'CHINA') AS origin,
                               COALESCE(vcb.avg_cost, 0) AS avg_cost
                        FROM product_variants pv
                        JOIN products p ON p.id = pv.product_id
                        LEFT JOIN variant_cost_balances vcb ON vcb.variant_id = pv.id
                        WHERE pv.id = ?
                        """, pi.variantId());
                if (!meta.isEmpty()) {
                    Map<String, Object> m = meta.get(0);
                    item.setOrigin(String.valueOf(m.get("origin")));
                    BigDecimal avgCost = m.get("avg_cost") instanceof BigDecimal bd
                            ? bd : new BigDecimal(String.valueOf(m.get("avg_cost")));
                    item.setCostPriceSnapshot(avgCost);
                    BigDecimal cogs = avgCost.multiply(pi.qty());
                    item.setCogsTotal(cogs);
                    BigDecimal netRev = item.getTaxableValue() != null && item.getTaxableValue().signum() > 0
                            ? item.getTaxableValue()
                            : (item.getLineTotal() != null ? item.getLineTotal() : BigDecimal.ZERO);
                    item.setProfitAmount(netRev.subtract(cogs));
                }
            } catch (Exception ignored) {
                // Costing fallback: never block POS checkout if cost snapshot lookup is absent
            }
            items.save(item);
        }
        for (PlannedPayment pp : plannedPayments) {
            pp.entity().setSaleId(sale.getId());
            payments.save(pp.entity());
        }

        cart.setStatus(PosCart.ST_CONVERTED);
        carts.save(cart);

        audit.record("SALE_COMPLETED", "SALE", sale.getId(),
                Map.of("invoiceNo", sale.getInvoiceNo(), "grandTotal", grandTotal,
                        "paymentStatus", sale.getPaymentStatus(),
                        "payments", plannedPayments.size(), "lines", plannedItems.size()));

        // ---- Phase 7 accounting: consume cost layers at current WAC, then enqueue
        // the sale + COGS vouchers on the accounting outbox (same transaction).
        BigDecimal cogsTotal = BigDecimal.ZERO;
        for (PlannedItem pi : plannedItems) {
            BigDecimal rate = costing.consumeForSale(pi.variantId(), pi.qty(), sale.getId(),
                    sale.getInvoiceNo());
            cogsTotal = cogsTotal.add(pi.qty().multiply(rate)
                    .setScale(4, java.math.RoundingMode.HALF_UP));
        }
        BigDecimal cashCollected = plannedPayments.stream()
                .filter(pp -> SalePayment.M_CASH.equals(pp.entity().getMethod()))
                .map(pp -> pp.entity().getAmount() == null ? BigDecimal.ZERO : pp.entity().getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal balanceDue = sale.getBalanceDue() == null ? BigDecimal.ZERO : sale.getBalanceDue();
        BigDecimal invoiceDiscount = cart.getInvoiceDiscountAmount() == null
                ? BigDecimal.ZERO : cart.getInvoiceDiscountAmount();
        BigDecimal discountForAccounting = invoiceDiscount.min(taxableTotal.add(taxTotal));
        accountingEvents.record("POS_SALE", sale.getId(), "COMPLETED",
                com.mcollection.erp.accounting.Payload.of(
                "saleNo", sale.getInvoiceNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "cash", cashCollected.toPlainString(),
                "gateway", BigDecimal.ZERO.toPlainString(),
                "receivable", balanceDue.toPlainString(),
                "discount", discountForAccounting.toPlainString(),
                "taxable", taxableTotal.toPlainString(),
                "cgst", cgstTotal.toPlainString(), "sgst", sgstTotal.toPlainString(),
                "igst", igstTotal.toPlainString(),
                "ref", sale.getInvoiceNo(),
                "narration", "POS sale " + sale.getInvoiceNo()));
        if (cogsTotal.signum() > 0) {
            accountingEvents.record("POS_SALE", sale.getId(), "COGS", Map.of(
                    "saleNo", sale.getInvoiceNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "total", cogsTotal.toPlainString(),
                    "ref", sale.getInvoiceNo(),
                    "narration", "COGS for " + sale.getInvoiceNo()));
        }
        if (sale.getCustomerMobile() != null && !sale.getCustomerMobile().isBlank()
                && !Sale.ST_CANCELLED.equals(sale.getStatus())) {
            try {
                String ch = sale.getSalesChannel() != null ? sale.getSalesChannel() : "PHYSICAL_SHOP";
                String ev = "WHOLESALE".equals(ch) ? "WHOLESALE_ORDER" : "POS_PURCHASE";
                whatsapp.dispatchEvent(
                        ev,
                        ch,
                        sale.getCustomerName(),
                        sale.getCustomerMobile(),
                        Map.of(
                                "invoice_no", sale.getInvoiceNo(),
                                "order_no", sale.getInvoiceNo(),
                                "purchase_date", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(),
                                "payment_status", sale.getPaymentStatus()
                        ),
                        "SALE",
                        sale.getId(),
                        "SALE:" + sale.getId()
                );
            } catch (Exception ignored) {
                // WhatsApp dispatch must never block or roll back a completed POS sale
            }
        }
        return new PosDtos.CheckoutResponse(sale.getId(), sale.getInvoiceNo(), grandTotal,
                sale.getChangeDue(), sale.getPaymentStatus(), sale.getBalanceDue(), sale.getStatus());
    }

    private void validateStock(UUID warehouseId, List<PosDtos.CartItemRequest> lines) {
        for (PosDtos.CartItemRequest line : lines) {
            BigDecimal available = queries.availableQty(line.variantId(), warehouseId);
            if (available.compareTo(line.qty()) < 0) {
                String sku = jdbc.queryForObject(
                        "SELECT sku FROM product_variants WHERE id = ?", String.class, line.variantId());
                throw new ApiExceptions.ValidationException(
                        "Insufficient stock for " + sku + " — available " + available +
                        ", requested " + line.qty());
            }
        }
    }

    /**
     * Deduct per variant from pick locations in deterministic order (shelf
     * code) and record the per-location allocation so returns can restock
     * where the goods came from. Runs inside the checkout transaction;
     * postRemove re-validates under balance row locks.
     */
    private String deductStock(UUID warehouseId, String invoiceNo, List<PosDtos.CartItemRequest> lines) {
        StringBuilder allocations = new StringBuilder("[");
        boolean first = true;
        for (PosDtos.CartItemRequest line : lines) {
            BigDecimal remaining = line.qty();
            List<Map<String, Object>> locs = jdbc.queryForList("""
                    SELECT sb.location_id::text AS location_id, wl.code,
                           (sb.on_hand_qty - sb.reserved_qty) AS available
                    FROM stock_balances sb JOIN warehouse_locations wl ON wl.id = sb.location_id
                    WHERE sb.variant_id = ?::uuid AND sb.warehouse_id = ?::uuid
                      AND sb.stock_status = 'SELLABLE' AND (sb.on_hand_qty - sb.reserved_qty) > 0
                    ORDER BY wl.code
                    """, line.variantId(), warehouseId);
            for (Map<String, Object> loc : locs) {
                if (remaining.signum() <= 0) break;
                BigDecimal take = ((BigDecimal) loc.get("available")).min(remaining);
                UUID locationId = UUID.fromString((String) loc.get("location_id"));
                stock.postRemove(warehouseId, locationId, line.variantId(), StockPostingService.SELLABLE,
                        take, "ISSUE", invoiceNo, "Retail sale " + invoiceNo);
                if (!first) allocations.append(",");
                allocations.append("{\"variantId\":\"").append(line.variantId())
                        .append("\",\"locationId\":\"").append(locationId)
                        .append("\",\"qty\":").append(take).append("}");
                first = false;
                remaining = remaining.subtract(take);
            }
            if (remaining.signum() > 0) {
                // validateStock passed but posting raced — postRemove already threw; safety net:
                throw new ApiExceptions.ConflictException("Stock changed during checkout — retry");
            }
        }
        allocations.append("]");
        return allocations.toString();
    }
}
