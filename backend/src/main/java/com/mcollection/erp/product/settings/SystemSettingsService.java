package com.mcollection.erp.product.settings;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Administrator-configurable runtime configuration (SKU template, barcode
 * strategy, media limits). Values are JSON documents stored in the DB.
 */
@Service
public class SystemSettingsService {

    public static final String SKU_GENERATION = "sku_generation";
    public static final String BARCODE_GENERATION = "barcode_generation";
    public static final String MEDIA_LIMITS = "media_limits";
    public static final String IMPORT_LIMITS = "import_limits";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SystemSettingsRepository settings;
    private final AuditService audit;

    public SystemSettingsService(SystemSettingsRepository settings, AuditService audit) {
        this.settings = settings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public JsonNode get(String key) {
        return settings.findBySettingKey(key)
                .map(s -> parse(s.getSettingValue()))
                .orElseGet(() -> MAPPER.createObjectNode());
    }

    @Transactional(readOnly = true)
    public Map<String, JsonNode> all() {
        var result = new java.util.LinkedHashMap<String, JsonNode>();
        settings.findAll().forEach(s -> result.put(s.getSettingKey(), parse(s.getSettingValue())));
        return result;
    }

    @Transactional
    public JsonNode update(String key, JsonNode value) {
        SystemSettings s = settings.findBySettingKey(key)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown setting key: " + key));
        s.setSettingValue(value.toString());
        settings.save(s);
        audit.record("SETTINGS_UPDATED", "SETTINGS", key, Map.of("key", key));
        return value;
    }

    private JsonNode parse(String json) {
        try {
            return MAPPER.readTree(json == null || json.isBlank() ? "{}" : json);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid settings JSON for key", e);
        }
    }
}
