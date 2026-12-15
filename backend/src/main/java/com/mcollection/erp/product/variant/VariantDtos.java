package com.mcollection.erp.product.variant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/** Variant DTOs: creation, updates, matrix generation, price changes, views. */
public final class VariantDtos {
    private VariantDtos() {}

    @Schema(description = "Attribute value: provide exactly one value field matching the attribute data type")
    public record AttributeValueInput(
            @NotBlank String attributeCode,
            String text,
            BigDecimal number,
            Boolean bool,
            String date,
            String optionId) {}

    public record CreateVariantRequest(
            @Size(max = 20) String sizeSystem,
            @Size(max = 40) String sizeValue,
            @Size(max = 60) String colorName,
            @Pattern(regexp = "BOX|WITHOUT_BOX") String packaging,
            @Pattern(regexp = "CHINA|INDIA") String origin,
            @DecimalMin(value = "0.0") BigDecimal sellingPrice,
            @Pattern(regexp = "ACTIVE|INACTIVE") String status,
            List<AttributeValueInput> attributes) {}

    public record UpdateVariantRequest(
            @Size(max = 20) String sizeSystem,
            @Size(max = 40) String sizeValue,
            @Size(max = 60) String colorName,
            @Pattern(regexp = "BOX|WITHOUT_BOX") String packaging,
            @Pattern(regexp = "CHINA|INDIA") String origin,
            @DecimalMin(value = "0.0") BigDecimal sellingPrice,
            @Pattern(regexp = "ACTIVE|INACTIVE") String status,
            List<AttributeValueInput> attributes) {}

    public record MatrixRequest(
            @Schema(description = "Size option ids (from a SIZE attribute)") List<String> sizeOptionIds,
            @Schema(description = "Colour option ids (from a COLOR attribute)") List<String> colorOptionIds,
            @Schema(description = "Optional packaging dimension") List<String> packagingValues,
            @Schema(description = "Set true to create missing variants immediately") Boolean create,
            BigDecimal sellingPrice) {
        public MatrixRequest {
            if (create == null) create = false; // Jackson 3: absent primitive → null
        }
    }

    public record MatrixSpecRow(String sizeValue, String colorName, String packaging, boolean exists, String existingVariantId) {}

    public record MatrixResponse(String productId, List<MatrixSpecRow> rows, int created, List<String> skipped) {}

    public record VariantView(
            String id, String productId, String sku, String sizeSystem, String sizeValue,
            String colorName, String packaging, String origin, BigDecimal sellingPrice,
            String currency, String status, String primaryBarcode,
            Set<String> attributes, long version) {}

    public record UpdatePriceRequest(@NotNull @DecimalMin(value = "0.0") BigDecimal newPrice,
                                     @Size(max = 300) String reason) {}
}
