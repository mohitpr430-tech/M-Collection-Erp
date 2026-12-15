package com.mcollection.erp.product;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Products")
@SecurityRequirement(name = "bearerAuth")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public PageResponse<ProductDtos.ProductView> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String brandId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return productService.list(new ProductService.ProductFilters(q, categoryId, brandId, status, type, null), pageable);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_CREATE + "')")
    public ResponseEntity<ProductDtos.ProductView> create(@Valid @RequestBody ProductDtos.CreateProductRequest request) {
        return ResponseEntity.status(201).body(productService.create(request));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public ProductDtos.ProductView get(@PathVariable UUID id) {
        return productService.get(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_UPDATE + "')")
    public ProductDtos.ProductView update(@PathVariable UUID id, @Valid @RequestBody ProductDtos.UpdateProductRequest request) {
        return productService.update(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_ARCHIVE + "') or hasAuthority('" + Permissions.PRODUCT_UPDATE + "')")
    public ProductDtos.ProductView setStatus(@PathVariable UUID id, @Valid @RequestBody ProductDtos.StatusRequest request) {
        return productService.setStatus(id, request.status());
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_HISTORY_VIEW + "')")
    public List<Map<String, Object>> history(@PathVariable UUID id, @RequestParam(defaultValue = "100") int limit) {
        return productService.history(id, limit);
    }
}
