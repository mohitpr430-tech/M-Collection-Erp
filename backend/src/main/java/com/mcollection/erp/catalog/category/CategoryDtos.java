package com.mcollection.erp.catalog.category;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class CategoryDtos {
    private CategoryDtos() {}

    public record CreateCategoryRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,40}") String code,
            @Schema(description = "Parent category id (omit for root)") String parentId,
            @Pattern(regexp = "SHOES|CLOTHING|GENERAL", message = "type must be SHOES, CLOTHING or GENERAL") String type,
            Integer sortOrder) {}

    public record UpdateCategoryRequest(
            @NotBlank @Size(max = 120) String name,
            @Schema(description = "New parent category id; null moves to root") String parentId,
            @Pattern(regexp = "SHOES|CLOTHING|GENERAL") String type,
            Integer sortOrder) {}

    public record StatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|ARCHIVED") String status) {}

    public record CategoryView(
            String id, String parentId, String code, String name, String type,
            String path, int depth, String status, int sortOrder, long version) {}

    public record CategoryTreeNode(CategoryView category, List<CategoryTreeNode> children) {}
}
