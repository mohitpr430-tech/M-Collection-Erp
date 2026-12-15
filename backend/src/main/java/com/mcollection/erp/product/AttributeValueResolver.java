package com.mcollection.erp.product;

import com.mcollection.erp.catalog.attribute.AttributeDtos;
import com.mcollection.erp.catalog.attribute.AttributeOption;
import com.mcollection.erp.catalog.attribute.AttributeOptionRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Resolves and validates dynamic attribute values against the effective
 * attribute set of the product's category (data-driven, no schema changes).
 * Required attributes must be present; SELECT types must reference a valid
 * option of the attribute.
 */
@Component
public class AttributeValueResolver {

    private final AttributeOptionRepository options;

    public AttributeValueResolver(AttributeOptionRepository options) {
        this.options = options;
    }

    /**
     * @param requiredCodes codes of attributes whose absence is rejected here.
     *                      Variant-level required attributes (size/colour) are
     *                      satisfied by the variant's own scalars — enforce only
     *                      the levels appropriate for the caller.
     */
    public Map<String, ResolvedValue> resolve(List<AttributeDtos.EffectiveAttributeView> effective,
                                              List<ProductDtos.AttributeInput> inputs,
                                              Set<String> requiredCodes) {
        Map<String, AttributeDtos.EffectiveAttributeView> byCode = new HashMap<>();
        for (AttributeDtos.EffectiveAttributeView a : effective) byCode.put(a.code(), a);

        Map<String, ResolvedValue> resolved = new LinkedHashMap<>();
        if (inputs != null) {
            for (ProductDtos.AttributeInput in : inputs) {
                AttributeDtos.EffectiveAttributeView def = byCode.get(in.attributeCode());
                if (def == null) {
                    throw new ApiExceptions.ValidationException(
                            "Attribute '" + in.attributeCode() + "' is not configured for this category");
                }
                resolved.put(def.code(), new ResolvedValue(def, in));
            }
        }
        if (requiredCodes != null) {
            for (String code : requiredCodes) {
                if (!resolved.containsKey(code)) {
                    AttributeDtos.EffectiveAttributeView a = byCode.get(code);
                    throw new ApiExceptions.ValidationException(
                            "Missing required attribute: " + (a != null ? a.name() : code) + " (" + code + ")");
                }
            }
        }
        // validate values by type
        for (ResolvedValue rv : resolved.values()) {
            validate(rv.definition(), rv.input());
        }
        return resolved;
    }

    private void validate(AttributeDtos.EffectiveAttributeView def, ProductDtos.AttributeInput in) {
        int set = (in.text() != null ? 1 : 0) + (in.number() != null ? 1 : 0) + (in.bool() != null ? 1 : 0)
                + (in.date() != null ? 1 : 0) + (in.optionId() != null ? 1 : 0);
        if (set != 1) {
            throw new ApiExceptions.ValidationException(
                    "Attribute '" + def.code() + "' needs exactly one value field");
        }
        switch (def.dataType()) {
            case "TEXT" -> {
                if (in.text() == null) throw typeMismatch(def);
            }
            case "NUMBER" -> {
                if (in.number() == null) throw typeMismatch(def);
            }
            case "BOOLEAN" -> {
                if (in.bool() == null) throw typeMismatch(def);
            }
            case "DATE" -> {
                if (in.date() == null) throw typeMismatch(def);
                try {
                    LocalDate.parse(in.date());
                } catch (DateTimeParseException e) {
                    throw new ApiExceptions.ValidationException(
                            "Attribute '" + def.code() + "' needs an ISO date (yyyy-MM-dd)");
                }
            }
            case "SELECT", "MULTI_SELECT", "COLOR", "SIZE" -> {
                if (in.optionId() == null) {
                    throw new ApiExceptions.ValidationException(
                            "Attribute '" + def.code() + "' requires an optionId from its configured options");
                }
                boolean valid = def.options().stream().anyMatch(o -> o.id().equals(in.optionId()));
                if (!valid) {
                    throw new ApiExceptions.ValidationException(
                            "Option " + in.optionId() + " does not belong to attribute '" + def.code() + "'");
                }
            }
            default -> throw new ApiExceptions.ValidationException("Unknown attribute type " + def.dataType());
        }
    }

    private static ApiExceptions.ValidationException typeMismatch(AttributeDtos.EffectiveAttributeView def) {
        return new ApiExceptions.ValidationException(
                "Attribute '" + def.code() + "' expects a " + def.dataType() + " value");
    }

    public record ResolvedValue(AttributeDtos.EffectiveAttributeView definition, ProductDtos.AttributeInput input) {}

    /** Maps a resolved input to entity value columns. */
    public void apply(ProductAttributeValue entity, ResolvedValue rv) {
        entity.setAttributeId(UUID.fromString(rv.definition().attributeId()));
        ProductDtos.AttributeInput in = rv.input();
        entity.setValueText(null);
        entity.setValueNumber(null);
        entity.setValueBool(null);
        entity.setValueDate(null);
        entity.setOptionId(null);
        switch (rv.definition().dataType()) {
            case "TEXT" -> entity.setValueText(in.text());
            case "NUMBER" -> entity.setValueNumber(in.number());
            case "BOOLEAN" -> entity.setValueBool(in.bool());
            case "DATE" -> entity.setValueDate(LocalDate.parse(in.date()));
            case "SELECT", "MULTI_SELECT", "COLOR", "SIZE" -> {
                AttributeOption option = options.findById(UUID.fromString(in.optionId()))
                        .orElseThrow(() -> new ApiExceptions.ValidationException("Invalid option"));
                entity.setOptionId(option.getId());
            }
            default -> throw new IllegalStateException();
        }
    }

    public static String displayValue(ProductDtos.AttributeInput in, List<AttributeDtos.OptionView> opts) {
        if (in == null) return null;
        if (in.optionId() != null) {
            return opts.stream().filter(o -> o.id().equals(in.optionId())).map(o -> o.label())
                    .findFirst().orElse(in.optionId());
        }
        if (in.text() != null) return in.text();
        if (in.number() != null) return String.valueOf(in.number());
        if (in.bool() != null) return String.valueOf(in.bool());
        if (in.date() != null) return in.date();
        return null;
    }
}
