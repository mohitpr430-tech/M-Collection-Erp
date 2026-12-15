package com.mcollection.erp.catalog.attribute;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class AttributeDtos {
    private AttributeDtos() {}

    public record OptionInput(@NotBlank @Size(max = 80) String value,
                              @NotBlank @Size(max = 120) String label,
                              Integer sortOrder) {}

    public record CreateAttributeRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9_]{2,60}") String code,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Pattern(regexp = "TEXT|NUMBER|BOOLEAN|SELECT|MULTI_SELECT|COLOR|SIZE|DATE") String dataType,
            @Pattern(regexp = "PRODUCT|VARIANT") String level,
            @Size(max = 20) String unit,
            boolean variantDimension,
            List<OptionInput> options) {}

    public record UpdateAttributeRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String unit,
            boolean variantDimension,
            List<OptionInput> options) {}

    public record OptionView(String id, String value, String label, int sortOrder, boolean active) {}

    public record AttributeView(String id, String code, String name, String dataType, String level,
                                String unit, boolean variantDimension, boolean system, String status,
                                List<OptionView> options, long version) {}

    public record CategoryAttributeBinding(
            @Schema(description = "Attribute definition id") @NotBlank String attributeId,
            boolean required,
            Integer sortOrder) {}

    public record EffectiveAttributeView(
            String attributeId, String code, String name, String dataType, String level,
            boolean variantDimension, boolean required, int sortOrder, boolean inherited,
            List<OptionView> options) {}

    public record StatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|ARCHIVED") String status) {}
}
