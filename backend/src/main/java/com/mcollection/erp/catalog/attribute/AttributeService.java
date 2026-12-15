package com.mcollection.erp.catalog.attribute;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.catalog.category.Category;
import com.mcollection.erp.catalog.category.CategoryRepository;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Dynamic attribute engine use-cases. Attributes, options and category
 * bindings are data — adding a category or product type never needs a
 * schema change. Effective attribute set is inherited down the tree.
 */
@Service
public class AttributeService {

    private final AttributeDefinitionRepository definitions;
    private final AttributeOptionRepository options;
    private final CategoryAttributeRepository bindings;
    private final CategoryRepository categories;
    private final CompanyRepository companies;
    private final AuditService audit;

    public AttributeService(AttributeDefinitionRepository definitions, AttributeOptionRepository options,
                            CategoryAttributeRepository bindings, CategoryRepository categories,
                            CompanyRepository companies, AuditService audit) {
        this.definitions = definitions;
        this.options = options;
        this.bindings = bindings;
        this.categories = categories;
        this.companies = companies;
        this.audit = audit;
    }

    // ------------------------------------------------------------- definitions

    @Transactional(readOnly = true)
    public List<AttributeDtos.AttributeView> list(boolean includeArchived) {
        List<AttributeDefinition> defs = definitions.findByCompanyIdOrderByLevelAscCodeAsc(currentCompanyId());
        if (!includeArchived) defs = defs.stream().filter(AttributeDefinition::isActive).toList();
        return defs.stream().map(this::toView).toList();
    }

    @Transactional
    public AttributeDtos.AttributeView create(AttributeDtos.CreateAttributeRequest request) {
        UUID companyId = currentCompanyId();
        if (definitions.existsByCompanyIdAndCodeIgnoreCase(companyId, request.code())) {
            throw new ApiExceptions.ConflictException("Attribute code already exists");
        }
        validateOptionCardinality(request.dataType(), request.options());
        AttributeDefinition def = new AttributeDefinition();
        def.setCompanyId(companyId);
        def.setCode(request.code().trim().toLowerCase());
        def.setName(request.name());
        def.setDataType(request.dataType());
        def.setLevel(request.level() != null ? request.level() : "PRODUCT");
        def.setUnit(request.unit());
        def.setVariantDimension(request.variantDimension());
        def.setSystem(false);
        def.setStatus("ACTIVE");
        definitions.save(def);
        replaceOptions(def, request.options());
        audit.record("ATTRIBUTE_CREATED", "ATTRIBUTE", def.getId(), Map.of("code", def.getCode(), "dataType", def.getDataType()));
        return toView(def);
    }

    @Transactional
    public AttributeDtos.AttributeView update(UUID id, AttributeDtos.UpdateAttributeRequest request) {
        AttributeDefinition def = definitions.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Attribute not found"));
        validateOptionCardinality(def.getDataType(), request.options());
        def.setName(request.name());
        def.setUnit(request.unit());
        def.setVariantDimension(request.variantDimension());
        definitions.save(def);
        if (request.options() != null) {
            replaceOptions(def, request.options());
        }
        audit.record("ATTRIBUTE_UPDATED", "ATTRIBUTE", def.getId(), Map.of("code", def.getCode()));
        return toView(def);
    }

    @Transactional
    public AttributeDtos.AttributeView setStatus(UUID id, String status) {
        AttributeDefinition def = definitions.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Attribute not found"));
        def.setStatus(status);
        definitions.save(def);
        audit.record("ATTRIBUTE_ARCHIVED".equals(status) ? "ATTRIBUTE_ARCHIVED" : "ATTRIBUTE_RESTORED",
                "ATTRIBUTE", def.getId(), Map.of("code", def.getCode()));
        return toView(def);
    }

    // ----------------------------------------------------------- bindings

