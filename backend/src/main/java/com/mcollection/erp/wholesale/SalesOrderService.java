package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.inventory.InventoryReservation;
import com.mcollection.erp.inventory.InventoryReservationRepository;
import com.mcollection.erp.inventory.ReservationService;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.pos.TaxMath;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bulk-order workflow. Statuses only reflect executed steps:
 * DRAFT → PENDING_APPROVAL → CONFIRMED (credit-checked under a customer-row
 * lock) → (reserve) PARTIALLY_RESERVED/RESERVED → (fulfill)
 * PARTIALLY_FULFILLED/FULFILLED → (invoice) PARTIALLY_INVOICED/INVOICED →
 * CANCELLED (releases reservations). ALL state is method-local — this service
 * is a singleton and concurrent orders must never share fields.
 *
 * Orders never move stock directly: reservations raise reserved_qty; fulfillment
 * consumes reservations (CONSUMED + adjustReserved(−qty)) and posts ISSUE
 * movements; invoicing invoices only fulfilled−invoiced quantities.
 */
@Service
public class SalesOrderService {

    private final WholesaleSalesOrderRepository orders;
    private final WholesaleSalesOrderItemRepository items;
    private final WholesaleFulfillmentRepository fulfillments;
    private final WholesaleFulfillmentItemRepository fulfillmentItems;
    private final WholesaleInvoiceRepository invoices;
    private final WholesaleInvoiceItemRepository invoiceItems;
    private final CustomerCreditApprovalRepository creditApprovals;
    private final InventoryReservationRepository reservationRepo;
    private final CustomerService customers;
    private final CustomerRepository customerRepo;
    private final WholesalePricingService pricing;
    private final QuotationService quotations;
    private final CreditService credit;
    private final ReservationService reservations;
    private final StockPostingService stock;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.costing.CostingService costing;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public SalesOrderService(WholesaleSalesOrderRepository orders, WholesaleSalesOrderItemRepository items,
                             WholesaleFulfillmentRepository fulfillments,
                             WholesaleFulfillmentItemRepository fulfillmentItems,
                             WholesaleInvoiceRepository invoices, WholesaleInvoiceItemRepository invoiceItems,
                             CustomerCreditApprovalRepository creditApprovals,
                             InventoryReservationRepository reservationRepo,
                             CustomerService customers, CustomerRepository customerRepo,
                             WholesalePricingService pricing,
                             QuotationService quotations, CreditService credit,
                             ReservationService reservations, StockPostingService stock,
                             CompanyRepository companies, DocNumberService docNumbers,
                             IdempotencyService idempotency, AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.costing.CostingService costing, com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.orders = orders;
        this.items = items;
        this.fulfillments = fulfillments;
        this.fulfillmentItems = fulfillmentItems;
        this.invoices = invoices;
        this.invoiceItems = invoiceItems;
        this.creditApprovals = creditApprovals;
        this.reservationRepo = reservationRepo;
        this.customers = customers;
        this.customerRepo = customerRepo;
        this.pricing = pricing;
        this.quotations = quotations;
        this.credit = credit;
        this.reservations = reservations;
        this.stock = stock;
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
    public WholesaleDtos.OrderView create(WholesaleDtos.OrderUpsertRequest req, boolean submitForApproval) {
        SecurityUtils.requirePermission(Permissions.SALES_ORDER_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        Customer customer = pricing.requireCustomer(req.customerId());
        if (!Customer.ST_ACTIVE.equals(customer.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Customer is " + customer.getStatus() + " — new orders are not allowed");
        }
        if (req.warehouseId() == null) {
            throw new ApiExceptions.ValidationException("warehouseId is required");
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one order line is required");
        }
        var actor = SecurityUtils.requireUser();
        QuotationService.TaxCfg cfg = quotations.taxCfgFor(customer);
        boolean overrideAllowed = SecurityUtils.hasPermission(Permissions.PRICE_OVERRIDE);

        WholesaleSalesOrder order = new WholesaleSalesOrder();
        order.setCompanyId(companyId);
        order.setOrderNo(docNumbers.next("SO"));
        order.setCustomerId(customer.getId());
        order.setWarehouseId(req.warehouseId());
        order.setStatus(submitForApproval ? WholesaleSalesOrder.ST_PENDING : WholesaleSalesOrder.ST_DRAFT);
        order.setQuotationId(req.quotationId());
        order.setSalespersonId(req.salespersonId() != null ? req.salespersonId() : customer.getSalespersonId());
        order.setDeliveryAddress(req.deliveryAddress() != null && !req.deliveryAddress().isBlank()
                ? req.deliveryAddress() : customer.getShippingAddress());
        order.setDeliveryNotes(req.deliveryNotes());
        order.setPaymentTerms(req.paymentTerms() != null && !req.paymentTerms().isBlank()
                ? req.paymentTerms() : customer.getPaymentTerms());
        order.setCreatedBy(actor.userId());
        order = orders.save(order);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        int lineNo = 1;
        for (WholesaleDtos.OrderItemRequest r : req.items()) {
            QuotationService.PricedLine pl = quotations.priceLine(customer, cfg, r.variantId(), r.qty(),
                    r.unitPrice(), r.discountPercent(), r.minQty(), overrideAllowed);
            WholesaleSalesOrderItem e = pl.entity();
            e.setOrderId(order.getId());
            e.setLineNo(lineNo++);
            BigDecimal min = e.getMinQty();
            if (e.getQty().compareTo(min) < 0) {
                throw new ApiExceptions.ValidationException(
                        "Quantity " + e.getQty() + " for " + e.getSku()
                        + " is below the minimum order quantity " + min);
            }
            items.save(e);
            subtotal = subtotal.add(pl.gross());
            discountTotal = discountTotal.add(pl.discountAmount());
            cgst = cgst.add(e.getCgst());
            sgst = sgst.add(e.getSgst());
            igst = igst.add(e.getIgst());
        }
        order.setSubtotal(subtotal);
        order.setDiscountTotal(discountTotal);
        order.setTaxTotal(cgst.add(sgst).add(igst));
        order.setCgstTotal(cgst);
        order.setSgstTotal(sgst);
        order.setIgstTotal(igst);
        order.setGrandTotal(subtotal.subtract(discountTotal).add(cgst).add(sgst).add(igst)
                .setScale(4, java.math.RoundingMode.HALF_UP));
        order = orders.save(order);
        audit.record("WHOLESALE_ORDER_CREATED", "WHOLESALE_ORDER", order.getId(),
                Map.of("orderNo", order.getOrderNo(), "customerId", customer.getId().toString(),
                        "grandTotal", order.getGrandTotal(), "status", order.getStatus()));
        return view(order.getId());
    }

    @Transactional
    public WholesaleDtos.OrderView submit(UUID id) {
        SecurityUtils.requirePermission(Permissions.SALES_ORDER_CREATE);
        WholesaleSalesOrder order = requireEditable(id);
        if (!WholesaleSalesOrder.ST_DRAFT.equals(order.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT orders can be submitted");
        }
        order.setStatus(WholesaleSalesOrder.ST_PENDING);
        orders.save(order);
        return view(id);
    }

    private WholesaleSalesOrder requireEditable(UUID id) {
        WholesaleSalesOrder order = require(id);
        if (List.of(WholesaleSalesOrder.ST_CANCELLED, WholesaleSalesOrder.ST_INVOICED,
                WholesaleSalesOrder.ST_PARTIALLY_INVOICED).contains(order.getStatus())) {
            throw new ApiExceptions.ValidationException("Order is " + order.getStatus() + " and immutable");
        }
        return order;
    }

    // -------------------------------------------------- confirm + credit check

    /**
     * Confirm a PENDING_APPROVAL order under the customer-row lock:
     * lifecycle status → credit status → overdue → exposure vs limit.
     * Exceptions need CREDIT_OVERRIDE_APPROVE + a reason and are recorded
     * (actor, amount, reason) in customer_credit_approvals + audit.
     */
    @Transactional
    public WholesaleDtos.OrderView confirm(UUID id, boolean overrideApproved, String overrideReason, String idemKey) {
        idempotency.claim("WHOLESALE_ORDER_CONFIRM", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.SALES_ORDER_APPROVE);
        WholesaleSalesOrder order = orders.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!order.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Order not found");
        }
        if (!WholesaleSalesOrder.ST_PENDING.equals(order.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Order is " + order.getStatus() + " — only PENDING_APPROVAL can be confirmed");
        }
        Customer customer = customerRepo.lockById(order.getCustomerId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));
        CreditService.Exposure exposure = credit.compute(customer.getId());

        boolean needsException = false;
        List<String> reasons = new ArrayList<>();
        if (!Customer.ST_ACTIVE.equals(customer.getStatus())) {
            reasons.add("customer is " + customer.getStatus());
        }
        if (!Customer.CR_ACTIVE.equals(customer.getCreditStatus())) {
            reasons.add("credit status " + customer.getCreditStatus());
        }
        if (exposure.overdueAmount().signum() > 0) {
            reasons.add("overdue outstanding " + exposure.overdueAmount());
        }
        BigDecimal projected = exposure.totalExposure().add(order.getGrandTotal());
        BigDecimal available = CreditMath.availableCredit(customer.getCreditLimit(), exposure.totalExposure());
        if (projected.compareTo(customer.getCreditLimit()) > 0) {
            reasons.add("projected exposure " + projected + " exceeds limit " + customer.getCreditLimit());
        }
        needsException = !reasons.isEmpty();

        if (needsException) {
            if (!overrideApproved) {
                throw new ApiExceptions.ValidationException(
                        "Credit validation failed — available credit " + available + "; "
                        + String.join("; ", reasons)
                        + ". A CREDIT_OVERRIDE_APPROVE holder must approve an exception.");
            }
            SecurityUtils.requirePermission(Permissions.CREDIT_OVERRIDE_APPROVE);
            if (overrideReason == null || overrideReason.isBlank()) {
                throw new ApiExceptions.ValidationException("An override reason is required");
            }
            var approver = SecurityUtils.requireUser();
            CustomerCreditApproval a = new CustomerCreditApproval();
            a.setCompanyId(order.getCompanyId());
            a.setCustomerId(customer.getId());
            a.setOrderId(order.getId());
            a.setType("ORDER_EXCEPTION");
            a.setAmount(order.getGrandTotal());
            a.setReason(overrideReason);
            a.setApprovedBy(approver.userId());
            creditApprovals.save(a);
            order.setCreditException(true);
            audit.record("CREDIT_EXCEPTION_APPROVED", "WHOLESALE_ORDER", order.getId(),
                    Map.of("orderNo", order.getOrderNo(), "reason", overrideReason,
                            "projectedExposure", projected, "limit", customer.getCreditLimit(),
                            "approvedBy", approver.userId().toString()));
        }
        order.setStatus(WholesaleSalesOrder.ST_CONFIRMED);
        order.setConfirmedBy(SecurityUtils.requireUser().userId());
        order.setConfirmedAt(OffsetDateTime.now());
        orders.save(order);
        audit.record("WHOLESALE_ORDER_CONFIRMED", "WHOLESALE_ORDER", order.getId(),
                Map.of("orderNo", order.getOrderNo(), "grandTotal", order.getGrandTotal(),
                        "exposureBefore", exposure.totalExposure(), "creditException", order.isCreditException()));
        return view(order.getId());
    }

    // ----------------------------------------------------------------- reserve

    /** Reserve remaining quantities for confirmed orders (source WHOLESALE, per line reference). */
    @Transactional
    public WholesaleDtos.OrderView reserve(UUID id, List<UUID> orderItemIds, String idemKey) {
        idempotency.claim("WHOLESALE_ORDER_RESERVE", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.ORDER_FULFILL);
        WholesaleSalesOrder order = orders.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!List.of(WholesaleSalesOrder.ST_CONFIRMED, WholesaleSalesOrder.ST_PARTIALLY_RESERVED,
                WholesaleSalesOrder.ST_RESERVED).contains(order.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Reservation requires a CONFIRMED order (current: " + order.getStatus() + ")");
        }
        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(id)) {
            if (orderItemIds != null && !orderItemIds.isEmpty() && !orderItemIds.contains(item.getId())) {
                continue; // partial (per-line) reservation request
            }
            BigDecimal remaining = item.getQty().subtract(item.getReservedQty());
            if (remaining.signum() <= 0) continue;
            InventoryReservation r = reservations.reserve(new ReservationService.ReserveRequest(
                    item.getVariantId().toString(), order.getWarehouseId().toString(), null,
                    remaining.toString(), "WHOLESALE", "SO:" + item.getId(), 14), idemKey);
            item.setReservedQty(item.getReservedQty().add(r.getQuantity()));
            items.save(item);
            audit.record("WHOLESALE_ORDER_RESERVED", "WHOLESALE_ORDER", order.getId(),
                    Map.of("orderNo", order.getOrderNo(), "sku", item.getSku(),
                            "qty", r.getQuantity(), "reservationId", r.getId().toString()));
        }
        recomputeReservationStatus(order);
        return view(order.getId());
    }

    private void recomputeReservationStatus(WholesaleSalesOrder order) {
        boolean all = true;
        boolean any = false;
        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(order.getId())) {
            if (item.getReservedQty().signum() > 0) any = true;
            if (item.getReservedQty().compareTo(item.getQty()) < 0) all = false;
        }
        if (all && any) order.setStatus(WholesaleSalesOrder.ST_RESERVED);
        else if (any) order.setStatus(WholesaleSalesOrder.ST_PARTIALLY_RESERVED);
        orders.save(order);
    }

    // ------------------------------------------------------------------ cancel

    @Transactional
    public WholesaleDtos.OrderView cancel(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.SALES_ORDER_CANCEL);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A cancellation reason is required");
        }
        WholesaleSalesOrder order = orders.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!order.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Order not found");
        }
        if (List.of(WholesaleSalesOrder.ST_PARTIALLY_FULFILLED, WholesaleSalesOrder.ST_FULFILLED,
                WholesaleSalesOrder.ST_PARTIALLY_INVOICED, WholesaleSalesOrder.ST_INVOICED,
                WholesaleSalesOrder.ST_CANCELLED).contains(order.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Order is " + order.getStatus() + " — fulfilled/invoiced orders cannot be cancelled");
        }
        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(id)) {
            if (item.getReservedQty().signum() <= 0) continue;
            releaseItemReservations(item, "Order " + order.getOrderNo() + " cancelled: " + reason);
            item.setReservedQty(BigDecimal.ZERO);
            items.save(item);
        }
        order.setStatus(WholesaleSalesOrder.ST_CANCELLED);
        order.setCancelReason(reason);
        order.setCancelledBy(SecurityUtils.requireUser().userId());
        order.setCancelledAt(OffsetDateTime.now());
        orders.save(order);
        audit.record("WHOLESALE_ORDER_CANCELLED", "WHOLESALE_ORDER", id,
                Map.of("orderNo", order.getOrderNo(), "reason", reason));
        return view(order.getId());
    }

    private void releaseItemReservations(WholesaleSalesOrderItem item, String reason) {
        for (InventoryReservation r : activeReservations(item.getId())) {
            reservations.release(r.getId(), reason);
        }
    }

    private List<InventoryReservation> activeReservations(UUID orderItemId) {
        return reservationRepo.findBySourceAndReferenceOrderIdAndStatus("WHOLESALE", "SO:" + orderItemId, "ACTIVE");
    }

    // --------------------------------------------------------------- fulfill

    /**
     * Fulfill quantities: consume reservations first (CONSUMED +
     * adjustReserved(−qty) + ISSUE at the reserved location), then any
     * unreserved remainder at the requested/auto-picked location. No
     * over-fulfillment; ledger moves exactly once per unit.
     */
    @Transactional
    public WholesaleDtos.FulfillmentView fulfill(UUID id, WholesaleDtos.FulfillRequest req, String idemKey) {
        idempotency.claim("WHOLESALE_ORDER_FULFILL", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.ORDER_FULFILL);
        WholesaleSalesOrder order = orders.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!order.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Order not found");
        }
        if (!List.of(WholesaleSalesOrder.ST_CONFIRMED, WholesaleSalesOrder.ST_PARTIALLY_RESERVED,
                WholesaleSalesOrder.ST_RESERVED, WholesaleSalesOrder.ST_PARTIALLY_FULFILLED)
                .contains(order.getStatus())) {
            throw new ApiExceptions.ValidationException("Order is " + order.getStatus() + " — cannot fulfill");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one fulfillment line is required");
        }
        var actor = SecurityUtils.requireUser();
        WholesaleFulfillment ff = new WholesaleFulfillment();
        ff.setCompanyId(order.getCompanyId());
        ff.setFulfillmentNo(docNumbers.next("FUL"));
        ff.setOrderId(order.getId());
        ff.setWarehouseId(order.getWarehouseId());
        ff.setNotes(req.notes());
        ff.setFulfilledBy(actor.userId());
        ff = fulfillments.save(ff);

        for (WholesaleDtos.FulfillLineRequest line : req.lines()) {
            WholesaleSalesOrderItem item = items.findById(line.orderItemId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Order line not found"));
            if (!item.getOrderId().equals(order.getId())) {
                throw new ApiExceptions.ValidationException("Order line does not belong to this order");
            }
            BigDecimal fulfillable = item.getQty().subtract(item.getFulfilledQty());
            if (line.qty() == null || line.qty().signum() <= 0 || line.qty().compareTo(fulfillable) > 0) {
                throw new ApiExceptions.ValidationException(
                        "Fulfill qty for " + item.getSku() + " must be between 0 and " + fulfillable);
            }
            BigDecimal remaining = line.qty();
            // 1. consume ACTIVE reservations for this line (reserved stock leaves first)
            for (InventoryReservation r : activeReservations(item.getId())) {
                if (remaining.signum() <= 0) break;
                BigDecimal take = r.getQuantity().min(remaining);
                r.setStatus("CONSUMED");
                reservationRepo.save(r);
                stock.adjustReserved(order.getCompanyId(), r.getWarehouseId(), r.getLocationId(),
                        r.getVariantId(), take.negate(), "RESERVATION_CONSUMED", r.getId());
                postIssue(order, item, take, r.getLocationId(), ff.getFulfillmentNo());
                saveFulfillmentItem(ff, item, take, r.getLocationId());
                remaining = remaining.subtract(take);
            }
            // 2. unreserved remainder — requested location or auto-pick (most available)
            if (remaining.signum() > 0) {
                UUID pick = stock.locationForReservation(order.getWarehouseId(), item.getVariantId(),
                        line.locationId(), remaining);
                postIssue(order, item, remaining, pick, ff.getFulfillmentNo());
                saveFulfillmentItem(ff, item, remaining, pick);
            }
            item.setFulfilledQty(item.getFulfilledQty().add(line.qty()));
            items.save(item);
        }
        recomputeFulfillmentStatus(order);
        // Phase 7: COGS — consume cost layers at current WAC for every issued line
        BigDecimal cogsTotal = BigDecimal.ZERO;
        for (WholesaleFulfillmentItem fi : fulfillmentItems.findByFulfillmentId(ff.getId())) {
            BigDecimal rate = costing.consumeForSale(fi.getVariantId(), fi.getQty(), ff.getId(),
                    ff.getFulfillmentNo());
            cogsTotal = cogsTotal.add(fi.getQty().multiply(rate)
                    .setScale(4, java.math.RoundingMode.HALF_UP));
        }
        if (cogsTotal.signum() > 0) {
            accountingEvents.record("WHOLESALE_FULFILLMENT", ff.getId(), "COGS", Map.of(
                    "orderNo", order.getOrderNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "total", cogsTotal.toPlainString(),
                    "ref", ff.getFulfillmentNo(),
                    "narration", "COGS for fulfillment " + ff.getFulfillmentNo()
                            + " (" + order.getOrderNo() + ")"));
        }
        audit.record("WHOLESALE_ORDER_FULFILLED", "WHOLESALE_ORDER", order.getId(),
                Map.of("orderNo", order.getOrderNo(), "fulfillmentNo", ff.getFulfillmentNo(),
                        "lines", req.lines().size()));
        return fulfillmentView(ff.getId());
    }

    private void postIssue(WholesaleSalesOrder order, WholesaleSalesOrderItem item,
                           BigDecimal qty, UUID locationId, String referenceNo) {
        stock.postRemove(order.getWarehouseId(), locationId, item.getVariantId(),
                StockPostingService.SELLABLE, qty, "ISSUE", referenceNo,
                "Wholesale fulfillment " + referenceNo + " for " + order.getOrderNo());
    }

    private void saveFulfillmentItem(WholesaleFulfillment ff, WholesaleSalesOrderItem item,
                                     BigDecimal qty, UUID locationId) {
        WholesaleFulfillmentItem fi = new WholesaleFulfillmentItem();
        fi.setFulfillmentId(ff.getId());
        fi.setOrderItemId(item.getId());
        fi.setVariantId(item.getVariantId());
        fi.setQty(qty);
        fi.setLocationId(locationId);
        fulfillmentItems.save(fi);
    }

    private void recomputeFulfillmentStatus(WholesaleSalesOrder order) {
        boolean all = true;
        boolean any = false;
        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(order.getId())) {
            if (item.getFulfilledQty().signum() > 0) any = true;
            if (item.getFulfilledQty().compareTo(item.getQty()) < 0) all = false;
        }
        if (all && any) order.setStatus(WholesaleSalesOrder.ST_FULFILLED);
        else if (any) order.setStatus(WholesaleSalesOrder.ST_PARTIALLY_FULFILLED);
        orders.save(order);
    }

    // --------------------------------------------------------------- invoice

    /**
     * Invoice eligible quantities (fulfilled − invoiced) with frozen line
     * pricing; due date = invoice date + customer credit period. Duplicate
     * invoicing impossible (invoiced ≤ fulfilled, idempotency key).
     */
    @Transactional
    public WholesaleDtos.InvoiceView invoice(UUID id, String idemKey) {
        idempotency.claim("WHOLESALE_ORDER_INVOICE", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.SALES_ORDER_APPROVE);
        WholesaleSalesOrder order = orders.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!order.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Order not found");
        }
        if (List.of(WholesaleSalesOrder.ST_DRAFT, WholesaleSalesOrder.ST_PENDING,
                WholesaleSalesOrder.ST_CANCELLED).contains(order.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Order is " + order.getStatus() + " — invoice after fulfillment");
        }
        Customer customer = customerRepo.findById(order.getCustomerId()).orElseThrow();
        LocalDate today = LocalDate.now(CreditService.IST);

        record PlannedLine(WholesaleInvoiceItem entity, BigDecimal gross, BigDecimal discountAmount) {}
        List<PlannedLine> planned = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;

        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(order.getId())) {
            BigDecimal eligible = item.getFulfilledQty().subtract(item.getInvoicedQty());
            if (eligible.signum() <= 0) continue;
            BigDecimal gross = item.getUnitPrice().multiply(eligible).setScale(4, java.math.RoundingMode.HALF_UP);
            BigDecimal discountAmount = gross.multiply(item.getDiscountPercent())
                    .divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
            BigDecimal effective = gross.subtract(discountAmount);
            TaxMath.LineTax tax = TaxMath.lineTax(item.getTaxRatePercent().signum() > 0, false, false,
                    effective, item.getTaxRatePercent());

            WholesaleInvoiceItem ii = new WholesaleInvoiceItem();
            ii.setOrderItemId(item.getId());
            ii.setVariantId(item.getVariantId());
            ii.setSku(item.getSku());
            ii.setProductName(item.getProductName());
            ii.setSizeValue(item.getSizeValue());
            ii.setColorName(item.getColorName());
            ii.setQty(eligible);
            ii.setUnitPrice(item.getUnitPrice());
            ii.setDiscountPercent(item.getDiscountPercent());
            ii.setTaxRatePercent(item.getTaxRatePercent());
            ii.setTaxableValue(tax.taxable());
            ii.setCgst(tax.cgst());
            ii.setSgst(tax.sgst());
            ii.setIgst(tax.igst());
            ii.setLineTotal(tax.lineTotal());
            planned.add(new PlannedLine(ii, gross, discountAmount));

            item.setInvoicedQty(item.getInvoicedQty().add(eligible));
            items.save(item);
        }
        if (planned.isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "Nothing eligible to invoice — invoices are generated only from fulfilled quantities");
        }
        for (PlannedLine p : planned) {
            subtotal = subtotal.add(p.gross());
            discountTotal = discountTotal.add(p.discountAmount());
            cgst = cgst.add(p.entity().getCgst());
            sgst = sgst.add(p.entity().getSgst());
            igst = igst.add(p.entity().getIgst());
        }

        WholesaleInvoice invoice = new WholesaleInvoice();
        invoice.setCompanyId(order.getCompanyId());
        invoice.setInvoiceNo(docNumbers.next("INV")); // unified MC-INV series with POS
        invoice.setCustomerId(customer.getId());
        invoice.setOrderId(order.getId());
        invoice.setStatus(WholesaleInvoice.ST_COMPLETED);
        invoice.setInvoiceDate(today);
        invoice.setDueDate(today.plusDays(customer.getCreditPeriodDays()));
        invoice.setCustomerName(customer.getBusinessName());
        invoice.setCustomerGstin(customer.getGstin());
        invoice.setBillingAddress(customer.getBillingAddress());
        invoice.setShippingAddress(customer.getShippingAddress());
        invoice.setPaymentTerms(order.getPaymentTerms());
        invoice.setSubtotal(subtotal);
        invoice.setDiscountTotal(discountTotal);
        invoice.setTaxTotal(cgst.add(sgst).add(igst));
        invoice.setCgstTotal(cgst);
        invoice.setSgstTotal(sgst);
        invoice.setIgstTotal(igst);
        invoice.setGrandTotal(subtotal.subtract(discountTotal).add(cgst).add(sgst).add(igst)
                .setScale(4, java.math.RoundingMode.HALF_UP));
        invoice.setCreatedBy(SecurityUtils.requireUser().userId());
        invoice = invoices.save(invoice);
        for (PlannedLine p : planned) {
            p.entity().setInvoiceId(invoice.getId());
            invoiceItems.save(p.entity());
        }
        recomputeInvoicingStatus(order);
        audit.record("WHOLESALE_INVOICE_CREATED", "WHOLESALE_INVOICE", invoice.getId(),
                Map.of("invoiceNo", invoice.getInvoiceNo(), "orderNo", order.getOrderNo(),
                        "grandTotal", invoice.getGrandTotal(), "dueDate", String.valueOf(invoice.getDueDate())));

        // Phase 7: AR / sales / output-tax voucher on the accounting outbox
        accountingEvents.record("WHOLESALE_INVOICE", invoice.getId(), "COMPLETED", Map.of(
                "invoiceNo", invoice.getInvoiceNo(),
                "docDate", invoice.getInvoiceDate().toString(),
                "grand", invoice.getGrandTotal().toPlainString(),
                "discount", (invoice.getDiscountTotal() == null
                        ? BigDecimal.ZERO : invoice.getDiscountTotal()).toPlainString(),
                "subtotal", invoice.getSubtotal().toPlainString(),
                "cgst", (invoice.getCgstTotal() == null ? BigDecimal.ZERO : invoice.getCgstTotal()).toPlainString(),
                "sgst", (invoice.getSgstTotal() == null ? BigDecimal.ZERO : invoice.getSgstTotal()).toPlainString(),
                "igst", (invoice.getIgstTotal() == null ? BigDecimal.ZERO : invoice.getIgstTotal()).toPlainString(),
                "ref", invoice.getInvoiceNo(),
                "narration", "Wholesale invoice " + invoice.getInvoiceNo()
                        + " for order " + order.getOrderNo()));
        return invoiceView(invoice);
    }

    private void recomputeInvoicingStatus(WholesaleSalesOrder order) {
        boolean all = true;
        boolean any = false;
        for (WholesaleSalesOrderItem item : items.findByOrderIdOrderByLineNoAsc(order.getId())) {
            if (item.getInvoicedQty().signum() > 0) any = true;
            if (item.getInvoicedQty().compareTo(item.getQty()) < 0) all = false;
        }
        if (all && any) order.setStatus(WholesaleSalesOrder.ST_INVOICED);
        else if (any) order.setStatus(WholesaleSalesOrder.ST_PARTIALLY_INVOICED);
        orders.save(order);
    }

    // ------------------------------------------------------------------ reads

    public WholesaleSalesOrder require(UUID id) {
        return orders.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
    }

    public Page<WholesaleSalesOrder> search(String status, UUID customerId, UUID salespersonId,
                                            int page, int size) {
        return orders.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, customerId, salespersonId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    public WholesaleDtos.OrderView view(UUID id) {
        return view(require(id));
    }

    public WholesaleDtos.OrderListRow toRow(WholesaleSalesOrder o) {
        String customerName = jdbc.queryForObject(
                "SELECT business_name FROM customers WHERE id = ?", String.class, o.getCustomerId());
        String salespersonName = o.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, o.getSalespersonId());
        return new WholesaleDtos.OrderListRow(o.getId(), o.getOrderNo(), customerName, o.getStatus(),
                o.getGrandTotal(), salespersonName, o.getCreatedAt().toString());
    }

    public List<WholesaleDtos.FulfillmentView> fulfillmentsFor(UUID orderId) {
        require(orderId);
        List<WholesaleDtos.FulfillmentView> out = new ArrayList<>();
        for (WholesaleFulfillment ff : fulfillments.findByOrderIdOrderByCreatedAtDesc(orderId)) {
            out.add(fulfillmentView(ff.getId()));
        }
        return out;
    }

    private WholesaleDtos.OrderView view(WholesaleSalesOrder o) {
        Customer customer = pricing.requireCustomer(o.getCustomerId());
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, o.getWarehouseId());
        String salespersonName = o.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, o.getSalespersonId());
        String quotationNo = o.getQuotationId() == null ? null : jdbc.queryForObject(
                "SELECT quote_no FROM wholesale_quotations WHERE id = ?", String.class, o.getQuotationId());
        List<WholesaleDtos.OrderItemView> lines = new ArrayList<>();
        for (WholesaleSalesOrderItem i : items.findByOrderIdOrderByLineNoAsc(o.getId())) {
            lines.add(new WholesaleDtos.OrderItemView(i.getId(), i.getLineNo(), i.getVariantId(), i.getSku(),
                    i.getProductName(), i.getSizeValue(), i.getColorName(), i.getQty(), i.getMinQty(),
                    i.getUnitPrice(), i.getPriceSource(), i.isPriceOverridden(), i.getDiscountPercent(),
                    i.getTaxRatePercent(), i.getTaxableValue(), i.getCgst(), i.getSgst(), i.getIgst(),
                    i.getLineTotal(), i.getReservedQty(), i.getFulfilledQty(), i.getInvoicedQty()));
        }
        return new WholesaleDtos.OrderView(o.getId(), o.getOrderNo(), o.getCustomerId(),
                customer.getBusinessName(), o.getWarehouseId(), warehouseCode, o.getStatus(),
                o.getQuotationId(), quotationNo, o.getSalespersonId(), salespersonName,
                o.getDeliveryAddress(), o.getDeliveryNotes(), o.getPaymentTerms(), o.isCreditException(),
                o.getSubtotal(), o.getDiscountTotal(), o.getTaxTotal(), o.getCgstTotal(), o.getSgstTotal(),
                o.getIgstTotal(), o.getGrandTotal(), o.getCancelReason(), o.getCreatedAt().toString(),
                o.getVersion(), lines);
    }

    public WholesaleDtos.FulfillmentView fulfillmentView(UUID id) {
        WholesaleFulfillment ff = fulfillments.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Fulfillment not found"));
        String warehouseCode = jdbc.queryForObject(
                "SELECT code FROM warehouses WHERE id = ?", String.class, ff.getWarehouseId());
        String byName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, ff.getFulfilledBy());
        List<WholesaleDtos.FulfillmentItemView> lines = new ArrayList<>();
        for (WholesaleFulfillmentItem fi : fulfillmentItems.findByFulfillmentId(id)) {
            String locCode = jdbc.queryForObject(
                    "SELECT code FROM warehouse_locations WHERE id = ?", String.class, fi.getLocationId());
            WholesaleSalesOrderItem oi = items.findById(fi.getOrderItemId()).orElse(null);
            lines.add(new WholesaleDtos.FulfillmentItemView(fi.getId(), fi.getOrderItemId(),
                    oi == null ? "?" : oi.getSku(), oi == null ? "?" : oi.getProductName(),
                    fi.getQty(), locCode));
        }
        String orderNo = jdbc.queryForObject(
                "SELECT order_no FROM wholesale_sales_orders WHERE id = ?", String.class, ff.getOrderId());
        return new WholesaleDtos.FulfillmentView(ff.getId(), ff.getFulfillmentNo(), ff.getOrderId(),
                orderNo, warehouseCode, ff.getStatus(), ff.getNotes(), byName,
                ff.getCreatedAt().toString(), lines);
    }

    public WholesaleDtos.InvoiceView invoiceView(UUID id) {
        return invoiceView(invoices.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found")));
    }

    private WholesaleDtos.InvoiceView invoiceView(WholesaleInvoice i) {
        String orderNo = i.getOrderId() == null ? null : jdbc.queryForObject(
                "SELECT order_no FROM wholesale_sales_orders WHERE id = ?", String.class, i.getOrderId());
        List<WholesaleDtos.InvoiceItemView> lines = new ArrayList<>();
        for (WholesaleInvoiceItem ii : invoiceItems.findByInvoiceIdOrderByLineNoAsc(i.getId())) {
            lines.add(new WholesaleDtos.InvoiceItemView(ii.getId(), ii.getLineNo(), ii.getOrderItemId(),
                    ii.getVariantId(), ii.getSku(), ii.getProductName(), ii.getSizeValue(), ii.getColorName(),
                    ii.getQty(), ii.getUnitPrice(), ii.getDiscountPercent(), ii.getTaxRatePercent(),
                    ii.getTaxableValue(), ii.getCgst(), ii.getSgst(), ii.getIgst(), ii.getLineTotal()));
        }
        return new WholesaleDtos.InvoiceView(i.getId(), i.getInvoiceNo(), i.getCustomerId(),
                i.getCustomerName(), i.getCustomerGstin(), i.getBillingAddress(), i.getShippingAddress(),
                i.getOrderId(), orderNo, i.getStatus(), i.getInvoiceDate(), i.getDueDate(),
                i.getPaymentTerms(), i.getSubtotal(), i.getDiscountTotal(), i.getTaxTotal(),
                i.getCgstTotal(), i.getSgstTotal(), i.getIgstTotal(), i.getGrandTotal(),
                i.getPaidTotal(), i.getCreditNoteTotal(), i.outstanding(), i.paymentStatus(),
                i.getCreatedAt().toString(), i.getVersion(), lines);
    }

    WholesaleDtos.InvoiceView viewInvoice(WholesaleInvoice invoice) {
        return invoiceView(invoice);
    }

    WholesaleInvoice requireInvoice(UUID invoiceId) {
        return invoices.findByIdAndCompanyId(invoiceId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));
    }
}
