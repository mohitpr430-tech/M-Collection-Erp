package com.mcollection.erp.integrations;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * Official Meta WhatsApp Cloud API integration with Click-to-Chat fallback.
 * Never exposes access tokens to the frontend and never claims delivery without provider confirmation.
 */
@Service
public class GelaxWhatsAppService {

    private final JdbcTemplate jdbc;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GelaxWhatsAppService(JdbcTemplate jdbc, CompanyRepository companies, AuditService audit) {
        this.jdbc = jdbc;
        this.companies = companies;
        this.audit = audit;
    }

    public Map<String, Object> getStatus() {
        List<Map<String, Object>> cfgRows = jdbc.queryForList("""
                SELECT id, provider, business_name, connected_number, phone_number_id, waba_id,
                       (access_token_enc IS NOT NULL AND access_token_enc <> '') AS has_token,
                       verify_token, connection_status, last_connected_at
                FROM whatsapp_config
                LIMIT 1
                """);
        Map<String, Object> cfg = cfgRows.isEmpty() ? new LinkedHashMap<>() : new LinkedHashMap<>(cfgRows.get(0));
        if (cfg.isEmpty()) {
            cfg.put("provider", "META_CLOUD_API");
            cfg.put("business_name", "GELAX ERP");
            cfg.put("connection_status", "DISCONNECTED");
            cfg.put("has_token", false);
        }

        List<Map<String, Object>> stats = jdbc.queryForList(
                "SELECT status, COUNT(*) AS cnt FROM whatsapp_messages GROUP BY status");
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Map<String, Object> s : stats) {
            counts.put(String.valueOf(s.get("status")), ((Number) s.get("cnt")).longValue());
        }
        cfg.put("messageCounts", counts);
        return cfg;
    }

    @Transactional
    public Map<String, Object> connect(Map<String, Object> req) {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        String businessName = Objects.toString(req.get("businessName"), "GELAX ERP").trim();
        String connectedNumber = Objects.toString(req.get("connectedNumber"), "").trim();
        String phoneNumberId = Objects.toString(req.get("phoneNumberId"), "").trim();
        String wabaId = Objects.toString(req.get("wabaId"), "").trim();
        String accessToken = req.get("accessToken") != null ? String.valueOf(req.get("accessToken")).trim() : null;
        String verifyToken = Objects.toString(req.get("verifyToken"), "gelax-wa-verify").trim();

        List<UUID> existing = jdbc.queryForList("SELECT id FROM whatsapp_config WHERE company_id = ?", UUID.class, companyId);
        if (existing.isEmpty()) {
            jdbc.update("""
                    INSERT INTO whatsapp_config (id, company_id, business_name, connected_number,
                        phone_number_id, waba_id, access_token_enc, verify_token, connection_status,
                        last_connected_at, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'CONNECTED', NOW(), ?)
                    """, UUID.randomUUID(), companyId, businessName, connectedNumber,
                    phoneNumberId, wabaId, accessToken, verifyToken, userId);
        } else {
            if (accessToken != null && !accessToken.isBlank()) {
                jdbc.update("""
                        UPDATE whatsapp_config
                        SET business_name = ?, connected_number = ?, phone_number_id = ?, waba_id = ?,
                            access_token_enc = ?, verify_token = ?, connection_status = 'CONNECTED',
                            last_connected_at = NOW(), updated_by = ?, updated_at = NOW()
                        WHERE company_id = ?
                        """, businessName, connectedNumber, phoneNumberId, wabaId, accessToken, verifyToken, userId, companyId);
            } else {
                jdbc.update("""
                        UPDATE whatsapp_config
                        SET business_name = ?, connected_number = ?, phone_number_id = ?, waba_id = ?,
                            verify_token = ?, connection_status = 'CONNECTED',
                            last_connected_at = NOW(), updated_by = ?, updated_at = NOW()
                        WHERE company_id = ?
                        """, businessName, connectedNumber, phoneNumberId, wabaId, verifyToken, userId, companyId);
            }
        }
        audit.record("WHATSAPP_CONNECTED", "WHATSAPP_CONFIG", companyId,
                Map.of("connectedNumber", connectedNumber, "phoneNumberId", phoneNumberId));
        return getStatus();
    }

    @Transactional
    public Map<String, Object> setConnectionStatus(String status) {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;
        jdbc.update("""
                UPDATE whatsapp_config
                SET connection_status = ?,
                    last_connected_at = CASE WHEN ? = 'CONNECTED' THEN NOW() ELSE last_connected_at END,
                    updated_by = ?, updated_at = NOW()
                WHERE company_id = ?
                """, status, status, userId, companyId);
        audit.record("WHATSAPP_" + status, "WHATSAPP_CONFIG", companyId, Map.of("status", status));
        return getStatus();
    }

    public List<Map<String, Object>> listTemplates() {
        return jdbc.queryForList("""
                SELECT id, event_key, channel_key, template_name, business_name, message_body, is_active, updated_at
                FROM whatsapp_templates
                ORDER BY event_key, channel_key
                """);
    }

    @Transactional
    public Map<String, Object> updateTemplate(UUID id, Map<String, Object> req) {
        String businessName = Objects.toString(req.get("businessName"), "GELAX ERP").trim();
        String messageBody = Objects.toString(req.get("messageBody"), "").trim();
        if (messageBody.isEmpty()) throw new ApiExceptions.ValidationException("Message body is required.");
        boolean isActive = req.get("isActive") == null || Boolean.TRUE.equals(req.get("isActive"));
        jdbc.update("""
                UPDATE whatsapp_templates
                SET business_name = ?, message_body = ?, is_active = ?, updated_at = NOW()
                WHERE id = ?
                """, businessName, messageBody, isActive, id);
        return Map.of("ok", true);
    }

    public List<Map<String, Object>> listMessages(String status) {
        return jdbc.queryForList("""
                SELECT id, event_key, channel_key, recipient_name, recipient_phone,
                       message_body, provider_msg_id, status, error_message, retry_count,
                       reference_type, reference_id, created_at
                FROM whatsapp_messages
                WHERE (?::text IS NULL OR status = ?::text)
                ORDER BY created_at DESC
                LIMIT 100
                """, status != null && !status.isBlank() ? status : null,
                status != null && !status.isBlank() ? status : null);
    }

    /**
     * Dispatches an ERP event message (idempotently via dedupKey).
     * Never sends if customer opted out. Uses Meta Cloud API if connected, else Click-to-Chat fallback.
     */
    @Transactional
    public Map<String, Object> dispatchEvent(
            String eventKey,
            String channelKey,
            String recipientName,
            String recipientPhone,
            Map<String, String> vars,
            String refType,
            UUID refId,
            String dedupKey) {
        if (recipientPhone == null || recipientPhone.isBlank()) {
            return Map.of("skipped", true, "reason", "No mobile number");
        }
        String digits = recipientPhone.replaceAll("\\D", "");
        if (digits.length() == 10) digits = "91" + digits;
        if (digits.length() < 10) {
            return Map.of("skipped", true, "reason", "Invalid mobile number");
        }

        UUID companyId = companies.requirePrimary().getId();
        // Check opt-out
        List<Boolean> optIns = jdbc.queryForList(
                "SELECT whatsapp_opt_in FROM customers WHERE company_id = ? AND (mobile = ? OR whatsapp_number = ?) LIMIT 1",
                Boolean.class, companyId, recipientPhone.trim(), recipientPhone.trim());
        if (!optIns.isEmpty() && Boolean.FALSE.equals(optIns.get(0))) {
            return Map.of("skipped", true, "reason", "Customer opted out");
        }

        // Duplicate prevention
        if (dedupKey != null) {
            Integer existing = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM whatsapp_messages WHERE company_id = ? AND dedup_key = ?",
                    Integer.class, companyId, dedupKey);
            if (existing != null && existing > 0) {
                return Map.of("duplicatePrevented", true);
            }
        }

        // Resolve brand/channel template
        List<Map<String, Object>> tmplRows = jdbc.queryForList("""
                SELECT business_name, message_body
                FROM whatsapp_templates
                WHERE company_id = ? AND event_key = ? AND is_active = TRUE
                  AND (channel_key = ? OR channel_key = 'ALL')
                ORDER BY CASE WHEN channel_key = ? THEN 0 ELSE 1 END
                LIMIT 1
                """, companyId, eventKey, channelKey != null ? channelKey : "ALL", channelKey != null ? channelKey : "ALL");

        String businessName = tmplRows.isEmpty() ? "GELAX ERP" : String.valueOf(tmplRows.get(0).get("business_name"));
        String body = tmplRows.isEmpty()
                ? "Hello " + Objects.toString(recipientName, "Customer") + ", update from " + businessName + "."
                : String.valueOf(tmplRows.get(0).get("message_body"));

        body = body.replace("{{business_name}}", businessName)
                   .replace("{{customer_name}}", Objects.toString(recipientName, "Customer"));
        if (vars != null) {
            for (var e : vars.entrySet()) {
                body = body.replace("{{" + e.getKey() + "}}", Objects.toString(e.getValue(), ""));
            }
        }

        UUID msgId = UUID.randomUUID();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        List<Map<String, Object>> cfgRows = jdbc.queryForList(
                "SELECT connection_status, phone_number_id, access_token_enc FROM whatsapp_config WHERE company_id = ? LIMIT 1",
                companyId);

        String finalStatus = "CLICK_TO_CHAT_PREPARED";
        String providerMsgId = null;
        String err = null;

        if (!cfgRows.isEmpty()
                && "CONNECTED".equals(cfgRows.get(0).get("connection_status"))
                && cfgRows.get(0).get("phone_number_id") != null
                && !String.valueOf(cfgRows.get(0).get("phone_number_id")).isBlank()
                && cfgRows.get(0).get("access_token_enc") != null
                && !String.valueOf(cfgRows.get(0).get("access_token_enc")).isBlank()) {
            try {
                String phoneNumId = String.valueOf(cfgRows.get(0).get("phone_number_id"));
                String token = String.valueOf(cfgRows.get(0).get("access_token_enc"));
                Map<String, Object> payload = Map.of(
                        "messaging_product", "whatsapp",
                        "to", digits,
                        "type", "text",
                        "text", Map.of("body", body)
                );
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://graph.facebook.com/v21.0/" + phoneNumId + "/messages"))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(12))
                        .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                        .build();
                HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    JsonNode root = mapper.readTree(resp.body());
                    providerMsgId = root.path("messages").path(0).path("id").asText(null);
                    finalStatus = "SENT";
                } else {
                    finalStatus = "FAILED";
                    err = "Meta API HTTP " + resp.statusCode() + ": " + resp.body();
                }
            } catch (Exception ex) {
                finalStatus = "FAILED";
                err = ex.getMessage();
            }
        }

        jdbc.update("""
                INSERT INTO whatsapp_messages (id, company_id, dedup_key, event_key, channel_key,
                    recipient_name, recipient_phone, message_body, provider_msg_id, status, error_message,
                    reference_type, reference_id, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                msgId, companyId, dedupKey, eventKey, channelKey,
                recipientName, digits, body, providerMsgId, finalStatus, err,
                refType, refId, userId);

        String waUrl = "https://wa.me/" + digits + "?text=" + URLEncoder.encode(body, StandardCharsets.UTF_8);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", msgId);
        out.put("status", finalStatus);
        out.put("providerMsgId", providerMsgId);
        out.put("clickToChatUrl", waUrl);
        out.put("messageBody", body);
        return out;
    }

    @Transactional
    public Map<String, Object> retryMessage(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM whatsapp_messages WHERE id = ?", id);
        if (rows.isEmpty()) throw new ApiExceptions.NotFoundException("Message not found");
        Map<String, Object> m = rows.get(0);
        jdbc.update("UPDATE whatsapp_messages SET retry_count = retry_count + 1, updated_at = NOW() WHERE id = ?", id);
        return dispatchEvent(
                String.valueOf(m.get("event_key")),
                Objects.toString(m.get("channel_key"), "ALL"),
                Objects.toString(m.get("recipient_name"), "Customer"),
                String.valueOf(m.get("recipient_phone")),
                Map.of(),
                Objects.toString(m.get("reference_type"), null),
                (UUID) m.get("reference_id"),
                null
        );
    }

    @Transactional
    public void processWebhookStatus(String providerMsgId, String status) {
        if (providerMsgId == null || status == null) return;
        String mapped = switch (status.toLowerCase(Locale.ROOT)) {
            case "sent" -> "SENT";
            case "delivered" -> "DELIVERED";
            case "read" -> "READ";
            case "failed" -> "FAILED";
            default -> null;
        };
        if (mapped != null) {
            jdbc.update("UPDATE whatsapp_messages SET status = ?, updated_at = NOW() WHERE provider_msg_id = ?",
                    mapped, providerMsgId);
        }
    }

    public boolean verifyWebhookToken(String token) {
        if (token == null || token.isBlank()) return false;
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM whatsapp_config WHERE verify_token = ?", Integer.class, token);
        return cnt != null && cnt > 0;
    }
}
