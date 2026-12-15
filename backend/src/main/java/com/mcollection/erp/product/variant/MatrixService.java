package com.mcollection.erp.product.variant;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.catalog.attribute.AttributeDtos;
import com.mcollection.erp.catalog.attribute.AttributeService;
import com.mcollection.erp.product.AttributeValueResolver;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Variant matrix generator: cartesian product of size × colour (× optional
 * packaging) dimensions for a product; existing dimension combinations are
 * never duplicated (DB unique constraint + existence checks).
 */
@Service
public class MatrixService {

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final AttributeService attributeService;
    private final VariantService variantService;
    private final AuditService audit;

    public MatrixService(ProductRepository products, ProductVariantRepository variants,
                         AttributeService attributeService, VariantService variantService, AuditService audit) {
        this.products = products;
        this.variants = variants;
        this.attributeService = attributeService;
        this.variantService = variantService;
        this.audit = audit;
    }

    @Transactional
    public VariantDtos.MatrixResponse generate(UUID productId, VariantDtos.MatrixRequest request) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));

        List<String> sizes = safe(request.sizeOptionIds());
        List<String> colors = safe(request.colorOptionIds());
        List<String> packagings = safe(request.packagingValues());

        // resolve labels from the effective attribute definitions
        Map<String, String> sizeLabels = optionLabels(product.getCategoryId(), sizes);
        Map<String, String> colorLabels = optionLabels(product.getCategoryId(), colors);

        List<String> sizeValues = sizes.stream().map(id -> sizeLabels.getOrDefault(id, id)).toList();
        List<String> colorValues = colors.stream().map(id -> colorLabels.getOrDefault(id, id)).toList();
        if (sizeValues.isEmpty()) sizeValues = List.of((String) null);
        if (colorValues.isEmpty()) colorValues = List.of((String) null);
        if (packagings.isEmpty()) packagings = List.of((String) null);

        List<VariantDtos.MatrixSpecRow> rows = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        int created = 0;

        for (String size : sizeValues) {
            for (String color : colorValues) {
                for (String packaging : packagings) {
                    String sizeSystem = inferSizeSystem(productId, size);
                    VariantDtos.MatrixSpecRow row = new VariantDtos.MatrixSpecRow(size, color, packaging, false, null);
                    var existing = variants.findByProductIdAndSizeValueAndColorNameAndPackaging(
                            productId, normalize(size), normalize(color), normalize(packaging));
                    if (existing.isPresent()) {
                        row = new VariantDtos.MatrixSpecRow(size, color, packaging, true,
                                existing.get().getId().toString());
                        skipped.add(existing.get().getId().toString());
                        rows.add(row);
                        continue;
                    }
                    if (request.create()) {
                        VariantDtos.CreateVariantRequest create = new VariantDtos.CreateVariantRequest(
                                sizeSystem, normalize(size), normalize(color), normalizePackaging(packaging),
                                null, request.sellingPrice(), "ACTIVE", List.of());
                        var view = variantService.create(productId, create);
                        created++;
                        row = new VariantDtos.MatrixSpecRow(size, color, packaging, true, view.id());
                    }
                    rows.add(row);
                }
            }
        }
        audit.record("VARIANT_MATRIX_GENERATED", "PRODUCT", productId,
                Map.of("create", request.create(), "created", created, "rows", rows.size()));
        return new VariantDtos.MatrixResponse(productId.toString(), rows, created, skipped);
    }

    private String inferSizeSystem(UUID productId, String sizeValue) {
        if (sizeValue == null) return null;
        String lower = sizeValue.toLowerCase();
        if (lower.startsWith("uk")) return "UK";
        if (lower.startsWith("eu")) return "EU";
        if (lower.startsWith("us")) return "US";
        if (lower.startsWith("ind")) return "IND";
        return null;
    }

    private String normalizePackaging(String packaging) {
        if (packaging == null) return null;
        return switch (packaging.trim().toUpperCase().replace(' ', '_')) {
            case "BOX" -> "BOX";
            case "WITHOUT_BOX", "WITHOUTBOX" -> "WITHOUT_BOX";
            default -> packaging.trim().toUpperCase().replace(' ', '_');
        };
    }

    private String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase();
    }

    private Map<String, String> optionLabels(UUID categoryId, List<String> optionIds) {
        Map<String, String> labels = new HashMap<>();
        if (categoryId == null || optionIds.isEmpty()) return labels;
        for (AttributeDtos.EffectiveAttributeView attr : attributeService.effectiveAttributes(categoryId)) {
            for (AttributeDtos.OptionView o : attr.options()) {
                if (optionIds.contains(o.id())) labels.put(o.id(), o.value());
            }
        }
        return labels;
    }

    private static List<String> safe(List<String> in) {
        return in == null ? List.of() : in;
    }
}
