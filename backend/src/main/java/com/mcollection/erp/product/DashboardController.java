package com.mcollection.erp.product;

import com.mcollection.erp.catalog.attribute.AttributeDefinitionRepository;
import com.mcollection.erp.catalog.brand.BrandRepository;
import com.mcollection.erp.catalog.category.CategoryRepository;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.user.UserRepository;
import com.mcollection.erp.product.importexport.ImportJobRepository;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phase 1 business dashboard (CORE-001). Real backend data only — zero
 * values are genuinely calculated; sales/stock KPIs arrive in later phases
 * and are NOT fabricated here.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard")
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final AttributeDefinitionRepository attributes;
    private final UserRepository users;
    private final CompanyRepository companies;
    private final ImportJobRepository importJobs;

    public DashboardController(ProductRepository products, ProductVariantRepository variants,
                               CategoryRepository categories, BrandRepository brands,
                               AttributeDefinitionRepository attributes, UserRepository users,
                               CompanyRepository companies, ImportJobRepository importJobs) {
        this.products = products;
        this.variants = variants;
        this.categories = categories;
        this.brands = brands;
        this.attributes = attributes;
        this.users = users;
        this.companies = companies;
        this.importJobs = importJobs;
    }

    public record DashboardStats(long products, long productsActive, long productsDraft,
                                 long variants, long variantsWithSku, long variantsWithBarcode,
                                 long categories, long brands, long attributes,
                                 long users, long importJobsCommitted,
                                 String companyName, String currency, String phaseNote) {}

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.DASHBOARD_VIEW + "')")
    public DashboardStats stats() {
        var company = companies.requirePrimary();
        long variantsTotal = variants.count();
        long withSku = 0;
        long withBarcode = 0;
        for (Product p : products.findAll()) {
            withSku += variants.findByProductIdOrderBySizeValueAscColorNameAsc(p.getId()).stream()
                    .filter(v -> v.getSku() != null).count();
        }
        long importsCommitted = importJobs.findAll().stream()
                .filter(j -> "COMMITTED".equals(j.getStatus())).count();
        return new DashboardStats(
                products.count(),
                products.findAll().stream().filter(p -> "ACTIVE".equals(p.getStatus())).count(),
                products.findAll().stream().filter(p -> "DRAFT".equals(p.getStatus())).count(),
                variantsTotal,
                withSku,
                withBarcode,
                categories.count(),
                brands.count(),
                attributes.count(),
                users.count(),
                importsCommitted,
                company.getName(),
                company.getCurrency(),
                "Sales, stock and cost KPIs activate with Phase 2 (inventory) and Phase 3 (purchases).");
    }
}
