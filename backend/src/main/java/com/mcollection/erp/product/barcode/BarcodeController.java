package com.mcollection.erp.product.barcode;

import tools.jackson.databind.JsonNode;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.media.ProductMedia;
import com.mcollection.erp.product.media.ProductMediaRepository;
import com.mcollection.erp.product.settings.SystemSettingsService;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Barcode/QR endpoints: generation with history, image rendering,
 * authenticated lookup and the secure public lookup (Google Lens target).
 *
 * Public lookup design: returns product identification only — never cost,
 * margin, customer data or sensitive stock info.
 */
@RestController
@Tag(name = "Barcode & QR")
public class BarcodeController {

    private final ProductVariantRepository variants;
    private final ProductRepository products;
    private final ProductMediaRepository media;
    private final BarcodeRegistryRepository barcodes;
    private final BarcodeImageService images;
    private final SystemSettingsService settings;
    private final AuditService audit;
    private final RateLimiter rateLimiter;

    public BarcodeController(ProductVariantRepository variants, ProductRepository products,
                             ProductMediaRepository media, BarcodeRegistryRepository barcodes,
                             BarcodeImageService images, SystemSettingsService settings,
                             AuditService audit, RateLimiter rateLimiter) {
        this.variants = variants;
        this.products = products;
        this.media = media;
        this.barcodes = barcodes;
        this.images = images;
        this.settings = settings;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    public record BarcodeView(String id, String variantId, String code, String symbology,
                              boolean primary, boolean active, String generatedAt, String retiredAt) {}

    // ------------------------------------------------------------- generation

    @Operation(summary = "Generate primary barcode (CODE128 or QR) for a variant; retires the previous primary")
    @PostMapping("/api/v1/variants/{id}/generate-barcode")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_GENERATE + "')")
    @Transactional
    public ResponseEntity<BarcodeView> generate(@PathVariable UUID id,
                                                @RequestParam(defaultValue = "CODE128") String symbology) {
        ProductVariant variant = variants.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        if (!"CODE128".equals(symbology) && !"QR".equals(symbology)) {
            throw new ApiExceptions.ValidationException("symbology must be CODE128 or QR");
        }
        if (variant.getSku() == null || variant.getSku().isBlank()) {
            throw new ApiExceptions.ValidationException("Generate the SKU before generating a barcode");
        }
        // retire existing primary
        barcodes.findByVariantIdAndPrimaryAndActive(id, true, true).ifPresent(old -> {
            old.setActive(false);
            old.setPrimary(false);
            old.setRetiredAt(java.time.OffsetDateTime.now());
        });
        String code = variant.getSku();
        if (barcodes.findByCode(code).isPresent()) {
            throw new ApiExceptions.ConflictException("Barcode code already registered: " + code);
        }
        BarcodeRegistry bc = new BarcodeRegistry();
        bc.setVariantId(id);
        bc.setCode(code);
        bc.setSymbology(symbology);
        bc.setPrimary(true);
        var principal = SecurityUtils.requireUser();
        bc.setGeneratedBy(principal.userId());
        barcodes.save(bc);
        audit.record("BARCODE_GENERATED", "PRODUCT_VARIANT", id, Map.of("code", code, "symbology", symbology));
        return ResponseEntity.status(201).body(toView(bc));
    }

    @Operation(summary = "List barcode registry entries for a variant")
    @GetMapping("/api/v1/variants/{id}/barcode")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public List<BarcodeView> list(@PathVariable UUID id) {
        return barcodes.findByVariantIdOrderByGeneratedAtDesc(id).stream().map(BarcodeController::toView).toList();
    }

