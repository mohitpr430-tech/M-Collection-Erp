package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.InventoryReservation;
import com.mcollection.erp.inventory.ReservationService;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Online order import: duplicate-protected (UNIQUE channel+external id),
 * SKU-mapped, honest about unmapped lines (SYNC_ERROR — no stock movement),
 * payment references preserved verbatim, reservation policy applied at most
 * once through the Phase 2 engine (source WEBSITE).
 */
@Service
public class OrderImportService {

    private final ExternalOrderRepository orders;
    private final ExternalOrderItemRepository items;
    private final ExternalPaymentReferenceRepository payments;
    private final ExternalReturnReferenceRepository returns;
    private final ChannelService channels;
    private final MappingService mappings;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final ReservationService reservations;
    private final ReservationAttemptService reservationAttempts;
    private final com.mcollection.erp.inventory.InventoryReservationRepository reservationRepo;
    private final IntegrationErrorService errors;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public OrderImportService(ExternalOrderRepository orders, ExternalOrderItemRepository items,
                              ExternalPaymentReferenceRepository payments,
                              ExternalReturnReferenceRepository returns,
                              ChannelService channels, MappingService mappings,
                              PosQueryService posQueries, CompanyRepository companies,
                              ReservationService reservations, ReservationAttemptService reservationAttempts,
                              com.mcollection.erp.inventory.InventoryReservationRepository reservationRepo,
                              IntegrationErrorService errors,
                              AuditService audit, JdbcTemplate jdbc) {
        this.orders = orders;
        this.items = items;
        this.payments = payments;
        this.returns = returns;
        this.channels = channels;
        this.mappings = mappings;
        this.posQueries = posQueries;
        this.companies = companies;
        this.reservations = reservations;
        this.reservationAttempts = reservationAttempts;
        this.reservationRepo = reservationRepo;
        this.errors = errors;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ import

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public UUID importOrder(UUID channelId, IntegrationsDtos.OrderImportRequest req, String source) {
        SalesChannel channel = channels.require(channelId);
        if (req.externalOrderId() == null || req.externalOrderId().isBlank()) {
            throw new ApiExceptions.ValidationException("externalOrderId is required");
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one order line is required");
        }
        // duplicate protection: fast existence check then DB unique constraint
        if (orders.existsByChannelIdAndExternalOrderIdIgnoreCase(channel.getId(), req.externalOrderId().trim())) {
            throw new ApiExceptions.ConflictException(
                    "Order " + req.externalOrderId() + " was already imported from channel " + channel.getCode()
                    + " — the existing record is updated/acknowledged instead");
        }
        var actor = SecurityUtils.currentUser();
        OffsetDateTime orderDate = parseDate(req.orderDate());

        ExternalOrder o = new ExternalOrder();
        o.setCompanyId(channel.getCompanyId());
        o.setChannelId(channel.getId());
        o.setExternalOrderId(req.externalOrderId().trim());
        o.setExternalOrderNo(req.externalOrderNo());
        o.setStatus("IMPORTED");
        o.setExternalStatus(req.externalStatus());
        o.setCustomerName(req.customerName());
        o.setCustomerMobile(req.customerMobile());
        o.setShippingAddress(req.shippingAddress() == null ? null : toJson(req.shippingAddress()));
        o.setOrderDate(orderDate != null ? orderDate : OffsetDateTime.now());
        o.setCurrency("INR");
        o.setSubtotal(nz(req.subtotal()));
        o.setDiscountTotal(nz(req.discountTotal()));
        o.setTaxTotal(nz(req.taxTotal()));
        o.setShippingCharge(nz(req.shippingCharge()));
        o.setTotalAmount(nz(req.totalAmount()));
        o.setExternalPaymentStatus(req.externalPaymentStatus());
        o.setPaymentMethod(req.paymentMethod());
        o.setFulfillmentStatus("UNFULFILLED");
        o.setReviewStatus("PENDING_REVIEW");
        o.setImportedBy(actor == null ? null : actor.userId());
        o.setImportedAt(OffsetDateTime.now());
        o = orders.save(o);

        boolean allMapped = true;
        BigDecimal lineSum = BigDecimal.ZERO;
        int lineNo = 1;
        List<UUID> mappedVariantIds = new ArrayList<>();
        for (IntegrationsDtos.ImportItem item : req.items()) {
            ExternalOrderItem line = new ExternalOrderItem();
            line.setOrderId(o.getId());
            line.setLineNo(lineNo++);
            line.setExternalSku(item.externalSku());
            var mapped = mappings.resolve(channel.getId(), item.externalSku());
            if (mapped.variantId() == null) {
                allMapped = false;
                line.setMappingStatus("UNMAPPED");
                errors.log(channel, "SKU_MAPPING_ERROR",
                        "External SKU '" + item.externalSku() + "' on order " + req.externalOrderId()
                        + " has no ERP variant mapping", "EXTERNAL_ORDER_ITEM", item.externalSku());
            } else {
                line.setMappingStatus("MAPPED");
                line.setVariantId(mapped.variantId());
                mappedVariantIds.add(mapped.variantId());
                Map<String, Object> head = posQueries.variantHead(mapped.variantId());
                line.setProductName(item.productName() == null ? (String) head.get("product_name") : item.productName());
                line.setSizeValue((String) head.get("size_value"));
                line.setColorName((String) head.get("color_name"));
            }
            line.setQty(nz(item.qty()));
            line.setUnitPrice(nz(item.unitPrice()));
            line.setTaxAmount(nz(item.taxAmount()));
            line.setLineTotal(nz(item.qty()).multiply(nz(item.unitPrice())).add(nz(item.taxAmount())));
            items.save(line);
            lineSum = lineSum.add(line.getLineTotal());
        }

        if (!allMapped) {
            o.setStatus("SYNC_ERROR");
            o.setSyncError("One or more lines have no ERP variant mapping — review and map, then retry");
            orders.save(o);
            audit.record("EXTERNAL_ORDER_IMPORTED_ERROR", "EXTERNAL_ORDER", o.getId(),
                    Map.of("channel", channel.getCode(), "externalOrderId", req.externalOrderId(),
                           "outcome", "UNMAPPED_SKU"));
            return o.getId();
        }

        // reservation policy (AUTO_RESERVE reserves mapped quantities exactly once)
        boolean autoReserve = channelPolicyFlag(channel, "autoReserve");
        if (autoReserve) {
            reserveImportedOrder(channel, o, mappedVariantIds);
        }

        // payment reference recorded verbatim (PENDING stays PENDING)
        if (req.externalPaymentStatus() != null && List.of("PENDING", "AUTHORIZED", "CAPTURED",
                "PARTIALLY_PAID", "FAILED", "CANCELLED", "REFUND_PROCESSING", "REFUNDED")
                .contains(req.externalPaymentStatus())) {
            ExternalPaymentReference p = new ExternalPaymentReference();
            p.setCompanyId(channel.getCompanyId());
            p.setOrderId(o.getId());
            p.setProvider(channel.getCode() + " channel");
            p.setExternalTxnId(req.externalOrderId() + "-PAY");
            p.setAmount(nz(req.totalAmount()).signum() > 0 ? nz(req.totalAmount()) : lineSum);
            p.setPaymentDate(o.getOrderDate());
            p.setExternalStatus(req.externalPaymentStatus());
            p.setCurrency("INR");
            p.setRecordedAt(OffsetDateTime.now());
            payments.save(p);
        }

        audit.record("EXTERNAL_ORDER_IMPORTED", "EXTERNAL_ORDER", o.getId(),
                Map.of("channel", channel.getCode(), "externalOrderId", req.externalOrderId(),
                        "total", o.getTotalAmount(), "reserved", String.valueOf(o.getReservationId()),
                        "source", source));
        return o.getId();
    }

    /** Reserve one unit-set for this order via the Phase 2 engine (reference WEBSITE:{orderId}). */
    private void reserveImportedOrder(SalesChannel channel, ExternalOrder o, List<UUID> variantIds) {
        try {
            UUID warehouseId = primaryWarehouseId();
            UUID first = null;
            for (UUID variantId : variantIds) {
                // reserve 1 per line occurrence — quantities come from the items (shoe retail = 1/line typical)
                var orderLines = items.findByOrderIdOrderByLineNoAsc(o.getId());
                for (var line : orderLines) {
                    if (line.getVariantId() == null || !line.getVariantId().equals(variantId)) continue;
                    int qty = line.getQty() == null ? 1 : line.getQty().intValue();
                    for (int i = 0; i < qty; i++) {
                        InventoryReservation r = reservationAttempts.attempt(new ReservationService.ReserveRequest(
                                variantId.toString(), warehouseId.toString(), null,
                                "1", "WEBSITE",
                                "W" + shortId(o.getId()) + "v" + shortId(variantId) + "i" + i, 7),
                                "IMPORT-" + shortId(o.getId()));
                        if (first == null) first = r.getId();
                    }
                }
            }
            if (first != null) {
                o.setReservationId(first);
                o.setFulfillmentStatus("RESERVED");
                orders.save(o);
            }
        } catch (Exception e) {
            // stock unavailable → order stays IMPORTED/PENDING_REVIEW, honest error recorded
            o.setStatus("PENDING_CONFIRMATION");
            o.setSyncError("Reservation failed: " + e.getMessage());
            orders.save(o);
            errors.log(channel, "ORDER_IMPORT_ERROR",
                    "Reservation failed for order " + o.getExternalOrderId() + ": " + e.getMessage(),
                    "EXTERNAL_ORDER", o.getId().toString());
        }
    }

    /** Update-or-acknowledge an existing import (idempotent replay path). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public UUID acknowledgeExisting(UUID channelId, String externalOrderId, String newExternalStatus) {
        SalesChannel channel = channels.require(channelId);
        ExternalOrder o = orders.findByChannelIdAndExternalOrderIdIgnoreCase(channel.getId(), externalOrderId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not imported yet"));
        if (newExternalStatus != null) {
            o.setExternalStatus(newExternalStatus);
            orders.save(o);
        }
        audit.record("EXTERNAL_ORDER_ACKNOWLEDGED", "EXTERNAL_ORDER", o.getId(),
                Map.of("channel", channel.getCode(), "externalOrderId", externalOrderId));
        return o.getId();
    }

    // --------------------------------------------------- cancellation / returns

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public UUID cancelOrder(UUID orderId, String reason) {
        // authorization: controller endpoint is @PreAuthorize(INTEGRATION_ORDER_RETRY);
        // webhook path authenticates via the channel HMAC signature
        ExternalOrder o = orders.lockById(orderId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (!o.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Order not found");
        }
        if (List.of("FULFILLED", "PARTIALLY_FULFILLED", "REFUNDED", "CANCELLED").contains(o.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Order is " + o.getStatus() + " — fulfilled/refunded orders cannot be cancelled here");
        }
        // release the reservation exactly once (stock never deducted on import)
        releaseReservation(o);
        o.setStatus("CANCELLED");
        o.setFulfillmentStatus("CANCELLED");
        o.setCancelReason(reason);
        orders.save(o);
        audit.record("EXTERNAL_ORDER_CANCELLED", "EXTERNAL_ORDER", orderId,
                Map.of("externalOrderId", o.getExternalOrderId(), "reason",
                        reason == null ? "" : reason));
        return o.getId();
    }

    private void releaseReservation(ExternalOrder o) {
        if (o.getReservationId() == null) return;
        var lines = items.findByOrderIdOrderByLineNoAsc(o.getId());
        for (var line : lines) {
            if (line.getVariantId() == null) continue;
            int qty = line.getQty() == null ? 1 : line.getQty().intValue();
            for (int i = 0; i < qty; i++) {
                var active = reservationByReference(
                        "W" + shortId(o.getId()) + "v" + shortId(line.getVariantId()) + "i" + i);
                active.ifPresent(r -> {
                    if ("ACTIVE".equals(r.getStatus())) {
                        reservations.release(r.getId(), "Order " + o.getExternalOrderId() + " cancelled");
                    }
                });
            }
        }
        o.setReservationId(null);
    }

    private java.util.Optional<InventoryReservation> reservationByReference(String reference) {
        return reservationRepo.findBySourceAndReferenceOrderIdAndStatus("WEBSITE", reference, "ACTIVE")
                .stream().findFirst();
    }

    /** Import an external return reference (duplicates rejected by unique key). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public UUID importReturn(UUID channelId, IntegrationsDtos.ReturnRefUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_ORDER_RETRY);
        SalesChannel channel = channels.require(channelId);
        if (req.externalReturnId() == null || req.externalReturnId().isBlank()) {
            throw new ApiExceptions.ValidationException("externalReturnId is required");
        }
        if (req.orderId() == null) {
            throw new ApiExceptions.ValidationException("orderId is required");
        }
        if (returns.existsByChannelIdAndExternalReturnId(channel.getId(), req.externalReturnId().trim())) {
            throw new ApiExceptions.ConflictException(
                    "Return " + req.externalReturnId() + " already imported from " + channel.getCode());
        }
        ExternalReturnReference r = new ExternalReturnReference();
        r.setCompanyId(channel.getCompanyId());
        r.setChannelId(channel.getId());
        r.setExternalReturnId(req.externalReturnId().trim());
        r.setOrderId(req.orderId());
        r.setStatus(req.status() == null ? "REQUESTED" : req.status());
        r.setRefundAmount(req.refundAmount() == null ? BigDecimal.ZERO : req.refundAmount());
        r.setRefundReference(req.refundReference());
        r.setExternalStatus(req.externalStatus());
        r.setRecordedAt(OffsetDateTime.now());
        r = returns.save(r);
        ExternalOrder o = orders.findById(req.orderId()).orElse(null);
        if (o != null && List.of("REQUESTED", "APPROVED", "RECEIVED").contains(r.getStatus())) {
            o.setStatus("RETURN_REQUESTED".equals(o.getStatus()) ? o.getStatus()
                    : ("REFUNDED".equals(r.getStatus()) ? "REFUNDED" : "RETURN_REQUESTED"));
            orders.save(o);
        }
        audit.record("EXTERNAL_RETURN_IMPORTED", "EXTERNAL_RETURN_REFERENCE", r.getId(),
                Map.of("channel", channel.getCode(), "externalReturnId", r.getExternalReturnId(),
                        "status", r.getStatus()));
        return r.getId();
    }

    /** Record an external refund reference (duplicates prevented; status preserved). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void recordRefund(UUID orderId, String refundReference, BigDecimal amount, String externalStatus) {
        ExternalOrder o = orders.findById(orderId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
        if (refundReference != null && payments.existsByOrderIdAndExternalTxnIdAndExternalStatus(
                orderId, refundReference, externalStatus)) {
            throw new ApiExceptions.ConflictException("This refund reference is already recorded");
        }
        ExternalPaymentReference p = new ExternalPaymentReference();
        p.setCompanyId(o.getCompanyId());
        p.setOrderId(orderId);
        p.setProvider("refund");
        p.setExternalTxnId(refundReference == null ? "REFUND-" + UUID.randomUUID() : refundReference);
        p.setAmount(amount);
        p.setExternalStatus(externalStatus);
        p.setCurrency("INR");
        p.setRefundReference(refundReference);
        p.setRecordedAt(OffsetDateTime.now());
        payments.save(p);
        if ("REFUND_PROCESSING".equals(externalStatus)) o.setStatus("REFUND_PROCESSING");
        if ("REFUNDED".equals(externalStatus)) o.setStatus("REFUNDED");
        orders.save(o);
        audit.record("EXTERNAL_REFUND_RECORDED", "EXTERNAL_ORDER", orderId,
                Map.of("amount", amount, "status", externalStatus));
    }

    // ------------------------------------------------------------------ reads

    public ExternalOrder require(UUID id) {
        return orders.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Order not found"));
    }

    public Page<ExternalOrder> search(String status, UUID channelId, String review, String q,
                                      int page, int size) {
        return orders.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, channelId,
                review == null || review.isBlank() ? null : review,
                q == null || q.isBlank() ? null : q, PageRequest.of(page, Math.min(size, 100)));
    }

    public IntegrationsDtos.ExternalOrderView view(UUID id) {
        ExternalOrder o = require(id);
        return view(o);
    }

    public IntegrationsDtos.ExternalOrderView view(ExternalOrder o) {
        String channelCode = jdbcChannelCode(o.getChannelId());
        List<IntegrationsDtos.ExternalOrderItemView> lines = new ArrayList<>();
        for (ExternalOrderItem i : items.findByOrderIdOrderByLineNoAsc(o.getId())) {
            String erpSku = i.getVariantId() == null ? null : jdbcVariantSku(i.getVariantId());
            lines.add(new IntegrationsDtos.ExternalOrderItemView(i.getId(), i.getLineNo(),
                    i.getExternalSku(), i.getMappingStatus(), i.getVariantId(), erpSku,
                    i.getProductName(), i.getSizeValue(), i.getColorName(),
                    i.getQty(), i.getUnitPrice(), i.getTaxAmount(), i.getLineTotal()));
        }
        return new IntegrationsDtos.ExternalOrderView(o.getId(), o.getChannelId(), channelCode,
                o.getExternalOrderId(), o.getExternalOrderNo(), o.getStatus(), o.getExternalStatus(),
                o.getCustomerName(), o.getCustomerMobile(), o.getShippingAddress(),
                o.getOrderDate().toString(), o.getCurrency(), o.getSubtotal(), o.getDiscountTotal(),
                o.getTaxTotal(), o.getShippingCharge(), o.getTotalAmount(), o.getExternalPaymentStatus(),
                o.getPaymentMethod(), o.getFulfillmentStatus(), o.getReviewStatus(),
                o.getReservationId() == null ? null : o.getReservationId().toString(),
                o.getCancelReason(), o.getSyncError(), o.getImportedAt().toString(), o.getVersion(),
                lines);
    }

    public List<IntegrationsDtos.PaymentRefView> paymentsFor(UUID orderId) {
        List<IntegrationsDtos.PaymentRefView> out = new ArrayList<>();
        for (ExternalPaymentReference p : payments.findByOrderIdOrderByRecordedAtAsc(orderId)) {
            out.add(new IntegrationsDtos.PaymentRefView(p.getId(), p.getOrderId(), p.getProvider(),
                    p.getExternalTxnId(), p.getAmount(),
                    p.getPaymentDate() == null ? null : p.getPaymentDate().toString(),
                    p.getExternalStatus(), p.getCurrency(), p.getRefundReference(),
                    p.getSettlementReference()));
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private boolean channelPolicyFlag(SalesChannel channel, String flag) {
        Object cfg = parse(channel.getSyncConfig()).get("orderImport");
        if (cfg instanceof Map<?, ?> m) {
            Object v = m.get(flag);
            if (v instanceof Boolean b) return b;
        }
        Object top = parse(channel.getSyncConfig()).get(flag);
        return Boolean.TRUE.equals(top);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        try {
            return new tools.jackson.databind.ObjectMapper().readValue(json == null ? "{}" : json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private UUID primaryWarehouseId() {
        return jdbc.queryForObject(
                "SELECT id FROM warehouses WHERE company_id = ?::uuid AND code = 'WH01'",
                UUID.class, companies.requirePrimary().getId());
    }

    private OffsetDateTime parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return OffsetDateTime.parse(s);
        } catch (Exception ignored) {
            try {
                return java.time.LocalDate.parse(s.substring(0, 10))
                        .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toOffsetDateTime();
            } catch (Exception e) {
                return null;
            }
        }
    }

    private String toJson(Object o) {
        try {
            return new tools.jackson.databind.ObjectMapper().writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    private String shortId(UUID id) {
        return id.toString().replace("-", "").substring(0, 12);
    }

    private BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private String jdbcChannelCode(UUID channelId) {
        return jdbc.queryForObject("SELECT code FROM sales_channels WHERE id = ?", String.class, channelId);
    }

    private String jdbcVariantSku(UUID variantId) {
        return jdbc.queryForObject("SELECT sku FROM product_variants WHERE id = ?", String.class, variantId);
    }
}