    @Transactional
    public List<AttributeDtos.EffectiveAttributeView> setCategoryBindings(UUID categoryId, List<AttributeDtos.CategoryAttributeBinding> request) {
        Category category = categories.findById(categoryId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Category not found"));
        bindings.deleteByCategoryId(categoryId);
        if (request != null) {
            int order = 10;
            for (AttributeDtos.CategoryAttributeBinding b : request) {
                AttributeDefinition def = definitions.findById(UUID.fromString(b.attributeId()))
                        .orElseThrow(() -> new ApiExceptions.ValidationException("Unknown attribute: " + b.attributeId()));
                CategoryAttribute ca = new CategoryAttribute();
                ca.setCategoryId(categoryId);
                ca.setAttributeId(def.getId());
                ca.setRequired(b.required());
                ca.setSortOrder(b.sortOrder() != null ? b.sortOrder() : order);
                bindings.save(ca);
                order += 10;
            }
        }
        audit.record("CATEGORY_ATTRIBUTES_BOUND", "CATEGORY", categoryId,
                Map.of("categoryCode", category.getCode(), "bindingCount", request == null ? 0 : request.size()));
        return effectiveAttributes(categoryId);
    }

    /**
     * Effective attribute set for a category: its own bindings plus every
     * ancestor binding (inherited), ordered by depth then sort order.
     */
    @Transactional(readOnly = true)
    public List<AttributeDtos.EffectiveAttributeView> effectiveAttributes(UUID categoryId) {
        Category category = categories.findById(categoryId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Category not found"));
        List<UUID> chain = new ArrayList<>();
        if (category.getPath() != null && !category.getPath().isBlank()) {
            for (String part : category.getPath().split("/")) {
                if (!part.isBlank()) chain.add(UUID.fromString(part));
            }
        } else {
            chain.add(category.getId());
        }
        Map<UUID, Integer> chainIndex = new HashMap<>();
        for (int i = 0; i < chain.size(); i++) chainIndex.put(chain.get(i), i);

        LinkedHashMap<UUID, AttributeDtos.EffectiveAttributeView> result = new LinkedHashMap<>();
        for (UUID catId : chain) {
            for (CategoryAttribute ca : bindings.findByCategoryIdOrderBySortOrderAsc(catId)) {
                AttributeDefinition def = definitions.findById(ca.getAttributeId()).orElse(null);
                if (def == null || !def.isActive()) continue;
                boolean inherited = !catId.equals(category.getId());
                AttributeDtos.EffectiveAttributeView view = new AttributeDtos.EffectiveAttributeView(
                        def.getId().toString(), def.getCode(), def.getName(), def.getDataType(), def.getLevel(),
                        def.isVariantDimension(), ca.isRequired(), ca.getSortOrder(), inherited,
                        options.findByAttributeIdOrderBySortOrderAscValueAsc(def.getId()).stream()
                                .filter(AttributeOption::isActive)
                                .map(o -> new AttributeDtos.OptionView(o.getId().toString(), o.getValue(), o.getLabel(), o.getSortOrder(), o.isActive()))
                                .toList());
                result.merge(def.getId(), view, (existing, incoming) -> incoming);
            }
        }
        return List.copyOf(result.values());
    }

    // ----------------------------------------------------------- helpers

    private void validateOptionCardinality(String dataType, List<AttributeDtos.OptionInput> optionInputs) {
        if (List.of("SELECT", "MULTI_SELECT", "COLOR", "SIZE").contains(dataType)
                && (optionInputs == null || optionInputs.isEmpty())) {
            throw new ApiExceptions.ValidationException("Attribute type " + dataType + " requires at least one option");
        }
    }

    private void replaceOptions(AttributeDefinition def, List<AttributeDtos.OptionInput> optionInputs) {
        List<AttributeOption> existing = options.findByAttributeIdOrderBySortOrderAscValueAsc(def.getId());
        Map<String, AttributeOption> byValue = new HashMap<>();
        existing.forEach(o -> byValue.put(o.getValue().toLowerCase(), o));
        Set<String> seen = new HashSet<>();
        int order = 10;
        for (AttributeDtos.OptionInput in : optionInputs) {
            String value = in.value().trim();
            String key = value.toLowerCase();
            if (!seen.add(key)) {
                throw new ApiExceptions.ValidationException("Duplicate option value: " + value);
            }
            AttributeOption o = byValue.getOrDefault(key, new AttributeOption());
            o.setAttributeId(def.getId());
            o.setValue(value);
            o.setLabel(in.label() != null ? in.label() : value);
            o.setSortOrder(in.sortOrder() != null ? in.sortOrder() : order);
            o.setActive(true);
            options.save(o);
            order += 10;
        }
        // deactivate options no longer present
        for (AttributeOption o : existing) {
            if (!seen.contains(o.getValue().toLowerCase())) {
                o.setActive(false);
                options.save(o);
            }
        }
    }

    private UUID currentCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    private AttributeDtos.AttributeView toView(AttributeDefinition def) {
        return new AttributeDtos.AttributeView(def.getId().toString(), def.getCode(), def.getName(),
                def.getDataType(), def.getLevel(), def.getUnit(), def.isVariantDimension(), def.isSystem(),
                def.getStatus(),
                options.findByAttributeIdOrderBySortOrderAscValueAsc(def.getId()).stream()
                        .map(o -> new AttributeDtos.OptionView(o.getId().toString(), o.getValue(), o.getLabel(), o.getSortOrder(), o.isActive()))
                        .toList(),
                def.getVersion());
    }
}
