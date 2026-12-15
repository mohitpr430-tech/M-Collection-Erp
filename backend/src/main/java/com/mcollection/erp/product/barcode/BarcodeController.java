package com.mcollection.erp.product.barcode;

import tools.jackson.databind.JsonNode;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.InventoryQueryService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Barcode/QR endpoints: generation with history, image rendering,
 * authenticated lookup (now with real stock + locations), and the public
 * lookup surface for Google Lens (opaque revocable token URLs).
 *
 * Public lookup design: returns identification + policy-permitted fields
 * only — never cost, margin, customer or supplier data. Location visibility
 * is an explicit administrator opt-in (off by default).
 */
@RestController
@Tag(name = "Barcode & QR")
public class BarcodeController {

    private final ProductVariantRepository variants;
    private final ProductRepository products;
    private final ProductMediaRepository media;
    private final BarcodeRegistryRepository barcodes;
    private final BarcodeImageService images;
    private final BarcodeTokenService lookupTokens;
    private final SystemSettingsService settings;
    private final InventoryQueryService inventory;
    private final AuditService audit;
    private final RateLimiter rateLimiter;
    private final JdbcTemplate jdbc;

    public BarcodeController(ProductVariantRepository variants, ProductRepository products,
                             ProductMediaRepository media, BarcodeRegistryRepository barcodes,
                             BarcodeImageService images, BarcodeTokenService lookupTokens,
                             SystemSettingsService settings, InventoryQueryService inventory,
                             AuditService audit, RateLimiter rateLimiter, JdbcTemplate jdbc) {
        this.variants = variants;
        this.products = products;
        this.media = media;
        this.barcodes = barcodes;
        this.images = images;
        this.lookupTokens = lookupTokens;
        this.settings = settings;
        this.inventory = inventory;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.jdbc = jdbc;
    }

    public record BarcodeView(String id, String variantId, String code, String symbology,
                              boolean primary, boolean active, String generatedAt, String retiredAt,
                              String lookupUrl) {}

    public static final String PUBLIC_LOOKUP_KEY = "barcode_public_lookup";

    // ------------------------------------------------------------- generation

    @Operation(summary = "Generate primary barcode (CODE128 or QR) for a variant; retires the previous primary. QR issues an opaque revocable lookup token.")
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

