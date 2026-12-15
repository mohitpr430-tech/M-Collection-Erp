package com.mcollection.erp.catalog.category;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Category tree use-cases: create/move/rename with path maintenance, archive, tree view. */
@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final CompanyRepository companies;
    private final AuditService audit;

    public CategoryService(CategoryRepository categories, CompanyRepository companies, AuditService audit) {
        this.categories = categories;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Category> listActive() {
        return categories.findByCompanyIdOrderByDepthAscSortOrderAscNameAsc(currentCompanyId()).stream()
                .filter(Category::isActive)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryDtos.CategoryTreeNode> tree(boolean includeArchived) {
        List<Category> all = categories.findByCompanyIdOrderByDepthAscSortOrderAscNameAsc(currentCompanyId());
        if (!includeArchived) all = all.stream().filter(Category::isActive).toList();
        Map<UUID, List<Category>> byParent = new HashMap<>();
        for (Category c : all) byParent.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(c);
        return byParent.getOrDefault(null, List.of()).stream().map(c -> buildNode(c, byParent)).toList();
    }

    @Transactional(readOnly = true)
    public Category get(UUID id) {
        Category c = categories.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Category not found"));
        return c;
    }

    @Transactional
    public CategoryDtos.CategoryView create(CategoryDtos.CreateCategoryRequest request) {
        UUID companyId = currentCompanyId();
        if (categories.existsByCompanyIdAndCodeIgnoreCase(companyId, request.code())) {
            throw new ApiExceptions.ConflictException("Category code already exists");
        }
        Category parent = null;
        if (request.parentId() != null && !request.parentId().isBlank()) {
            parent = categories.findById(UUID.fromString(request.parentId()))
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Parent category does not exist"));
            if (!parent.isActive()) {
                throw new ApiExceptions.ValidationException("Cannot create a child under an archived category");
            }
        }
        Category c = new Category();
        c.setCompanyId(companyId);
        c.setCode(request.code().trim().toUpperCase());
        c.setName(request.name());
        c.setType(request.type() != null ? request.type() : (parent != null ? parent.getType() : "GENERAL"));
        c.setParentId(parent != null ? parent.getId() : null);
        c.setDepth(parent != null ? parent.getDepth() + 1 : 0);
        c.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        c.setStatus("ACTIVE");
        categories.save(c);
        c.setPath((parent != null ? parent.getPath() : "") + "/" + c.getId());
        categories.save(c);
        audit.record("CATEGORY_CREATED", "CATEGORY", c.getId(), Map.of("code", c.getCode(), "name", c.getName()));
        return toView(c);
    }

    @Transactional
    public CategoryDtos.CategoryView update(UUID id, CategoryDtos.UpdateCategoryRequest request) {
        Category c = categories.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Category not found"));
        Category oldParent = c.getParentId() != null ? categories.findById(c.getParentId()).orElse(null) : null;
        c.setName(request.name());
        if (request.type() != null) c.setType(request.type());
        if (request.sortOrder() != null) c.setSortOrder(request.sortOrder());

        UUID newParentId = (request.parentId() == null || request.parentId().isBlank()) ? null : UUID.fromString(request.parentId());
        boolean parentChanged = !Objects.equals(newParentId, c.getParentId());
        if (parentChanged) {
            if (newParentId != null) {
                Category newParent = categories.findById(newParentId)
                        .orElseThrow(() -> new ApiExceptions.ValidationException("New parent category does not exist"));
                if (newParent.getId().equals(c.getId()) || newParent.getPath().contains(c.getId().toString())) {
                    throw new ApiExceptions.ValidationException("Cannot move a category under itself or its descendants");
                }
                c.setParentId(newParent.getId());
                c.setDepth(newParent.getDepth() + 1);
                String newPath = newParent.getPath() + "/" + c.getId();
                moveSubtree(c, newPath);
            } else {
                c.setParentId(null);
                c.setDepth(0);
                moveSubtree(c, "/" + c.getId());
            }
        }
        categories.save(c);
        audit.record("CATEGORY_UPDATED", "CATEGORY", c.getId(), Map.of(
                "name", request.name(),
                "reparented", parentChanged,
                "parentBefore", oldParent != null ? oldParent.getCode() : null));
        return toView(c);
    }

    @Transactional
    public CategoryDtos.CategoryView setStatus(UUID id, String status) {
        Category c = categories.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Category not found"));
        if ("ARCHIVED".equals(status)) {
            long activeChildren = categories.countByParentIdAndStatus(c.getId(), "ACTIVE");
            if (activeChildren > 0) {
                throw new ApiExceptions.ValidationException("Archive or move the child categories first");
            }
            // Archiving a category with products is allowed but recorded explicitly.
            audit.record("CATEGORY_ARCHIVED", "CATEGORY", c.getId(), Map.of("code", c.getCode()));
        } else {
            // restore cascades down the subtree
            categories.findSubtreeExcludingSelf(c.getPath(), c.getId())
                    .forEach(child -> child.setStatus("ACTIVE"));
            audit.record("CATEGORY_RESTORED", "CATEGORY", c.getId(), Map.of("code", c.getCode()));
        }
        c.setStatus(status);
        categories.save(c);
        return toView(c);
    }

    private void moveSubtree(Category root, String newRootPath) {
        root.setPath(newRootPath);
        categories.save(root);
        List<Category> subtree = categories.findSubtreeExcludingSelf(root.getPath(), root.getId());
        for (Category child : subtree) {
            String oldPath = child.getPath();
            int idx = oldPath.indexOf(root.getId().toString());
            String suffix = idx >= 0 ? oldPath.substring(idx + root.getId().toString().length()) : "";
            child.setPath(newRootPath + suffix);
            child.setDepth((int) child.getPath().chars().filter(ch -> ch == '/').count() - 1);
            categories.save(child);
        }
    }

    private CategoryDtos.CategoryTreeNode buildNode(Category c, Map<UUID, List<Category>> byParent) {
        List<CategoryDtos.CategoryTreeNode> children = byParent.getOrDefault(c.getId(), List.of()).stream()
                .map(child -> buildNode(child, byParent))
                .toList();
        return new CategoryDtos.CategoryTreeNode(toView(c), children);
    }

    private UUID currentCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    private static CategoryDtos.CategoryView toView(Category c) {
        return new CategoryDtos.CategoryView(c.getId().toString(), c.getParentId() != null ? c.getParentId().toString() : null,
                c.getCode(), c.getName(), c.getType(), c.getPath(), c.getDepth(), c.getStatus(), c.getSortOrder(), c.getVersion());
    }
}
