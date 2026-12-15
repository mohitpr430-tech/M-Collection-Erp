package com.mcollection.erp.product.variant;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.catalog.attribute.AttributeDtos;
import com.mcollection.erp.catalog.attribute.AttributeService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.AttributeValueResolver;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductDtos;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.barcode.BarcodeRegistry;
import com.mcollection.erp.product.barcode.BarcodeRegistryRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Variant use-cases: create/update with dimension uniqueness, attribute values, views. */
@Service
public class VariantService {

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final VariantAttributeValueRepository variantValues;
    private final AttributeService attributeService;
    private final AttributeValueResolver attributeResolver;
    private final BarcodeRegistryRepository barcodes;
    private final AuditService audit;

    public VariantService(ProductRepository products, ProductVariantRepository variants,
                          VariantAttributeValueRepository variantValues, AttributeService attributeService,
                          AttributeValueResolver attributeResolver, BarcodeRegistryRepository barcodes,
                          AuditService audit) {
        this.products = products;
        this.variants = variants;
        this.variantValues = variantValues;
        this.attributeService = attributeService;
        this.attributeResolver = attributeResolver;
        this.barcodes = barcodes;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<VariantDtos.VariantView> listByProduct(UUID productId) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        List<VariantDtos.VariantView> views = new ArrayList<>();
        for (ProductVariant v : variants.findByProductIdOrderBySizeValueAscColorNameAsc(productId)) {
            views.add(toView(product, v));
        }
        return views;
    }

    @Transactional(readOnly = true)
    public VariantDtos.VariantView get(UUID id) {
        ProductVariant v = variants.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        Product product = products.findById(v.getProductId()).orElse(null);
        return toView(product, v);
    }

    @Transactional
    public VariantDtos.VariantView create(UUID productId, VariantDtos.CreateVariantRequest request) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        String size = normalize(request.sizeValue());
        String color = normalize(request.colorName());
        String packaging = normalize(request.packaging());
        // dimension uniqueness (mirrors the DB unique index with COALESCE)
        variants.findByProductIdAndSizeValueAndColorNameAndPackaging(productId, size, color, packaging)
                .ifPresent(v -> { throw new ApiExceptions.ConflictException(
                        "A variant with this size/colour/packaging combination already exists"); });

        ProductVariant v = new ProductVariant();
        v.setProductId(productId);
        v.setSizeSystem(request.sizeSystem());
        v.setSizeValue(size);
        v.setColorName(color);
        v.setPackaging(packaging);
        v.setOrigin(request.origin());
        v.setSellingPrice(request.sellingPrice());
        v.setStatus(request.status() != null ? request.status() : "ACTIVE");
        variants.save(v);

