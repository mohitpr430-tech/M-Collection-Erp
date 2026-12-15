package com.mcollection.erp.product.sku;

import tools.jackson.databind.JsonNode;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.catalog.brand.Brand;
import com.mcollection.erp.catalog.brand.BrandRepository;
import com.mcollection.erp.catalog.category.Category;
import com.mcollection.erp.catalog.category.CategoryRepository;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.settings.SystemSettingsService;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Configurable SKU generation engine.
 *
 * Format template lives in system settings (sku_generation.template), e.g.
 *   MC-{CAT}-{ORIGIN}-{BRAND}-{ARTICLE}-{COLOR}-{SIZE}  →  MC-SHO-CH-NK-AF1-WHT-UK09
 *
 * Guarantees:
 *  - uniqueness enforced by a DB partial unique index (sku not null);
 *  - concurrency safety via SELECT ... FOR UPDATE on the sequence row;
 *  - stability: SKU never contains rack/shelf/location data;
 *  - server-side only — the frontend never invents SKUs.
 */
@Service
public class SkuGeneratorService {

    public static final String PATTERN_KEY = "SKU-DEFAULT";

    private final SkuSequenceRepository sequences;
    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final BrandRepository brands;
    private final CategoryRepository categories;
    private final SystemSettingsService settings;
    private final AuditService audit;

    public SkuGeneratorService(SkuSequenceRepository sequences, ProductRepository products,
                               ProductVariantRepository variants, BrandRepository brands,
                               CategoryRepository categories, SystemSettingsService settings, AuditService audit) {
        this.sequences = sequences;
        this.products = products;
        this.variants = variants;
        this.brands = brands;
        this.categories = categories;
        this.settings = settings;
        this.audit = audit;
    }

    @Transactional
    public String generateForVariant(UUID variantId, boolean force) {
        ProductVariant variant = variants.findById(variantId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        if (variant.getSku() != null && !variant.getSku().isBlank() && !force) {
            throw new ApiExceptions.ConflictException("Variant already has a SKU: " + variant.getSku()
                    + " (pass force=true to regenerate)");
        }
        Product product = products.findById(variant.getProductId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));

        String template = settings.get(SystemSettingsService.SKU_GENERATION)
                .path("template").asText("MC-{CAT}-{ORIGIN}-{BRAND}-{ARTICLE}-{COLOR}-{SIZE}");
        int fallbackPadding = settings.get(SystemSettingsService.SKU_GENERATION)
                .path("fallbackSequencePadding").asInt(3);

        String base = render(template, product, variant);
        String sku = base;

        for (int attempt = 0; attempt < 5; attempt++) {
            final String candidate = sku;
            if (variants.findBySku(candidate)
                    .filter(v -> !v.getId().equals(variantId))
                    .isEmpty()) {
                try {
                    variant.setSku(candidate);
                    variants.saveAndFlush(variant);
                    audit.record("SKU_GENERATED", "PRODUCT_VARIANT", variantId, Map.of(
                            "sku", candidate, "productCode", product.getCode(), "attempt", attempt));
                    return candidate;
                } catch (DataIntegrityViolationException e) {
                    // lost a race on the unique index — fall through and retry with a sequence suffix
                }
            }
            sku = base + "-" + String.format("%0" + fallbackPadding + "d", nextSequence());
        }
        throw new ApiExceptions.ConflictException("Could not allocate a unique SKU after repeated attempts");
    }

    private long nextSequence() {
        SkuSequence seq = sequences.lockByPatternKey(PATTERN_KEY)
                .orElseGet(() -> {
                    SkuSequence s = new SkuSequence();
                    s.setPatternKey(PATTERN_KEY);
                    s.setNextValue(1);
                    return s;
                });
        long value = seq.consume();
        sequences.saveAndFlush(seq);
        return value;
    }

    private String render(String template, Product product, ProductVariant variant) {
        String out = template;
        out = out.replace("{CAT}", categoryCode(product));
        out = out.replace("{ORIGIN}", originCode(product, variant));
        out = out.replace("{BRAND}", brandCode(product));
        out = out.replace("{ARTICLE}", sanitize(product.getArticleNo() != null && !product.getArticleNo().isBlank()
                ? product.getArticleNo() : product.getCode()));
        out = out.replace("{COLOR}", sanitize(variant.getColorName() != null ? variant.getColorName() : ""));
        out = out.replace("{SIZE}", sizeCode(variant.getSizeSystem(), variant.getSizeValue()));
        // collapse empty segments and stray separators
        out = out.replaceAll("(?<!\\w)-+", "-").replaceAll("-+$", "").toUpperCase();
        return out;
    }

    private String categoryCode(Product product) {
        return switch (product.getType() == null ? "" : product.getType()) {
            case "SHOES" -> "SHO";
            case "CLOTHING" -> "CLO";
            default -> {
                if (product.getCategoryId() != null) {
                    Category c = categories.findById(product.getCategoryId()).orElse(null);
                    if (c != null && c.getCode() != null && c.getCode().length() >= 3) {
                        yield sanitize(c.getCode().substring(0, 3));
                    }
                }
                yield "GEN";
            }
        };
    }

    private String originCode(Product product, ProductVariant variant) {
        String origin = variant.getOrigin() != null ? variant.getOrigin() : product.getOrigin();
        return switch (origin == null ? "" : origin) {
            case "CHINA" -> "CH";
            case "INDIA" -> "IN";
            default -> "XX";
        };
    }

    private String brandCode(Product product) {
        if (product.getBrandId() == null) return "GEN";
        Brand brand = brands.findById(product.getBrandId()).orElse(null);
        if (brand == null) return "GEN";
        if (brand.getCode() != null && !brand.getCode().isBlank()) return sanitize(brand.getCode());
        return sanitize(brand.getName()).substring(0, Math.min(3, sanitize(brand.getName()).length()));
    }

    /** "UK 9" → UK09, "UK 9.5" → UK095, "XL" → XL, "FREE SIZE" → FREE. */
    static String sizeCode(String sizeSystem, String sizeValue) {
        if (sizeValue == null || sizeValue.isBlank()) return "";
        String v = sizeValue.trim().toUpperCase();
        String prefix = (sizeSystem != null && !sizeSystem.isBlank()) ? sizeSystem.trim().toUpperCase() : "";
        String numeric = v.replaceAll("[^0-9.]", "");
        if (!numeric.isEmpty() && numeric.matches("\\d+(\\.\\d+)?")) {
            String[] parts = numeric.split("\\.");
            int whole = Integer.parseInt(parts[0]);
            String frac = parts.length > 1 ? parts[1].substring(0, Math.min(1, parts[1].length())) : "";
            return (prefix.isEmpty() ? "" : prefix) + String.format("%02d", whole) + (frac.isEmpty() ? "" : frac);
        }
        // non-numeric sizes (S, M, XL, FREE SIZE) — compact, max 4 chars
        String compact = v.replaceAll("\\s+", "");
        return compact.length() <= 4 ? compact : compact.substring(0, 4);
    }

    static String sanitize(String input) {
        if (input == null) return "";
        return input.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
    }
}
