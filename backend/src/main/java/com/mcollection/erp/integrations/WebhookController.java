package com.mcollection.erp.integrations;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public webhook intake (mounted under /api/v1/public — no session auth).
 * The HMAC signature over the raw body IS the authentication; every delivery
 * (valid or not) is stored in webhook_events for audit. Raw body access via
 * a String @RequestBody so the signature verifies the exact bytes.
 */
@RestController
@RequestMapping("/api/v1/public/webhooks")
@Tag(name = "Integration webhooks")
public class WebhookController {

    private final WebhookService webhooks;
    private final ObjectMapper mapper = new ObjectMapper();

    public WebhookController(WebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @PostMapping("/{channelCode}/events")
    @Operation(summary = "Receive a signed channel webhook event")
    public ResponseEntity<Map<String, Object>> receive(
            @PathVariable String channelCode,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request) {
        String eventId = request.getHeader("X-MC-Event-Id");
        String eventType = request.getHeader("X-MC-Event-Type");
        String signature = request.getHeader("X-MC-Signature");
        String timestamp = request.getHeader("X-MC-Timestamp");
        if (eventId == null || eventId.isBlank()) {
            // fall back to an id embedded in the payload for platforms that sign envelopes
            try {
                JsonNode body = mapper.readTree(rawBody == null ? "{}" : rawBody);
                eventId = body.path("eventId").asText(null);
                if (eventType == null) eventType = body.path("eventType").asText(null);
            } catch (Exception ignored) {
                // handled below
            }
        }
        if (eventId == null || eventId.isBlank() || eventType == null || eventType.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "X-MC-Event-Id and X-MC-Event-Type headers (or payload eventId/eventType) are required"));
        }
        Map<String, Object> result = webhooks.receive(channelCode, eventId, eventType,
                signature, timestamp, rawBody, request.getRemoteAddr());
        return ResponseEntity.status("PROCESSED".equals(result.get("status"))
                && !Boolean.TRUE.equals(result.get("duplicate")) ? 200 : 202).body(result);
    }
}
