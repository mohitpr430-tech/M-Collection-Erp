package com.mcollection.erp.catalog.attribute;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Dynamic Attributes")
@SecurityRequirement(name = "bearerAuth")
public class AttributeController {

    private final AttributeService attributeService;

    public AttributeController(AttributeService attributeService) {
        this.attributeService = attributeService;
    }

    @GetMapping("/attributes")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_VIEW + "')")
    public List<AttributeDtos.AttributeView> list(@RequestParam(defaultValue = "false") boolean includeArchived) {
        return attributeService.list(includeArchived);
    }

    @PostMapping("/attributes")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_CREATE + "')")
    public ResponseEntity<AttributeDtos.AttributeView> create(@Valid @RequestBody AttributeDtos.CreateAttributeRequest request) {
        return ResponseEntity.status(201).body(attributeService.create(request));
    }

    @PutMapping("/attributes/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_UPDATE + "')")
    public AttributeDtos.AttributeView update(@PathVariable UUID id, @Valid @RequestBody AttributeDtos.UpdateAttributeRequest request) {
        return attributeService.update(id, request);
    }

    @PutMapping("/attributes/{id}/status")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_ARCHIVE + "')")
    public AttributeDtos.AttributeView setStatus(@PathVariable UUID id, @Valid @RequestBody AttributeDtos.StatusRequest request) {
        return attributeService.setStatus(id, request.status());
    }

    @GetMapping("/categories/{id}/attributes")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_VIEW + "')")
    public List<AttributeDtos.EffectiveAttributeView> effective(@PathVariable UUID id) {
        return attributeService.effectiveAttributes(id);
    }

    @PutMapping("/categories/{id}/attributes")
    @PreAuthorize("hasAuthority('" + Permissions.ATTRIBUTE_BIND + "')")
    public List<AttributeDtos.EffectiveAttributeView> bind(@PathVariable UUID id,
                                                           @RequestBody List<AttributeDtos.CategoryAttributeBinding> bindings) {
        return attributeService.setCategoryBindings(id, bindings);
    }
}
