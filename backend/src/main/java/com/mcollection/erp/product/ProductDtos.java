package com.mcollection.erp.product;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public final class ProductDtos {
    private ProductDtos() {}

    public record AttributeInput(
            @NotBlank String attributeCode,
            String text,
            BigDecimal number,
            Boolean bool,
            String date,
            String optionId) {}

    public record CreateProductRequest(
            @NotBlank @Pattern(regexp = "SHOES|CLOTHING|GENERAL") String type,
            @NotBlank @Size(max = 60) String code,
            @Size(max = 60) String articleNo,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 4000) String description,
            @Schema(description = "Category id") String categoryId,
            @Schema(description = "Brand id") String brandId,
            @Pattern(regexp = "CHINA|INDIA") String origin,
            List<AttributeInput> attributes) {}

    public record UpdateProductRequest(
            @NotBlank @Size(max = 60) String code,
            @Size(max = 60) String articleNo,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 4000) String description,
            String categoryId,
            String brandId,
            @Pattern(regexp = "CHINA|INDIA") String origin,
            List<AttributeInput> attributes) {}

    public record StatusRequest(@NotBlank @Pattern(regexp = "DRAFT|ACTIVE|ARCHIVED") String status) {}

    public record CategoryBrief(String id, String code, String name, String type) {}

    public record BrandBrief(String id, String code, String name) {}

    public record AttributeValueView(String attributeCode, String attributeName, String dataType,
                                     String displayValue, String optionId) {}

    public record VariantBrief(String id, String sku, String sizeValue, String colorName, String packaging,
                               BigDecimal sellingPrice, String status) {}

    public record ProductView(
            String id, String type, String code, String articleNo, String name, String description,
            CategoryBrief category, BrandBrief brand, String origin, String status,
            String mainImageId, List<AttributeValueView> attributes,
            List<VariantBrief> variants, long version, String createdAt, String updatedAt) {}
}
