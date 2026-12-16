package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.shared.api.ApiExceptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.Map;

/**
 * Transactional webhook processing (split from WebhookService so the
 * MANDATORY audit contract always runs inside a real transaction —
 * self-invocation would bypass the proxy).
 */
@Service
public class WebhookProcessor {

    private final WebhookEventRepository events;
    private final ExternalOrderRepository ordersRepo;
    private final ExternalPaymentReferenceRepository paymentsRepo;
    private final ChannelService channels;
    private final OrderImportService orderImports;
    private final IntegrationErrorService errors;
    private final AuditService audit;
    private final tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.ObjectMapper();

    public WebhookProcessor(WebhookEventRepository events, ExternalOrderRepository ordersRepo,
                            ExternalPaymentReferenceRepository paymentsRepo, ChannelService channels,
                            OrderImportService orderImports, IntegrationErrorService errors,
                            AuditService audit) {
        this.events = events;
        this.ordersRepo = ordersRepo;
        this.paymentsRepo = paymentsRepo;
        this.channels = channels;
        this.orderImports = orderImports;
        this.errors = errors;
        this.audit = audit;
    }

    @Transactional
    public void reject(WebhookEvent event, SalesChannel channel, String eventId, String reason) {
        event.setStatus("REJECTED_SIGNATURE");
        events.save(event);
        audit.record("WEBHOOK_REJECTED", "WEBHOOK_EVENT", event.getId(),
                Map.of("channel", channel.getCode(), "eventId", eventId, "reason", reason));
    }

    /** Process one stored event: order.created / order.cancelled / payment.updated / return.created. */
    @Transactional
    public void process(WebhookEvent event, SalesChannel channel) {
        event.setStatus("PROCESSING");
        events.save(event);
        try {
            JsonNode body = mapper.readTree(event.getPayload());
            JsonNode order = body.path("order");
            String externalOrderId = text(order, "externalOrderId", "id", "orderNumber");
            switch (event.getEventType()) {
                case "order.created" -> {
                    if (order.isMissingNode()) {
                        throw new ApiExceptions.ValidationException("order.created payload requires an 'order' object");
                    }
                    IntegrationsDtos.OrderImportRequest req = new IntegrationsDtos.OrderImportRequest(
                            externalOrderId,
                            text(order, "externalOrderNo", "orderNumber", null),
                            text(order, "externalStatus", "status", null),
                            text(order, "customerName", null, null),
                            text(order, "customerMobile", null, null),
                            order.path("shippingAddress").isMissingNode() ? null
                                    : mapper.writeValueAsString(order.path("shippingAddress")),
                            order.hasNonNull("orderDate") ? order.path("orderDate").asText() : null,
                            decimal(order, "subtotal"), decimal(order, "discountTotal"),
                            decimal(order, "taxTotal"), decimal(order, "shippingCharge"),
                            decimal(order, "totalAmount"),
                            text(order, "paymentMethod", null, null),
                            text(order, "paymentStatus", "externalPaymentStatus", null),
                            parseItems(order.path("items")));
                    try {
                        UUID id = orderImports.importOrder(channel.getId(), req, "WEBHOOK");
                        markReviewedIfMapped(id);
                        event.setStatus("PROCESSED");
                    } catch (ApiExceptions.ConflictException duplicate) {
                        // update-or-acknowledge, never a second order
                        orderImports.acknowledgeExisting(channel.getId(), externalOrderId,
                                text(order, "externalStatus", "status", null));
                        event.setStatus("PROCESSED");
                    }
                }
                case "order.cancelled" -> {
                    ExternalOrder o = requireOrder(channel, externalOrderId);
                    orderImports.cancelOrder(o.getId(), text(body, "reason", null, null));
                    event.setStatus("PROCESSED");
                }
                case "payment.updated" -> {
                    ExternalOrder o = requireOrder(channel, externalOrderId);
                    String payStatus = text(body, "paymentStatus", "status", null);
                    if (payStatus != null && List.of("PENDING", "AUTHORIZED", "CAPTURED", "PARTIALLY_PAID",
                            "FAILED", "CANCELLED", "REFUND_PROCESSING", "REFUNDED").contains(payStatus)) {
                        ExternalPaymentReference p = new ExternalPaymentReference();
                        p.setCompanyId(o.getCompanyId());
                        p.setOrderId(o.getId());
                        p.setProvider(channel.getCode() + " webhook");
                        p.setExternalTxnId(text(body, "transactionId", "txnId",
                                externalOrderId + "-PAY"));
                        p.setAmount(body.hasNonNull("amount")
                                ? body.path("amount").decimalValue() : o.getTotalAmount());
                        p.setExternalStatus(payStatus);
                        p.setCurrency("INR");
                        p.setRecordedAt(OffsetDateTime.now());
                        try {
                            persistPayment(p);
                        } catch (org.springframework.dao.DataIntegrityViolationException dup) {
                            // same txn+status already recorded — keep the first, still PROCESSED
                        }
                        o.setExternalPaymentStatus(payStatus);
                        ordersSave(o);
                    } else {
                        throw new ApiExceptions.ValidationException("payment.updated carries an unknown status");
                    }
                    event.setStatus("PROCESSED");
                }
                case "return.created" -> {
                    ExternalOrder o = requireOrder(channel, externalOrderId);
                    IntegrationsDtos.ReturnRefUpsert req = new IntegrationsDtos.ReturnRefUpsert(
                            text(body, "externalReturnId", "returnId", null),
                            o.getId(),
                            "REQUESTED",
                            body.hasNonNull("refundAmount") ? body.path("refundAmount").decimalValue()
                                    : BigDecimal.ZERO,
                            text(body, "refundReference", null, null),
                            text(body, "externalStatus", "status", null));
                    orderImports.importReturn(channel.getId(), req);
                    event.setStatus("PROCESSED");
                }
                default -> {
                    event.setStatus("IGNORED_DUPLICATE".equals(event.getStatus())
                            ? event.getStatus() : "PROCESSED");
                    event.setLastError("Event type " + event.getEventType()
                            + " recorded; no connector behavior defined");
                }
            }
            event.setProcessedAt(OffsetDateTime.now());
            events.save(event);
        } catch (Exception e) {
            event.setProcessAttempts(event.getProcessAttempts() + 1);
            event.setLastError(trim(e.getMessage()));
            event.setStatus(event.getProcessAttempts() >= 5 ? "DEAD_LETTER" : "FAILED");
            events.save(event);
            errors.log(channel, categorize(e), "Webhook " + event.getEventId() + " processing failed: "
                    + trim(e.getMessage()), "WEBHOOK_EVENT", event.getId().toString());
            audit.record("WEBHOOK_PROCESS_FAILED", "WEBHOOK_EVENT", event.getId(),
                    Map.of("eventId", event.getEventId(), "attempt", event.getProcessAttempts()));
            if (event.getStatus().equals("REJECTED_SIGNATURE")) {
                throw e;
            }
        }
    }