        // QR: issue the opaque lookup token; the QR payload is {base}/{token}
        String lookupUrl = null;
        if ("QR".equals(symbology)) {
            String raw = lookupTokens.issueForBarcode(bc.getId(), bc.getVariantId());
            lookupUrl = qrBaseUrl() + "/" + raw;
        }
        audit.record("BARCODE_GENERATED", "PRODUCT_VARIANT", id, Map.of("code", code, "symbology", symbology));
        return ResponseEntity.status(201).body(toView(bc, lookupUrl));
    }

    @Operation(summary = "List barcode registry entries for a variant")
    @GetMapping("/api/v1/variants/{id}/barcode")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public List<BarcodeView> list(@PathVariable UUID id) {
        return barcodes.findByVariantIdOrderByGeneratedAtDesc(id).stream()
                .map(bc -> toView(bc, null)).toList();
    }

    @Operation(summary = "PNG image of a barcode entry")
    @GetMapping(value = "/api/v1/barcode/{entryId}/image.png", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public ResponseEntity<byte[]> image(@PathVariable UUID entryId) {
        BarcodeRegistry bc = barcodes.findById(entryId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Barcode not found"));
        byte[] png;
        if ("QR".equals(bc.getSymbology())) {
            String activeToken = lookupTokens.findActiveRawForBarcode(bc.getId());
            png = images.qrPng((qrBaseUrl() + "/" + activeToken));
        } else {
            png = images.code128Png(bc.getCode());
        }
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1))).body(png);
    }

    @Operation(summary = "Regenerate the QR lookup token (old token stops resolving; old labels keep Code 128 scan)")
    @PostMapping("/api/v1/barcode/{entryId}/regenerate-lookup-token")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_LOOKUP_SETTINGS + "')")
    @Transactional
    public Map<String, Object> regenerateToken(@PathVariable UUID entryId) {
        BarcodeRegistry bc = barcodes.findById(entryId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Barcode not found"));
        if (!"QR".equals(bc.getSymbology())) {
            throw new ApiExceptions.ValidationException("Lookup tokens apply to QR barcodes");
        }
        String raw = lookupTokens.issueForBarcode(bc.getId(), bc.getVariantId());
        return Map.of("lookupUrl", qrBaseUrl() + "/" + raw, "regenerated", true);
    }

    // ------------------------------------------------- authenticated lookups

    @Operation(summary = "Authenticated product lookup by barcode/QR code (stock when INVENTORY_VIEW)")
    @GetMapping("/api/v1/barcode/lookup/{code}")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_VIEW + "')")
    public Map<String, Object> lookup(@PathVariable String code) {
        BarcodeRegistry bc = barcodes.findByCode(code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown barcode"));
        ProductVariant variant = variants.findById(bc.getVariantId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        Product product = products.findById(variant.getProductId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        Map<String, Object> result = new LinkedHashMap<>(publicSafeFields(product, variant));
        result.put("status", variant.getStatus());
        result.put("packaging", variant.getPackaging());
        result.put("origin", variant.getOrigin() != null ? variant.getOrigin() : product.getOrigin());
        if (SecurityUtils.hasPermission(Permissions.PRODUCT_VIEW)) {
            result.put("sellingPrice", variant.getSellingPrice());
            result.put("currency", variant.getCurrency());
        }
        if (SecurityUtils.hasPermission(Permissions.INVENTORY_VIEW)) {
            Map<String, Object> stock = inventory.variantStock(variant.getId());
            result.put("availability", Map.of(
                    "available", stock.get("available"),
                    "onHand", stock.get("onHand"),
                    "reserved", stock.get("reserved"),
                    "damaged", stock.get("damaged"),
                    "quarantined", stock.get("quarantined")));
            result.put("locations", inventory.variantLocations(variant.getId()));
        }
        if (SecurityUtils.hasPermission(Permissions.COST_VIEW)) {
            result.put("costVisible", true);
            result.put("note", "Cost values via /api/v1/variants/{id}/cost (COST_VIEW)");
        }
        return result;
    }

    @Operation(summary = "Authenticated: all locations holding this variant")
    @GetMapping("/api/v1/barcode/lookup/{code}/locations")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Map<String, Object> lookupLocations(@PathVariable String code) {
        BarcodeRegistry bc = barcodes.findByCode(code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown barcode"));
        return Map.of("barcode", code, "locations", inventory.variantLocations(bc.getVariantId()));
    }

    // ------------------------------------------------------- public lookup

    public record LookupSettings(boolean showAvailability, boolean showLocation, boolean showProductImage,
                                 boolean allowCodeLookup) {}

    @Operation(summary = "Public lookup settings (BAR-006)")
    @GetMapping("/api/v1/barcode/lookup-settings")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_LOOKUP_SETTINGS + "')")
    public LookupSettings getSettings() {
        JsonNode cfg = settings.get(PUBLIC_LOOKUP_KEY);
        return new LookupSettings(cfg.path("showAvailability").asBoolean(true),
                cfg.path("showLocation").asBoolean(false),
                cfg.path("showProductImage").asBoolean(true),
                cfg.path("allowCodeLookup").asBoolean(true));
    }

    @Operation(summary = "Update public lookup policy (audit-logged; location exposure is an explicit opt-in)")
    @PutMapping("/api/v1/barcode/lookup-settings")
    @PreAuthorize("hasAuthority('" + Permissions.BARCODE_LOOKUP_SETTINGS + "')")
    public LookupSettings updateSettings(@RequestBody LookupSettings req) {
        String json = "{\"showAvailability\":" + req.showAvailability()
                + ",\"showLocation\":" + req.showLocation()
                + ",\"showProductImage\":" + req.showProductImage()
                + ",\"allowCodeLookup\":" + req.allowCodeLookup() + "}";
        try {
            settings.update(PUBLIC_LOOKUP_KEY, new tools.jackson.databind.ObjectMapper().readTree(json));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return req;
    }

    @Operation(summary = "PUBLIC token lookup (Google Lens target): product + policy-permitted stock/location fields",
            security = @SecurityRequirement(name = "none"))
    @GetMapping("/api/v1/public/lookup/token/{token}")
    public Map<String, Object> publicTokenLookup(@PathVariable String token, HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimiter.tryAcquire("public-lookup:" + ip, 60)) {
            logAccess(token, null, "RATE_LIMITED", ip, request);
            throw new ApiExceptions.TooManyRequestsException("Too many lookups. Try again later.");
        }
        BarcodeLookupToken t = lookupTokens.resolve(token);
        if (t == null) {
            logAccess(token, null, "NOT_FOUND", ip, request);
            throw new ApiExceptions.NotFoundException("Unknown product code");
        }
        BarcodeRegistry bc = barcodes.findById(t.getBarcodeId())
                .filter(BarcodeRegistry::isActive)
                .orElse(null);
        ProductVariant variant = bc == null ? null : variants.findById(bc.getVariantId())
                .filter(v -> "ACTIVE".equals(v.getStatus()))
                .orElse(null);
        Product product = variant == null ? null : products.findById(variant.getProductId()).orElse(null);
        if (product == null || !"ACTIVE".equals(product.getStatus())) {
            logAccess(token, bc != null ? bc.getCode() : null, "REVOKED", ip, request);
            throw new ApiExceptions.NotFoundException("Unknown product code");
        }
        logAccess(token, bc.getCode(), "FOUND", ip, request);
        return publicLookupResult(product, variant);
    }

    @Operation(summary = "PUBLIC product lookup by barcode code (legacy labels; policy-controlled fields)",
            security = @SecurityRequirement(name = "none"))
    @GetMapping("/api/v1/public/lookup/{code}")
    public Map<String, Object> publicLookup(@PathVariable String code, HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimiter.tryAcquire("public-lookup:" + ip, 60)) {
            logAccess(null, code, "RATE_LIMITED", ip, request);
            throw new ApiExceptions.TooManyRequestsException("Too many lookups. Try again later.");
        }
        if (!allowCodeLookup()) {
            logAccess(null, code, "REVOKED", ip, request);
            throw new ApiExceptions.NotFoundException("Unknown product code");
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
        logAccess(null, code, "FOUND", ip, request);
        return publicLookupResult(product, variant);
    }

    private Map<String, Object> publicLookupResult(Product product, ProductVariant variant) {
        JsonNode cfg = settings.get(PUBLIC_LOOKUP_KEY);
        Map<String, Object> result = new LinkedHashMap<>(publicSafeFields(product, variant));
        result.put("packaging", variant.getPackaging());
        if (cfg.path("showProductImage").asBoolean(true) && result.get("imageUrl") == null) {
            result.remove("imageUrl");
        }
        if (cfg.path("showAvailability").asBoolean(true)) {
            Map<String, Object> stock = inventory.variantStock(variant.getId());
            result.put("availability", Map.of(
                    "available", stock.get("available"),
                    "status", ((java.math.BigDecimal) stock.get("available")).signum() > 0 ? "IN_STOCK" : "OUT_OF_STOCK"));
        }
        if (cfg.path("showLocation").asBoolean(false)) {
            // explicit administrator opt-in — the business trade-off is documented in the settings UI
            result.put("locations", inventory.variantLocations(variant.getId()).stream()
                    .map(l -> Map.of(
                            "warehouse", l.get("warehouse_code"),
                            "rack", locationPart((String) l.get("location_code"), 0),
                            "shelf", locationPart((String) l.get("location_code"), 1),
                            "locationCode", l.get("location_code"),
                            "available", l.get("available_qty")))
                    .toList());
        }
        // never: cost, margin, supplier, customer, thresholds or internal notes
        return result;
    }

    private String locationPart(String code, int index) {
        if (code == null) return null;
        String[] parts = code.split("-");
        return index < parts.length ? parts[index] : null;
    }

    private Map<String, Object> publicSafeFields(Product product, ProductVariant variant) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("productName", product.getName());
        fields.put("productType", product.getType());
        fields.put("brandId", product.getBrandId() != null ? product.getBrandId().toString() : null);
        fields.put("sku", variant.getSku());
        fields.put("size", variant.getSizeValue());
        fields.put("sizeSystem", variant.getSizeSystem());
        fields.put("color", variant.getColorName());
        media.findByProductIdOrderBySortOrderAscCreatedAtAsc(product.getId()).stream()
                .filter(ProductMedia::isMain)
                .findFirst()
                .ifPresent(m -> fields.put("imageUrl", "/api/v1/public/media/" + m.getId() + "/raw"));
        return fields;
    }

    private String qrBaseUrl() {
        return qrBaseUrl(settings.get(SystemSettingsService.BARCODE_GENERATION));
    }

    private String qrBaseUrl(JsonNode cfg) {
        String base = cfg.path("publicLookupBaseUrl").asText("");
        return base.isBlank() ? "/l" : base;
    }

    private boolean allowCodeLookup() {
        return settings.get(PUBLIC_LOOKUP_KEY).path("allowCodeLookup").asBoolean(true);
    }

    private void logAccess(String token, String code, String outcome, String ip, HttpServletRequest req) {
        try {
            jdbc.update("INSERT INTO barcode_lookup_access_logs (token_hash, barcode_code, outcome, ip_address, user_agent) " +
                            "VALUES (?, ?, ?, ?, ?)",
                    token != null ? BarcodeTokenService.sha256Hex(token) : null,
                    code, outcome, ip,
                    req.getHeader("User-Agent") != null
                            ? req.getHeader("User-Agent").substring(0, Math.min(200, req.getHeader("User-Agent").length()))
                            : null);
        } catch (Exception e) {
            // logging must never break the lookup
        }
    }

    private static String clientIp(HttpServletRequest req) {
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) return xf.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private static BarcodeView toView(BarcodeRegistry bc, String lookupUrl) {
        return new BarcodeView(bc.getId().toString(), bc.getVariantId().toString(), bc.getCode(),
                bc.getSymbology(), bc.isPrimary(), bc.isActive(),
                bc.getGeneratedAt().toString(), bc.getRetiredAt() != null ? bc.getRetiredAt().toString() : null,
                lookupUrl);
    }
}
