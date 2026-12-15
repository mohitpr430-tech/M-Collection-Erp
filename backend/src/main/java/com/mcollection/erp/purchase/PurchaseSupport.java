package com.mcollection.erp.purchase;

import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Shared procurement rules: unit derivation from product type, variant
 * snapshots for document lines, quantity validation. SHOES are ordered in
 * PAIRS; CLOTHING/GENERAL in PIECES — incompatible units are rejected.
 */
@Component
public class PurchaseSupport {

    public static final String UNIT_PAIRS = "PAIRS";
    public static final String UNIT_PIECES = "PIECES";

    private final ProductRepository products;
    private final ProductVariantRepository variants;

    public PurchaseSupport(ProductRepository products, ProductVariantRepository variants) {
        this.products = products;
        this.variants = variants;
    }

    public String unitForProduct(String productType) {
        return "SHOES".equals(productType) ? UNIT_PAIRS : UNIT_PIECES;
    }

    public record VariantSnapshot(UUID productId, String productType, String productName,
                                  String article, String sku, String sizeValue, String origin,
                                  String packaging, String unit) {}

    /** Load product + variant and snapshot what document lines need. */
    public VariantSnapshot requireVariantSnapshot(UUID variantId) {
        ProductVariant v = variants.findById(variantId)
                .orElseThrow(() -> new ApiExceptions.ValidationException("Variant not found: " + variantId));
        Product p = products.findById(v.getProductId())
                .orElseThrow(() -> new ApiExceptions.ValidationException("Product not found for variant"));
        String origin = v.getOrigin() != null ? v.getOrigin() : p.getOrigin();
        return new VariantSnapshot(p.getId(), p.getType(), p.getName(), p.getArticleNo(),
                v.getSku(), v.getSizeValue(), origin,
                v.getPackaging() == null ? "DEFAULT" : v.getPackaging(),
                unitForProduct(p.getType()));
    }

    public void validateQty(BigDecimal qty, String what) {
        if (qty == null || qty.signum() <= 0) {
            throw new ApiExceptions.ValidationException(what + " must be positive");
        }
        if (qty.stripTrailingZeros().scale() > 2) {
            throw new ApiExceptions.ValidationException(what + " supports at most 2 decimal places");
        }
    }
}