    private void markReviewedIfMapped(UUID orderId) {
        var o = orderImports.view(orderId);
        boolean allMapped = o.items().stream().allMatch(i -> "MAPPED".equals(i.mappingStatus()));
        if (allMapped) {
            ExternalOrder entity = orderImports.require(orderId);
            entity.setReviewStatus("REVIEWED");
            ordersRepo.save(entity);
        }
    }

    private ExternalOrder requireOrder(SalesChannel channel, String externalOrderId) {
        if (externalOrderId == null) {
            throw new ApiExceptions.ValidationException("Payload is missing the external order id");
        }
        return ordersRepo.findByChannelIdAndExternalOrderIdIgnoreCase(channel.getId(), externalOrderId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("External order not found: " + externalOrderId));
    }

    private void persistPayment(ExternalPaymentReference p) {
        paymentsRepo.save(p);
    }

    private void ordersSave(ExternalOrder o) {
        ordersRepo.save(o);
    }

    private List<IntegrationsDtos.ImportItem> parseItems(tools.jackson.databind.JsonNode itemsNode) {
        List<IntegrationsDtos.ImportItem> out = new java.util.ArrayList<>();
        if (itemsNode.isArray()) {
            for (tools.jackson.databind.JsonNode n : itemsNode) {
                out.add(new IntegrationsDtos.ImportItem(
                        text(n, "externalSku", "sku", null),
                        text(n, "productName", "name", null),
                        text(n, "sizeValue", "size", null),
                        text(n, "colorName", "color", null),
                        n.hasNonNull("qty") ? n.path("qty").decimalValue() : BigDecimal.ONE,
                        n.hasNonNull("unitPrice") ? n.path("unitPrice").decimalValue() : BigDecimal.ZERO,
                        n.hasNonNull("taxAmount") ? n.path("taxAmount").decimalValue() : BigDecimal.ZERO));
            }
        }
        return out;
    }

    private static String text(tools.jackson.databind.JsonNode node, String f1, String f2, String f3) {
        if (node == null || node.isMissingNode()) return null;
        for (String f : new String[]{f1, f2, f3}) {
            if (f != null && node.hasNonNull(f)) return node.path(f).asText();
        }
        return null;
    }

    private static BigDecimal decimal(tools.jackson.databind.JsonNode node, String field) {
        return node == null || node.path(field).isMissingNode() || !node.path(field).isNumber()
                ? BigDecimal.ZERO : node.path(field).decimalValue();
    }

    private static String trim(String s) {
        return s == null ? null : s.length() > 480 ? s.substring(0, 480) : s;
    }

    private static String categorize(Exception e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        if (m.contains("signature")) return "AUTHENTICATION_ERROR";
        if (m.contains("mapping") || m.contains("sku")) return "SKU_MAPPING_ERROR";
        if (m.contains("duplicate")) return "DUPLICATE_EVENT";
        if (m.contains("validation")) return "INVALID_PAYLOAD";
        return "ORDER_IMPORT_ERROR";
    }
}
