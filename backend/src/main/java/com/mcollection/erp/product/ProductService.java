package com.mcollection.erp.product;

import com.mcollection.erp.audit.AuditLog;
import com.mcollection.erp.audit.AuditLogRepository;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.catalog.attribute.AttributeDtos;
import com.mcollection.erp.catalog.attribute.AttributeService;
import com.mcollection.erp.catalog.brand.Brand;
import com.mcollection.erp.catalog.brand.BrandRepository;
import com.mcollection.erp.catalog.category.Category;
import com.mcollection.erp.catalog.category.CategoryRepository;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.media.ProductMedia;
import com.mcollection.erp.product.media.ProductMediaRepository;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.api.PageResponse;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Product master use-cases. */
@Service
public class ProductService {

    private final ProductRepository products;
    private final ProductAttributeValueRepository attributeValues;
    private final ProductVariantRepository variants;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final CompanyRepository companies;
    private final AttributeService attributeService;
    private final AttributeValueResolver attributeResolver;
    private final ProductMediaRepository mediaRepo;
    private final AuditLogRepository auditLogs;
    private final AuditService audit;

    public ProductService(ProductRepository products, ProductAttributeValueRepository attributeValues,
                          ProductVariantRepository variants, CategoryRepository categories,
                          BrandRepository brands, CompanyRepository companies, AttributeService attributeService,
                          AttributeValueResolver attributeResolver, ProductMediaRepository mediaRepo,
                          AuditLogRepository auditLogs, AuditService audit) {
        this.products = products;
        this.attributeValues = attributeValues;
        this.variants = variants;
        this.categories = categories;
        this.brands = brands;
        this.companies = companies;
        this.attributeService = attributeService;
        this.attributeResolver = attributeResolver;
        this.mediaRepo = mediaRepo;
        this.auditLogs = auditLogs;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductDtos.ProductView> list(ProductFilters f, Pageable pageableIn) {
        Pageable pageable = PageRequest.of(pageableIn.getPageNumber(), Math.min(pageableIn.getPageSize(), 100),
                pageableIn.getSort().isSorted() ? pageableIn.getSort() : Sort.by(Sort.Direction.DESC, "createdAt"));
        UUID companyId = currentCompanyId();
        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("companyId"), companyId));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().toLowerCase() + "%";
                Predicate nameLike = cb.like(cb.lower(root.get("name")), like);
                Predicate codeLike = cb.like(cb.lower(root.get("code")), like);
                Predicate articleLike = cb.like(cb.lower(root.get("articleNo")), like);
                ps.add(cb.or(nameLike, codeLike, articleLike));
            }
            if (f.categoryId() != null) {
                Category c = categories.findById(UUID.fromString(f.categoryId())).orElse(null);
                if (c != null && c.getPath() != null && !c.getPath().isBlank()) {
                    List<UUID> subtree = categories.findSubtreeExcludingSelf(c.getPath(), c.getId()).stream()
                            .map(Category::getId).toList();
                    List<UUID> ids = new ArrayList<>(subtree);
                    ids.add(c.getId());
                    ps.add(root.get("categoryId").in(ids));
                } else {
                    ps.add(cb.equal(root.get("categoryId"), UUID.fromString(f.categoryId())));
                }
            }
            if (f.brandId() != null) ps.add(cb.equal(root.get("brandId"), UUID.fromString(f.brandId())));
            if (f.status() != null && !f.status().isBlank()) ps.add(cb.equal(root.get("status"), f.status()));
            if (f.type() != null && !f.type().isBlank()) ps.add(cb.equal(root.get("type"), f.type()));
            return cb.and(ps.toArray(Predicate[]::new));
        };
        if (Boolean.TRUE.equals(f.hasVariants())) {
            // filter products that own at least one variant via subquery
            spec = spec.and((root, query, cb) -> {
                var sub = query.subquery(Long.class);
                var v = sub.from(ProductVariant.class);
                sub.select(cb.count(v));
                sub.where(cb.equal(v.get("productId"), root.get("id")));
                return cb.greaterThan(sub.getSelection().as(Long.class), 0L);
            });
        }
        Page<Product> page = products.findAll(spec, pageable);
        return PageResponse.of(page, this::toView);
    }

    @Transactional(readOnly = true)
    public ProductDtos.ProductView get(UUID id) {
        Product p = products.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        return toView(p);
    }

    @Transactional
    public ProductDtos.ProductView create(ProductDtos.CreateProductRequest request) {
        UUID companyId = currentCompanyId();
        String code = request.code().trim();
        if (products.existsByCompanyIdAndLowerCode(companyId, code)) {
            throw new ApiExceptions.ConflictException("Product code already exists");
        }
        Category category = requireCategory(request.categoryId());
        Brand brand = requireBrand(request.brandId());

        Product p = new Product();
        p.setCompanyId(companyId);
        p.setType(request.type());
        p.setCode(code);
        p.setArticleNo(request.articleNo());
        p.setName(request.name());
        p.setDescription(request.description());
        p.setCategoryId(category != null ? category.getId() : null);
        p.setBrandId(brand != null ? brand.getId() : null);
        p.setOrigin(request.origin());
        p.setStatus("DRAFT");
        p.setCreatedBy(SecurityUtils.currentUser() != null ? SecurityUtils.currentUser().userId() : null);
        products.save(p);
        applyAttributes(p, category, request.attributes(), true, "PRODUCT_CREATED");
        return toView(p);
    }

    @Transactional
    public ProductDtos.ProductView update(UUID id, ProductDtos.UpdateProductRequest request) {
        Product p = products.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        String code = request.code().trim();
        products.findByCompanyIdAndLowerCode(p.getCompanyId(), code)
                .filter(other -> !other.getId().equals(p.getId()))
                .ifPresent(other -> { throw new ApiExceptions.ConflictException("Product code already exists"); });
        Category category = requireCategory(request.categoryId());
        Brand brand = requireBrand(request.brandId());

        p.setCode(code);
        p.setArticleNo(request.articleNo());
        p.setName(request.name());
        p.setDescription(request.description());
        p.setCategoryId(category != null ? category.getId() : null);
        p.setBrandId(brand != null ? brand.getId() : null);
        p.setOrigin(request.origin());
        p.setUpdatedBy(SecurityUtils.currentUser() != null ? SecurityUtils.currentUser().userId() : null);
        products.save(p);
        applyAttributes(p, category, request.attributes(), true, "PRODUCT_UPDATED");
        return toView(p);
    }

    @Transactional
    public ProductDtos.ProductView setStatus(UUID id, String status) {
        Product p = products.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        if ("ACTIVE".equals(status)) {
            if (!variants.existsActiveVariantWithSku(p.getId())) {
                throw new ApiExceptions.ValidationException(
                        "A product needs at least one active variant with a SKU before activation");
            }
        }
        p.setStatus(status);
        p.setUpdatedBy(SecurityUtils.currentUser() != null ? SecurityUtils.currentUser().userId() : null);
        products.save(p);
        audit.record("PRODUCT_STATUS_CHANGED", "PRODUCT", id, Map.of("status", status, "code", p.getCode()));
        return toView(p);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history(UUID productId, int limit) {
        Product p = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        List<String> variantIds = variants.findByProductIdOrderBySizeValueAscColorNameAsc(productId)
                .stream().map(v -> v.getId().toString()).toList();
        Page<AuditLog> logs = auditLogs.search("PRODUCT", productId.toString(), null, null, null, null,
                PageRequest.of(0, Math.min(Math.max(limit, 1), 200)));
        List<Map<String, Object>> result = new ArrayList<>();
        logs.getContent().forEach(l -> result.add(Map.of(
                "id", l.getId().toString(),
                "action", l.getAction(),
                "actor", l.getActorUsername() != null ? l.getActorUsername() : "system",
                "occurredAt", l.getOccurredAt().toString(),
                "correlationId", l.getCorrelationId() != null ? l.getCorrelationId() : "",
                "details", l.getDetails())));
        for (String vid : variantIds) {
            auditLogs.search("PRODUCT_VARIANT", vid, null, null, null, null, PageRequest.of(0, 100))
                    .getContent()
                    .forEach(l -> result.add(Map.of(
                            "id", l.getId().toString(),
                            "action", l.getAction(),
                            "actor", l.getActorUsername() != null ? l.getActorUsername() : "system",
                            "occurredAt", l.getOccurredAt().toString(),
                            "correlationId", l.getCorrelationId() != null ? l.getCorrelationId() : "",
                            "details", l.getDetails())));
        }
        result.sort((a, b) -> String.valueOf(b.get("occurredAt")).compareTo(String.valueOf(a.get("occurredAt"))));
        return result.stream().limit(Math.min(Math.max(limit, 1), 300)).toList();
    }

    // ------------------------------------------------------------- helpers

    private void applyAttributes(Product p, Category category, List<ProductDtos.AttributeInput> inputs,
                                 boolean enforceRequired, String auditAction) {
        List<AttributeDtos.EffectiveAttributeView> effective =
                category != null ? attributeService.effectiveAttributes(category.getId()) : List.of();
        // Required variant-level attributes (size/colour) belong to variants;
        // only PRODUCT-level required attributes are enforced here.
        Set<String> requiredCodes = enforceRequired
                ? effective.stream()
                        .filter(a -> a.required() && "PRODUCT".equals(a.level()))
                        .map(AttributeDtos.EffectiveAttributeView::code)
                        .collect(java.util.stream.Collectors.toSet())
                : Set.of();
        Map<String, AttributeValueResolver.ResolvedValue> resolved =
                attributeResolver.resolve(effective, inputs, requiredCodes);

        attributeValues.deleteByProductId(p.getId());
        for (AttributeValueResolver.ResolvedValue rv : resolved.values()) {
            ProductAttributeValue pav = new ProductAttributeValue();
            pav.setProductId(p.getId());
            attributeResolver.apply(pav, rv);
            attributeValues.save(pav);
        }
        audit.record(auditAction, "PRODUCT", p.getId(), Map.of(
                "code", p.getCode(), "attributes", resolved.keySet()));
    }

    private Category requireCategory(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) return null;
        Category c = categories.findById(UUID.fromString(categoryId))
                .orElseThrow(() -> new ApiExceptions.ValidationException("Category does not exist"));
        if (!c.isActive()) throw new ApiExceptions.ValidationException("Category is archived");
        return c;
    }

    private Brand requireBrand(String brandId) {
        if (brandId == null || brandId.isBlank()) return null;
        return brands.findById(UUID.fromString(brandId))
                .orElseThrow(() -> new ApiExceptions.ValidationException("Brand does not exist"));
    }

    private UUID currentCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    private ProductDtos.ProductView toView(Product p) {
        Category category = p.getCategoryId() != null ? categories.findById(p.getCategoryId()).orElse(null) : null;
        Brand brand = p.getBrandId() != null ? brands.findById(p.getBrandId()).orElse(null) : null;
        Map<String, AttributeDtos.AttributeView> defsById = new HashMap<>();
        for (AttributeDtos.AttributeView a : attributeService.list(true)) {
            defsById.put(a.id(), a);
        }
        List<ProductDtos.AttributeValueView> attrs = new ArrayList<>();
        for (ProductAttributeValue pav : attributeValues.findByProductId(p.getId())) {
            AttributeDtos.AttributeView def = defsById.get(pav.getAttributeId().toString());
            if (def == null) continue;
            String display = ProductService.AttributeValueViewDisplay.from(pav, def);
            attrs.add(new ProductDtos.AttributeValueView(def.code(), def.name(), def.dataType(),
                    display, pav.getOptionId() != null ? pav.getOptionId().toString() : null));
        }
        List<ProductDtos.VariantBrief> variantBriefs = variants
                .findByProductIdOrderBySizeValueAscColorNameAsc(p.getId()).stream()
                .map(v -> new ProductDtos.VariantBrief(v.getId().toString(), v.getSku(), v.getSizeValue(),
                        v.getColorName(), v.getPackaging(),
                        SecurityUtils.hasPermission(com.mcollection.erp.identity.Permissions.PRODUCT_VIEW)
                                ? v.getSellingPrice() : null,
                        v.getStatus()))
                .toList();
        return new ProductDtos.ProductView(
                p.getId().toString(), p.getType(), p.getCode(), p.getArticleNo(), p.getName(), p.getDescription(),
                category != null ? new ProductDtos.CategoryBrief(category.getId().toString(), category.getCode(),
                        category.getName(), category.getType()) : null,
                brand != null ? new ProductDtos.BrandBrief(brand.getId().toString(), brand.getCode(), brand.getName()) : null,
                p.getOrigin(), p.getStatus(),
                p.getMainImageId() != null ? p.getMainImageId().toString() : null,
                attrs, variantBriefs, p.getVersion(), p.getCreatedAt().toString(), p.getUpdatedAt().toString());
    }

    public record ProductFilters(String q, String categoryId, String brandId, String status, String type,
                                 Boolean hasVariants) {}

    /** Small helper to render display values without leaking entity internals. */
    static final class AttributeValueViewDisplay {
        private AttributeValueViewDisplay() {}
        static String from(ProductAttributeValue pav, AttributeDtos.AttributeView def) {
            if (pav.getOptionId() != null) {
                return def.options().stream()
                        .filter(o -> o.id().equals(pav.getOptionId().toString()))
                        .map(AttributeDtos.OptionView::label)
                        .findFirst().orElse(null);
            }
            if (pav.getValueText() != null) return pav.getValueText();
            if (pav.getValueNumber() != null) return pav.getValueNumber().toPlainString();
            if (pav.getValueBool() != null) return String.valueOf(pav.getValueBool());
            if (pav.getValueDate() != null) return pav.getValueDate().toString();
            return null;
        }
    }
}
