package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.pos.PosSettings;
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
 * Quotations: DRAFT → SENT → ACCEPTED/REJECTED (or EXPIRED lazily) → CONVERTED
 * (exactly once, idempotent). Quotations never move stock and are never sales.
 */
@Service
public class QuotationService {

    private final WholesaleQuotationRepository quotations;
    private final WholesaleQuotationItemRepository quoteItems;
    private final WholesaleSalesOrderRepository orders;
    private final WholesaleSalesOrderItemRepository orderItems;
    private final CustomerService customers;
    private final WholesalePricingService pricing;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public QuotationService(WholesaleQuotationRepository quotations, WholesaleQuotationItemRepository quoteItems,
                            WholesaleSalesOrderRepository orders, WholesaleSalesOrderItemRepository orderItems,
                            CustomerService customers, WholesalePricingService pricing,
                            PosQueryService posQueries, CompanyRepository companies,
                            DocNumberService docNumbers, IdempotencyService idempotency,
                            AuditService audit, JdbcTemplate jdbc) {
        this.quotations = quotations;
        this.quoteItems = quoteItems;
        this.orders = orders;
        this.orderItems = orderItems;
        this.customers = customers;
        this.pricing = pricing;
        this.posQueries = posQueries;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /** Tax pipeline shared by quotations/orders (GST settings from Phase 4 POS settings). */
    public record TaxCfg(boolean gstEnabled, boolean inclusive, boolean interState, BigDecimal defaultRate) {}

    TaxCfg taxCfgFor(Customer customer) {
        UUID companyId = companies.requirePrimary().getId();
        PosSettings s = posQueries.requireSettings(companyId);
        boolean interState = s.isGstEnabled()
                && s.getSellerState() != null && !s.getSellerState().isBlank()
                && customer.getState() != null && !customer.getState().isBlank()
                && !s.getSellerState().equalsIgnoreCase(customer.getState());
        return new TaxCfg(s.isGstEnabled(), s.isPricesTaxInclusive(), interState, s.getDefaultGstRatePercent());
    }

    /** Computes one priced+taxed line from a request (shared with order creation). */
    public record PricedLine(WholesaleSalesOrderItem entity, BigDecimal gross, BigDecimal discountAmount) {}

    public PricedLine priceLine(Customer customer, TaxCfg cfg, UUID variantId, BigDecimal qty,
                         BigDecimal requestedPrice, BigDecimal discountPercent, BigDecimal minQty,
                         boolean overrideAllowed) {
        if (qty == null || qty.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Quantity must be positive");
        }
        Map<String, Object> head = posQueries.variantHead(variantId);
        if (!"ACTIVE".equals(head.get("product_status"))) {
            throw new ApiExceptions.ValidationException("Product not active for sale: " + head.get("product_name"));
        }
        BigDecimal master = (BigDecimal) head.get("selling_price");
        String source = "MASTER";
        BigDecimal unitPrice = master;
        if (requestedPrice != null) {
            if (requestedPrice.signum() < 0) {
                throw new ApiExceptions.ValidationException("Unit price cannot be negative");
            }
            if (requestedPrice.compareTo(master) != 0) {
                if (!overrideAllowed) {
                    throw new ApiExceptions.ValidationException(
                            "Manual price overrides require the PRICE_OVERRIDE permission");
                }
                SecurityUtils.requirePermission(Permissions.PRICE_OVERRIDE);
                unitPrice = requestedPrice;
                source = "MANUAL_OVERRIDE";
            } else {
                source = "MASTER";
            }
        } else {
            CreditMath.ResolvedPrice r = CreditMath.resolvePrice(master,
                    pricing.candidatesFor(variantId, customer, qty), qty);
            unitPrice = r.unitPrice();
            source = r.source();
        }
        BigDecimal disc = discountPercent == null ? BigDecimal.ZERO : discountPercent;
        if (disc.signum() < 0 || disc.compareTo(new BigDecimal("100")) > 0) {
            throw new ApiExceptions.ValidationException("Discount must be between 0 and 100");
        }
        BigDecimal gross = unitPrice.multiply(qty).setScale(4, java.math.RoundingMode.HALF_UP);
        BigDecimal discountAmount = gross.multiply(disc).divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
        BigDecimal effective = gross.subtract(discountAmount);
        BigDecimal rate = cfg.gstEnabled() ? cfg.defaultRate() : BigDecimal.ZERO;
        TaxMath.LineTax tax = TaxMath.lineTax(cfg.gstEnabled(), cfg.inclusive(), cfg.interState(), effective, rate);

        WholesaleSalesOrderItem item = new WholesaleSalesOrderItem();
        item.setVariantId(variantId);
        item.setSku((String) head.get("sku"));
        item.setProductName((String) head.get("product_name"));
        item.setSizeValue((String) head.get("size_value"));
        item.setColorName((String) head.get("color_name"));
        item.setQty(qty);
        item.setMinQty(minQty == null || minQty.signum() <= 0 ? BigDecimal.ONE : minQty);
        item.setUnitPrice(unitPrice);
        item.setPriceSource(source);
        item.setPriceOverridden("MANUAL_OVERRIDE".equals(source));
        item.setDiscountPercent(disc);
        item.setTaxRatePercent(rate);
        item.setTaxableValue(tax.taxable());
        item.setCgst(tax.cgst());
        item.setSgst(tax.sgst());
        item.setIgst(tax.igst());
        item.setLineTotal(tax.lineTotal());
        return new PricedLine(item, gross, discountAmount);
    }

    // ----------------------------------------------------------------- create

    @Transactional
    public WholesaleDtos.QuotationView create(WholesaleDtos.QuoteUpsertRequest req) {
        SecurityUtils.requirePermission(Permissions.QUOTATION_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        Customer customer = pricing.requireCustomer(req.customerId());
        if (!Customer.ST_ACTIVE.equals(customer.getStatus())) {
            throw new ApiExceptions.ValidationException("Customer is " + customer.getStatus() + " — quotations only for ACTIVE customers");
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one quotation line is required");
        }
        var actor = SecurityUtils.requireUser();
        TaxCfg cfg = taxCfgFor(customer);

        WholesaleQuotation q = new WholesaleQuotation();
        q.setCompanyId(companyId);
        q.setQuoteNo(docNumbers.next("QUO"));
        q.setCustomerId(customer.getId());
        q.setValidUntil(req.validUntil());
        q.setDeliveryNotes(req.deliveryNotes());
        q.setPaymentTerms(req.paymentTerms() != null ? req.paymentTerms() : customer.getPaymentTerms());
        q.setInternalNotes(req.internalNotes());
        q.setSalespersonId(customer.getSalespersonId() != null
                ? customer.getSalespersonId() : actor.userId());
        q.setCreatedBy(actor.userId());
        q = quotations.save(q);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        int lineNo = 1;
        for (WholesaleDtos.QuoteItemRequest r : req.items()) {
            PricedLine pl = priceLine(customer, cfg, r.variantId(), r.qty(), r.unitPrice(),
                    r.discountPercent(), null, SecurityUtils.hasPermission(Permissions.PRICE_OVERRIDE));
            WholesaleQuotationItem qi = new WholesaleQuotationItem();
            WholesaleSalesOrderItem e = pl.entity();
            qi.setQuotationId(q.getId());
            qi.setLineNo(lineNo++);
            qi.setVariantId(e.getVariantId());
            qi.setSku(e.getSku());
            qi.setProductName(e.getProductName());
            qi.setSizeValue(e.getSizeValue());
            qi.setColorName(e.getColorName());
            qi.setQty(e.getQty());
            qi.setUnitPrice(e.getUnitPrice());
            qi.setPriceSource(e.getPriceSource());
            qi.setDiscountPercent(e.getDiscountPercent());
            qi.setTaxRatePercent(e.getTaxRatePercent());
            qi.setTaxableValue(e.getTaxableValue());
            qi.setCgst(e.getCgst());
            qi.setSgst(e.getSgst());
            qi.setIgst(e.getIgst());
            qi.setLineTotal(e.getLineTotal());
            quoteItems.save(qi);
            subtotal = subtotal.add(pl.gross());
            discountTotal = discountTotal.add(pl.discountAmount());
            cgst = cgst.add(e.getCgst());
            sgst = sgst.add(e.getSgst());
            igst = igst.add(e.getIgst());
        }
        q.setSubtotal(subtotal);
        q.setDiscountTotal(discountTotal);
        q.setTaxTotal(cgst.add(sgst).add(igst));
        q.setCgstTotal(cgst);
        q.setSgstTotal(sgst);
        q.setIgstTotal(igst);
        q.setGrandTotal(subtotal.subtract(discountTotal).add(cgst).add(sgst).add(igst)
                .setScale(4, java.math.RoundingMode.HALF_UP));
        q = quotations.save(q);
        audit.record("QUOTATION_CREATED", "WHOLESALE_QUOTATION", q.getId(),
                Map.of("quoteNo", q.getQuoteNo(), "customerId", customer.getId().toString(),
                        "grandTotal", q.getGrandTotal()));
        return view(q.getId());
    }

    // ------------------------------------------------------------- transitions

    @Transactional
    public WholesaleDtos.QuotationView send(UUID id) {
        SecurityUtils.requirePermission(Permissions.QUOTATION_CREATE);
        WholesaleQuotation q = requireEditable(id);
        if (!WholesaleQuotation.ST_DRAFT.equals(q.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT quotations can be sent");
        }
        q.setStatus(WholesaleQuotation.ST_SENT);
        quotations.save(q);
        audit.record("QUOTATION_SENT", "WHOLESALE_QUOTATION", id, Map.of("quoteNo", q.getQuoteNo()));
        return view(id);
    }

    @Transactional
    public WholesaleDtos.QuotationView decide(UUID id, boolean accept) {
        SecurityUtils.requirePermission(Permissions.QUOTATION_APPROVE);
        WholesaleQuotation q = requireEditable(id);
        if (!WholesaleQuotation.ST_SENT.equals(q.getStatus())) {
            throw new ApiExceptions.ValidationException("Only SENT quotations can be accepted/rejected");
        }
        if (q.isExpiredByDate(creditToday())) {
            q.setStatus(WholesaleQuotation.ST_EXPIRED);
            quotations.save(q);
            throw new ApiExceptions.ValidationException("Quotation " + q.getQuoteNo() + " has expired");
        }
        q.setStatus(accept ? WholesaleQuotation.ST_ACCEPTED : WholesaleQuotation.ST_REJECTED);
        q.setAcceptedAt(accept ? OffsetDateTime.now() : null);
        quotations.save(q);
        audit.record(accept ? "QUOTATION_ACCEPTED" : "QUOTATION_REJECTED", "WHOLESALE_QUOTATION", id,
                Map.of("quoteNo", q.getQuoteNo()));
        return view(id);
    }

    @Transactional
    public WholesaleDtos.QuotationView cancel(UUID id) {
        SecurityUtils.requirePermission(Permissions.QUOTATION_CREATE);
        WholesaleQuotation q = requireEditable(id);
        q.setStatus(WholesaleQuotation.ST_CANCELLED);
        quotations.save(q);
        audit.record("QUOTATION_CANCELLED", "WHOLESALE_QUOTATION", id, Map.of("quoteNo", q.getQuoteNo()));
        return view(id);
    }

    /** Convert an accepted quotation into a PENDING_APPROVAL sales order — exactly once. */
    @Transactional
    public UUID convert(UUID id, UUID warehouseId, String idemKey) {
        idempotency.claim("QUOTATION_CONVERT", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.QUOTATION_CREATE);
        WholesaleQuotation q = quotations.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Quotation not found"));
        if (!q.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Quotation not found");
        }
        if (WholesaleQuotation.ST_CONVERTED.equals(q.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Quotation " + q.getQuoteNo() + " was already converted to order " + q.getConvertedOrderId());
        }
        if (q.isExpiredByDate(creditToday())) {
            q.setStatus(WholesaleQuotation.ST_EXPIRED);
            quotations.save(q);
            throw new ApiExceptions.ValidationException("Quotation " + q.getQuoteNo() + " has expired");
        }
        if (!WholesaleQuotation.ST_ACCEPTED.equals(q.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only ACCEPTED quotations can be converted (current: " + q.getStatus() + ")");
        }
        Customer customer = pricing.requireCustomer(q.getCustomerId());

        WholesaleSalesOrder order = new WholesaleSalesOrder();
        order.setCompanyId(q.getCompanyId());
        order.setOrderNo(docNumbers.next("SO"));
        order.setCustomerId(customer.getId());
        order.setWarehouseId(warehouseId);
        order.setStatus(WholesaleSalesOrder.ST_PENDING);
        order.setQuotationId(q.getId());
        order.setSalespersonId(q.getSalespersonId());
        order.setDeliveryNotes(q.getDeliveryNotes());
        order.setPaymentTerms(q.getPaymentTerms());
        order.setCreatedBy(SecurityUtils.requireUser().userId());
        order = orders.save(order);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        int lineNo = 1;
        for (WholesaleQuotationItem qi : quoteItems.findByQuotationIdOrderByLineNoAsc(q.getId())) {
            WholesaleSalesOrderItem oi = new WholesaleSalesOrderItem();
            oi.setOrderId(order.getId());
            oi.setLineNo(lineNo++);
            oi.setVariantId(qi.getVariantId());
            oi.setSku(qi.getSku());
            oi.setProductName(qi.getProductName());
            oi.setSizeValue(qi.getSizeValue());
            oi.setColorName(qi.getColorName());
            oi.setQty(qi.getQty());
            oi.setMinQty(BigDecimal.ONE);
            oi.setUnitPrice(qi.getUnitPrice());
            oi.setPriceSource(qi.getPriceSource());
            oi.setPriceOverridden("MANUAL_OVERRIDE".equals(qi.getPriceSource()));
            oi.setDiscountPercent(qi.getDiscountPercent());
            oi.setTaxRatePercent(qi.getTaxRatePercent());
            oi.setTaxableValue(qi.getTaxableValue());
            oi.setCgst(qi.getCgst());
            oi.setSgst(qi.getSgst());
            oi.setIgst(qi.getIgst());
            oi.setLineTotal(qi.getLineTotal());
            orderItems.save(oi);
            subtotal = subtotal.add(qi.getUnitPrice().multiply(qi.getQty()).setScale(4, java.math.RoundingMode.HALF_UP));
            discountTotal = discountTotal.add(qi.getDiscountPercent().signum() == 0 ? BigDecimal.ZERO
                    : qi.getUnitPrice().multiply(qi.getQty()).multiply(qi.getDiscountPercent())
                        .divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP));
            cgst = cgst.add(qi.getCgst());
            sgst = sgst.add(qi.getSgst());
            igst = igst.add(qi.getIgst());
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

        q.setStatus(WholesaleQuotation.ST_CONVERTED);
        q.setConvertedOrderId(order.getId());
        quotations.save(q);
        audit.record("QUOTATION_CONVERTED", "WHOLESALE_QUOTATION", q.getId(),
                Map.of("quoteNo", q.getQuoteNo(), "orderNo", order.getOrderNo(),
                        "orderId", order.getId().toString()));
        return order.getId();
    }

    // ------------------------------------------------------------------ reads

    public WholesaleQuotation requireEditable(UUID id) {
        WholesaleQuotation q = quotations.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Quotation not found"));
        if (List.of(WholesaleQuotation.ST_CONVERTED, WholesaleQuotation.ST_CANCELLED,
                WholesaleQuotation.ST_EXPIRED).contains(q.getStatus())) {
            throw new ApiExceptions.ValidationException("Quotation is " + q.getStatus() + " and immutable");
        }
        return q;
    }

    public Page<WholesaleQuotation> search(String status, UUID customerId, UUID salespersonId, int page, int size) {
        return quotations.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, customerId, salespersonId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional
    public WholesaleDtos.QuotationView view(UUID id) {
        WholesaleQuotation q = quotations.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Quotation not found"));
        if (q.isExpiredByDate(creditToday())) {
            q.setStatus(WholesaleQuotation.ST_EXPIRED);
            quotations.save(q);
        }
        return view(q);
    }

    private WholesaleDtos.QuotationView view(WholesaleQuotation q) {
        Customer customer = pricing.requireCustomer(q.getCustomerId());
        String salespersonName = q.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, q.getSalespersonId());
        List<WholesaleDtos.QuoteItemView> items = new ArrayList<>();
        for (WholesaleQuotationItem qi : quoteItems.findByQuotationIdOrderByLineNoAsc(q.getId())) {
            items.add(new WholesaleDtos.QuoteItemView(qi.getId(), qi.getLineNo(), qi.getVariantId(),
                    qi.getSku(), qi.getProductName(), qi.getSizeValue(), qi.getColorName(), qi.getQty(),
                    qi.getUnitPrice(), qi.getPriceSource(), qi.getDiscountPercent(), qi.getTaxRatePercent(),
                    qi.getTaxableValue(), qi.getCgst(), qi.getSgst(), qi.getIgst(), qi.getLineTotal()));
        }
        boolean canConvert = WholesaleQuotation.ST_ACCEPTED.equals(q.getStatus());
        return new WholesaleDtos.QuotationView(q.getId(), q.getQuoteNo(), q.getCustomerId(),
                customer.getBusinessName(), q.getStatus(), q.getValidUntil(), q.getDeliveryNotes(),
                q.getPaymentTerms(), q.getInternalNotes(), q.getSalespersonId(), salespersonName,
                q.getSubtotal(), q.getDiscountTotal(), q.getTaxTotal(), q.getCgstTotal(), q.getSgstTotal(),
                q.getIgstTotal(), q.getGrandTotal(), q.getConvertedOrderId(), q.getCreatedAt().toString(),
                q.getVersion(), canConvert, items);
    }

    private LocalDate creditToday() {
        return LocalDate.now(CreditService.IST);
    }
}
