package com.mcollection.erp.product.settings;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "System Settings")
@SecurityRequirement(name = "bearerAuth")
public class SystemSettingsController {

    private final SystemSettingsService settings;

    public SystemSettingsController(SystemSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.SETTINGS_VIEW + "')")
    public Map<String, JsonNode> all() {
        return settings.all();
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasAuthority('" + Permissions.SETTINGS_UPDATE + "')")
    public JsonNode update(@PathVariable String key, @RequestBody JsonNode value) {
        return settings.update(key, value);
    }
}
