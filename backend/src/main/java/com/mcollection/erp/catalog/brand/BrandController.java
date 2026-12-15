package com.mcollection.erp.catalog.brand;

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
@RequestMapping("/api/v1/brands")
@Tag(name = "Brands")
@SecurityRequirement(name = "bearerAuth")
public class BrandController {

    private final BrandService brandService;

    public BrandController(BrandService brandService) {
        this.brandService = brandService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.BRAND_VIEW + "')")
    public List<BrandDtos.BrandView> list(@RequestParam(defaultValue = "false") boolean includeArchived) {
        return brandService.list(includeArchived).stream().map(BrandController::toView).toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.BRAND_CREATE + "')")
    public ResponseEntity<BrandDtos.BrandView> create(@Valid @RequestBody BrandDtos.CreateBrandRequest request) {
        return ResponseEntity.status(201).body(brandService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.BRAND_UPDATE + "')")
    public BrandDtos.BrandView update(@PathVariable UUID id, @Valid @RequestBody BrandDtos.UpdateBrandRequest request) {
        return brandService.update(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('" + Permissions.BRAND_ARCHIVE + "')")
    public BrandDtos.BrandView setStatus(@PathVariable UUID id, @Valid @RequestBody BrandDtos.StatusRequest request) {
        return brandService.setStatus(id, request.status());
    }

    static BrandDtos.BrandView toView(Brand b) {
        return new BrandDtos.BrandView(b.getId().toString(), b.getCode(), b.getName(), b.getWebsite(),
                b.getLogoStorageKey(), b.getStatus(), b.getVersion());
    }
}
