package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Webhook inbox: verify → store → process exactly once.
 *
 * Security (WEBHOOK-SECURITY.md): hex HMAC-SHA256 over the raw body with the
 * channel secret (GenericWebhookConnector.scheme), 300 s timestamp tolerance,
 * replay protection via UNIQUE(channel_id, event_id), invalid-signature and
 * stale events stored with REJECTED_* status for audit. Payloads are kept in
 * jsonb for authorized inspection; never logged to application logs.
 */
@Service
public class WebhookService {

    private final WebhookEventRepository events;
    private final ExternalOrderRepository ordersRepo;
    private final ExternalPaymentReferenceRepository paymentsRepo;
    private final ChannelService channels;
    private final OrderImportService orderImports;
    private final IntegrationErrorService errors;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final ObjectMapper mapper = new ObjectMapper();

    public WebhookService(WebhookEventRepository events, ExternalOrderRepository ordersRepo,
                          ExternalPaymentReferenceRepository paymentsRepo,
                          ChannelService channels, OrderImportService orderImports,
                          IntegrationErrorService errors, CompanyRepository companies,
                          AuditService audit, WebhookProcessor processor) {
        this.events = events;
        this.ordersRepo = ordersRepo;
        this.paymentsRepo = paymentsRepo;
        this.channels = channels;
        this.orderImports = orderImports;
        this.errors = errors;
        this.companies = companies;
        this.audit = audit;
        this.processor = processor;
    }

    /** Public entry point — signature IS the authentication. Returns the event state. */
    public Map<String, Object> receive(String channelCode, String eventId, String eventType,
                                       String signature, String timestamp, String rawBody,
                                       String sourceIp) {
        SalesChannel channel;
        try {
            channel = channels.requireByCode(channelCode);
        } catch (ApiExceptions.NotFoundException e) {
            throw new ApiExceptions.NotFoundException("Unknown channel");
        }
        // fast replay check before heavy processing
        if (events.existsByChannelIdAndEventId(channel.getId(), eventId)) {
            var existing = events.findByChannelIdAndEventId(channel.getId(), eventId).orElseThrow();
            return Map.of("status", existing.getStatus(), "eventId", eventId,
                    "duplicate", true);
        }

        GenericWebhookConnector connector = connectorFor(channel);
        boolean valid = hasCredentials(channel)
                && GenericWebhookConnector.signatureValid(secretOf(channel), rawBody, timestamp, signature);

        WebhookEvent event = new WebhookEvent();
        event.setCompanyId(channel.getCompanyId());
        event.setChannelId(channel.getId());
        event.setEventId(eventId);
        event.setEventType(eventType);
        event.setSignatureValid(valid);
        event.setPayload(rawBody == null ? "{}" : rawBody);
        event.setSourceIp(sourceIp);
        event.setReceivedAt(OffsetDateTime.now());
        event.setProcessAttempts(0);
        if (!valid) {
            reject(event, channel, eventId, signature == null ? "missing signature"
                    : "signature/timestamp verification failed");
            throw new ApiExceptions.ValidationException("Webhook signature verification failed");
        }
        event.setStatus("PENDING");
        try {
            events.save(event);
        } catch (org.springframework.dao.DataIntegrityViolationException race) {
            // concurrent delivery of the same event: exactly-once by constraint
            var existing = events.findByChannelIdAndEventId(channel.getId(), eventId).orElseThrow();
            return Map.of("status", existing.getStatus(), "eventId", eventId, "duplicate", true);
        }
        processor.process(event, channel);
        return Map.of("status", event.getStatus(), "eventId", eventId, "duplicate", false);
    }

    /** Rejection persistence (transactional via the processor bean). */
    private void reject(WebhookEvent event, SalesChannel channel, String eventId, String reason) {
        processor.reject(event, channel, eventId, reason);
        throw new ApiExceptions.ValidationException("Webhook signature verification failed");
    }

    private final WebhookProcessor processor;

    private List<IntegrationsDtos.ImportItem> parseItems(JsonNode itemsNode) {
        List<IntegrationsDtos.ImportItem> out = new ArrayList<>();
        if (itemsNode.isArray()) {
            for (JsonNode n : itemsNode) {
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

    private static String text(JsonNode node, String f1, String f2, String f3) {
        if (node == null || node.isMissingNode()) return null;
        for (String f : new String[]{f1, f2, f3}) {
            if (f != null && node.hasNonNull(f)) return node.path(f).asText();
        }
        return null;
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return node == null || node.path(field).isMissingNode() || !node.path(field).isNumber()
                ? BigDecimal.ZERO : node.path(field).decimalValue();
    }

    private static String categorize(Exception e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        if (m.contains("signature")) return "AUTHENTICATION_ERROR";
        if (m.contains("mapping") || m.contains("sku")) return "SKU_MAPPING_ERROR";
        if (m.contains("duplicate")) return "DUPLICATE_EVENT";
        if (m.contains("validation")) return "INVALID_PAYLOAD";
        return "ORDER_IMPORT_ERROR";
    }

    private static String trim(String s) {
        return s == null ? null : s.length() > 480 ? s.substring(0, 480) : s;
    }

    private GenericWebhookConnector connectorFor(SalesChannel channel) {
        return (GenericWebhookConnector) channels.connectorFor(channel);
    }

    private boolean hasCredentials(SalesChannel channel) {
        return channels.hasCredentials(channel.getId());
    }

    private String secretOf(SalesChannel channel) {
        return channels.primarySecret(channel);
    }

    private ExternalOrder orderImportLookup(UUID channelId, String externalOrderId) {
        return ordersRepo.findByChannelIdAndExternalOrderIdIgnoreCase(channelId, externalOrderId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("External order not found: " + externalOrderId));
    }

    private void persistPayment(ExternalPaymentReference p) {
        paymentsRepo.save(p);
    }

    private void ordersSave(ExternalOrder o) {
        ordersRepo.save(o);
    }
}
