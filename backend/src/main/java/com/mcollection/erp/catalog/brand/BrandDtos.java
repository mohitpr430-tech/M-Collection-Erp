package com.mcollection.erp.catalog.brand;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class BrandDtos {
    private BrandDtos() {}

    public record CreateBrandRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 40) String code,
            @Size(max = 200) String website,
            @Schema(description = "Optional brand logo (storage key; set via logo upload)") String logoStorageKey) {}

    public record UpdateBrandRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 40) String code,
            @Size(max = 200) String website,
            String logoStorageKey) {}

    public record StatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|ARCHIVED") String status) {}

    public record BrandView(String id, String code, String name, String website, String logoStorageKey,
                            String status, long version) {}
}
