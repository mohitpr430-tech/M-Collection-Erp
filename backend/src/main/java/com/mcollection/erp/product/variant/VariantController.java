package com.mcollection.erp.product.variant;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Product Variants")
@SecurityRequirement(name = "bearerAuth")
public class VariantController {

    private final VariantService variantService;
    private final MatrixService matrixService;

    public VariantController(VariantService variantService, MatrixService matrixService) {
        this.variantService = variantService;
        this.matrixService = matrixService;
    }

    @GetMapping("/api/v1/products/{id}/variants")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_VIEW + "')")
    public List<VariantDtos.VariantView> listByProduct(@PathVariable UUID id) {
        return variantService.listByProduct(id);
    }

    @PostMapping("/api/v1/products/{id}/variants")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_CREATE + "')")
    public ResponseEntity<VariantDtos.VariantView> create(@PathVariable UUID id,
                                                          @Valid @RequestBody VariantDtos.CreateVariantRequest request) {
        return ResponseEntity.status(201).body(variantService.create(id, request));
    }

    @PostMapping("/api/v1/products/{id}/variants/matrix")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_CREATE + "')")
    public VariantDtos.MatrixResponse matrix(@PathVariable UUID id, @Valid @RequestBody VariantDtos.MatrixRequest request) {
        return matrixService.generate(id, request);
    }

    @GetMapping("/api/v1/variants/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_VIEW + "')")
    public VariantDtos.VariantView get(@PathVariable UUID id) {
        return variantService.get(id);
    }

    @PutMapping("/api/v1/variants/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_UPDATE + "')")
    public VariantDtos.VariantView update(@PathVariable UUID id, @Valid @RequestBody VariantDtos.UpdateVariantRequest request) {
        return variantService.update(id, request);
    }

    @DeleteMapping("/api/v1/variants/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.VARIANT_UPDATE + "')")
    public Map<String, Boolean> delete(@PathVariable UUID id) {
        variantService.deleteIfUnused(id);
        return Map.of("ok", true);
    }
}
