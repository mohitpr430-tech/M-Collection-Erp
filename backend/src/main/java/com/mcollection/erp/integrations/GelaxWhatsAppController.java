package com.mcollection.erp.integrations;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mcollection.erp.identity.Permissions;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class GelaxWhatsAppController {

    private final GelaxWhatsAppService service;
    private final ObjectMapper mapper = new ObjectMapper();

    public GelaxWhatsAppController(GelaxWhatsAppService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/integrations/whatsapp/status")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ACCESS + "')")
    public Map<String, Object> status() {
        return service.getStatus();
    }

    @PostMapping("/api/v1/integrations/whatsapp/connect")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CREDENTIAL_MANAGE + "')")
    public Map<String, Object> connect(@RequestBody Map<String, Object> req) {
        return service.connect(req);
    }

    @PostMapping("/api/v1/integrations/whatsapp/disconnect")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CREDENTIAL_MANAGE + "')")
    public Map<String, Object> disconnect() {
        return service.setConnectionStatus("DISCONNECTED");
    }

    @PostMapping("/api/v1/integrations/whatsapp/reconnect")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CREDENTIAL_MANAGE + "')")
    public Map<String, Object> reconnect() {
        return service.setConnectionStatus("CONNECTED");
    }

    @GetMapping("/api/v1/integrations/whatsapp/templates")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ACCESS + "')")
    public List<Map<String, Object>> templates() {
        return service.listTemplates();
    }

    @PutMapping("/api/v1/integrations/whatsapp/templates/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CREDENTIAL_MANAGE + "')")
    public Map<String, Object> updateTemplate(@PathVariable UUID id, @RequestBody Map<String, Object> req) {
        return service.updateTemplate(id, req);
    }

    @GetMapping("/api/v1/integrations/whatsapp/messages")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ACCESS + "')")
    public List<Map<String, Object>> messages(@RequestParam(required = false) String status) {
        return service.listMessages(status);
    }

    @PostMapping("/api/v1/integrations/whatsapp/messages/{id}/retry")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ACCESS + "')")
    public Map<String, Object> retry(@PathVariable UUID id) {
        return service.retryMessage(id);
    }

    @PostMapping("/api/v1/integrations/whatsapp/send-manual")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ACCESS + "')")
    public Map<String, Object> sendManual(@RequestBody Map<String, String> req) {
        return service.dispatchEvent(
                req.getOrDefault("eventKey", "PENDING_PAYMENT"),
                req.getOrDefault("channelKey", "ALL"),
                req.getOrDefault("recipientName", "Customer"),
                req.get("recipientPhone"),
                req,
                "MANUAL",
                null,
                null
        );
    }

    @GetMapping("/api/v1/public/whatsapp/webhook")
    public ResponseEntity<String> verifyWebhook(
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if ("subscribe".equals(mode) && service.verifyWebhookToken(token)) {
            return ResponseEntity.ok(challenge != null ? challenge : "");
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Forbidden");
    }

    @PostMapping("/api/v1/public/whatsapp/webhook")
    public Map<String, Object> webhookEvent(@RequestBody String rawBody) {
        try {
            JsonNode root = mapper.readTree(rawBody);
            for (JsonNode entry : root.path("entry")) {
                for (JsonNode change : entry.path("changes")) {
                    for (JsonNode st : change.path("value").path("statuses")) {
                        service.processWebhookStatus(st.path("id").asText(null), st.path("status").asText(null));
                    }
                }
            }
        } catch (Exception ignored) {
            // Ignore malformed webhook payloads safely
        }
        return Map.of("ok", true);
    }
}
