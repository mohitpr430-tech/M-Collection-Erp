package com.mcollection.erp.product.sku;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/variants")
@Tag(name = "SKU Generation")
@SecurityRequirement(name = "bearerAuth")
public class SkuController {

    private final SkuGeneratorService skuGeneratorService;

    public SkuController(SkuGeneratorService skuGeneratorService) {
        this.skuGeneratorService = skuGeneratorService;
    }

    @Operation(summary = "Generate (or regenerate with force) the SKU for a variant")
    @PostMapping("/{id}/generate-sku")
    @PreAuthorize("hasAuthority('" + Permissions.SKU_GENERATE + "')")
    public ResponseEntity<Map<String, String>> generate(@PathVariable UUID id,
                                                        @RequestParam(defaultValue = "false") boolean force) {
        String sku = skuGeneratorService.generateForVariant(id, force);
        return ResponseEntity.status(201).body(Map.of("variantId", id.toString(), "sku", sku));
    }
}