        applyVariantAttributes(product, v, request.attributes());
        Map<String, Object> details = new HashMap<>();
        details.put("productId", productId.toString());
        details.put("size", size);
        details.put("color", color);
        details.put("packaging", packaging);
        audit.record("VARIANT_CREATED", "PRODUCT_VARIANT", v.getId(), details);
        return toView(product, v);
    }

    @Transactional
    public VariantDtos.VariantView update(UUID id, VariantDtos.UpdateVariantRequest request) {
        ProductVariant v = variants.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        Product product = products.findById(v.getProductId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        String size = normalize(request.sizeValue());
        String color = normalize(request.colorName());
        String packaging = normalize(request.packaging());
        if (!Objects.equals(size, v.getSizeValue()) || !Objects.equals(color, v.getColorName())
                || !Objects.equals(packaging, v.getPackaging())) {
            variants.findByProductIdAndSizeValueAndColorNameAndPackaging(v.getProductId(), size, color, packaging)
                    .filter(other -> !other.getId().equals(v.getId()))
                    .ifPresent(other -> { throw new ApiExceptions.ConflictException(
                            "A variant with this size/colour/packaging combination already exists"); });
        }
        v.setSizeSystem(request.sizeSystem());
        v.setSizeValue(size);
        v.setColorName(color);
        v.setPackaging(packaging);
        v.setOrigin(request.origin());
        v.setSellingPrice(request.sellingPrice());
        v.setStatus(request.status() != null ? request.status() : v.getStatus());
        // SKU is immutable through this endpoint — regeneration is an explicit authorized action.
        variants.save(v);
        applyVariantAttributes(product, v, request.attributes());
        Map<String, Object> updDetails = new HashMap<>();
        updDetails.put("productId", v.getProductId().toString());
        updDetails.put("size", size);
        updDetails.put("color", color);
        updDetails.put("packaging", packaging);
        audit.record("VARIANT_UPDATED", "PRODUCT_VARIANT", v.getId(), updDetails);
        return toView(product, v);
    }

    @Transactional
    public void deleteIfUnused(UUID id) {
        ProductVariant v = variants.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        if (v.getSku() != null && barcodes.findByVariantIdOrderByGeneratedAtDesc(id).stream()
                .anyMatch(BarcodeRegistry::isActive)) {
            throw new ApiExceptions.ConflictException(
                    "Variant has an active barcode; retire it before deleting, or set the variant INACTIVE instead");
        }
        variants.delete(v);
        audit.record("VARIANT_DELETED", "PRODUCT_VARIANT", id, Map.of("productId", v.getProductId().toString()));
    }

    private void applyVariantAttributes(Product product, ProductVariant v, List<VariantDtos.AttributeValueInput> inputs) {
        if (inputs == null || inputs.isEmpty()) return;
        List<AttributeDtos.EffectiveAttributeView> effective = product.getCategoryId() != null
                ? attributeService.effectiveAttributes(product.getCategoryId())
                : List.of();
        List<ProductDtos.AttributeInput> mapped = inputs.stream()
                .map(i -> new ProductDtos.AttributeInput(i.attributeCode(), i.text(), i.number(), i.bool(),
                        i.date(), i.optionId()))
                .toList();
        // Variant dimensions (size/colour) are carried by the variant columns;
        // extra attributes are optional here — nothing is enforced as required.
        var resolved = attributeResolver.resolve(effective, mapped, java.util.Set.of());
        variantValues.deleteByVariantId(v.getId());
        for (var rv : resolved.values()) {
            VariantAttributeValue vav = new VariantAttributeValue();
            vav.setVariantId(v.getId());
            vav.setAttributeId(UUID.fromString(rv.definition().attributeId()));
            ProductDtos.AttributeInput in = rv.input();
            switch (rv.definition().dataType()) {
                case "TEXT" -> vav.setValueText(in.text());
                case "NUMBER" -> vav.setValueNumber(in.number());
                case "BOOLEAN" -> vav.setValueBool(in.bool());
                case "DATE" -> vav.setValueDate(java.time.LocalDate.parse(in.date()));
                case "SELECT", "MULTI_SELECT", "COLOR", "SIZE" -> vav.setOptionId(UUID.fromString(in.optionId()));
                default -> throw new IllegalStateException();
            }
            variantValues.save(vav);
        }
    }

    private VariantDtos.VariantView toView(Product product, ProductVariant v) {
        String primaryBarcode = barcodes.findByVariantIdAndPrimaryAndActive(v.getId(), true, true)
                .map(BarcodeRegistry::getCode).orElse(null);
        boolean showPrice = product == null
                || SecurityUtils.hasPermission(Permissions.PRODUCT_VIEW);
        Set<String> attributeSummaries = new LinkedHashSet<>();
        if (v.getSizeValue() != null) attributeSummaries.add("size:" + v.getSizeValue());
        if (v.getColorName() != null) attributeSummaries.add("color:" + v.getColorName());
        if (v.getPackaging() != null) attributeSummaries.add("packaging:" + v.getPackaging());
        return new VariantDtos.VariantView(v.getId().toString(), v.getProductId().toString(), v.getSku(),
                v.getSizeSystem(), v.getSizeValue(), v.getColorName(), v.getPackaging(), v.getOrigin(),
                showPrice ? v.getSellingPrice() : null, v.getCurrency(), v.getStatus(), primaryBarcode,
                attributeSummaries, v.getVersion());
    }

    private static String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase();
    }
}