    @Operation(summary = "PNG image of a barcode entry")
    @GetMapping(value = "/api/v1/barcode/{entryId}/image.png", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public ResponseEntity<byte[]> image(@PathVariable UUID entryId) {
        BarcodeRegistry bc = barcodes.findById(entryId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Barcode not found"));
        byte[] png = "QR".equals(bc.getSymbology())
                ? images.qrPng(qrPayload(bc.getCode()))
                : images.code128Png(bc.getCode());
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1))).body(png);
    }

    // ------------------------------------------------------- authenticated lookup

    @Operation(summary = "Authenticated product lookup by barcode/QR code")
    @GetMapping("/api/v1/barcode/lookup/{code}")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public Map<String, Object> lookup(@PathVariable String code) {
        BarcodeRegistry bc = barcodes.findByCode(code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown barcode"));
        ProductVariant variant = variants.findById(bc.getVariantId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        Product product = products.findById(variant.getProductId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        Map<String, Object> result = new java.util.LinkedHashMap<>(publicSafeFields(product, variant));
        result.put("status", variant.getStatus());
        result.put("packaging", variant.getPackaging());
        result.put("origin", variant.getOrigin() != null ? variant.getOrigin() : product.getOrigin());
        if (SecurityUtils.hasPermission(Permissions.PRODUCT_VIEW)) {
            result.put("sellingPrice", variant.getSellingPrice());
            result.put("currency", variant.getCurrency());
        }
        if (SecurityUtils.hasPermission(Permissions.COST_VIEW)) {
            result.put("costVisible", true);
            result.put("note", "Cost values via /api/v1/variants/{id}/cost (COST_VIEW)");
        }
        result.put("availability", "Stock availability arrives with Phase 2 (inventory module)");
        return result;
    }

    // ------------------------------------------------------------- public lookup

    @Operation(summary = "PUBLIC product lookup by QR/barcode code (Google Lens target). Safe fields only.",
            security = @SecurityRequirement(name = "none"))
    @GetMapping("/api/v1/public/lookup/{code}")
    public Map<String, Object> publicLookup(@PathVariable String code, HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimiter.tryAcquire("public-lookup:" + ip, 60)) {
            throw new ApiExceptions.TooManyRequestsException("Too many lookups. Try again later.");
        }
        BarcodeRegistry bc = barcodes.findByCode(code)
                .filter(BarcodeRegistry::isActive)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown product code"));
        ProductVariant variant = variants.findById(bc.getVariantId())
                .filter(v -> "ACTIVE".equals(v.getStatus()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown product code"));
        Product product = products.findById(variant.getProductId()).orElse(null);
        if (product == null || !"ACTIVE".equals(product.getStatus())) {
            throw new ApiExceptions.NotFoundException("Unknown product code");
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>(publicSafeFields(product, variant));
        result.put("availability", "Stock availability arrives with Phase 2 (inventory module)");
        return result;
    }

    private Map<String, Object> publicSafeFields(Product product, ProductVariant variant) {
        Map<String, Object> fields = new java.util.LinkedHashMap<>();
        fields.put("productName", product.getName());
        fields.put("productType", product.getType());
        fields.put("brandId", product.getBrandId() != null ? product.getBrandId().toString() : null);
        fields.put("sku", variant.getSku());
        fields.put("size", variant.getSizeValue());
        fields.put("color", variant.getColorName());
        fields.put("sizeSystem", variant.getSizeSystem());
        media.findByProductIdOrderBySortOrderAscCreatedAtAsc(product.getId()).stream()
                .filter(ProductMedia::isMain)
                .findFirst()
                .ifPresent(m -> fields.put("imageUrl", "/api/v1/public/media/" + m.getId() + "/raw"));
        return fields;
    }

    private String qrPayload(String code) {
        JsonNode cfg = settings.get(SystemSettingsService.BARCODE_GENERATION);
        String base = cfg.path("publicLookupBaseUrl").asText("");
        return (base.isBlank() ? "" : base + "/") + code;
    }

    private static String clientIp(HttpServletRequest req) {
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) return xf.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private static BarcodeView toView(BarcodeRegistry bc) {
        return new BarcodeView(bc.getId().toString(), bc.getVariantId().toString(), bc.getCode(),
                bc.getSymbology(), bc.isPrimary(), bc.isActive(),
                bc.getGeneratedAt().toString(), bc.getRetiredAt() != null ? bc.getRetiredAt().toString() : null);
    }
}
