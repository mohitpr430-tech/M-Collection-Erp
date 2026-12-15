package com.mcollection.erp.catalog.category;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories")
@SecurityRequirement(name = "bearerAuth")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.CATEGORY_VIEW + "')")
    public List<CategoryDtos.CategoryTreeNode> tree(@RequestParam(defaultValue = "false") boolean includeArchived) {
        return categoryService.tree(includeArchived);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.CATEGORY_CREATE + "')")
    public ResponseEntity<CategoryDtos.CategoryView> create(@Valid @RequestBody CategoryDtos.CreateCategoryRequest request) {
        return ResponseEntity.status(201).body(categoryService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.CATEGORY_UPDATE + "')")
    public CategoryDtos.CategoryView update(@PathVariable UUID id, @Valid @RequestBody CategoryDtos.UpdateCategoryRequest request) {
        return categoryService.update(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('" + Permissions.CATEGORY_ARCHIVE + "')")
    public CategoryDtos.CategoryView setStatus(@PathVariable UUID id, @Valid @RequestBody CategoryDtos.StatusRequest request) {
        return categoryService.setStatus(id, request.status());
    }
}
