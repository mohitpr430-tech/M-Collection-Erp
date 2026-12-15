package com.mcollection.erp.catalog.brand;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Brand master use-cases. */
@Service
public class BrandService {

    private final BrandRepository brands;
    private final CompanyRepository companies;
    private final AuditService audit;

    public BrandService(BrandRepository brands, CompanyRepository companies, AuditService audit) {
        this.brands = brands;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Brand> list(boolean includeArchived) {
        List<Brand> all = brands.findByCompanyIdOrderByNameAsc(currentCompanyId());
        return includeArchived ? all : all.stream().filter(Brand::isActive).toList();
    }

    @Transactional
    public BrandDtos.BrandView create(BrandDtos.CreateBrandRequest request) {
        UUID companyId = currentCompanyId();
        String lower = request.name().trim().toLowerCase();
        if (brands.existsByCompanyIdAndLowerName(companyId, lower)) {
            throw new ApiExceptions.ConflictException("Brand already exists");
        }
        Brand b = new Brand();
        b.setCompanyId(companyId);
        b.setName(request.name().trim());
        b.setCode(request.code());
        b.setWebsite(request.website());
        b.setLogoStorageKey(request.logoStorageKey());
        b.setStatus("ACTIVE");
        brands.save(b);
        audit.record("BRAND_CREATED", "BRAND", b.getId(), Map.of("name", b.getName()));
        return toView(b);
    }

    @Transactional
    public BrandDtos.BrandView update(UUID id, BrandDtos.UpdateBrandRequest request) {
        Brand b = brands.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Brand not found"));
        String lower = request.name().trim().toLowerCase();
        brands.findByCompanyIdAndLowerName(b.getCompanyId(), lower)
                .filter(other -> !other.getId().equals(b.getId()))
                .ifPresent(other -> { throw new ApiExceptions.ConflictException("Brand already exists"); });
        b.setName(request.name().trim());
        b.setCode(request.code());
        b.setWebsite(request.website());
        if (request.logoStorageKey() != null) b.setLogoStorageKey(request.logoStorageKey());
        brands.save(b);
        audit.record("BRAND_UPDATED", "BRAND", b.getId(), Map.of("name", b.getName()));
        return toView(b);
    }

    @Transactional
    public BrandDtos.BrandView setStatus(UUID id, String status) {
        Brand b = brands.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Brand not found"));
        b.setStatus(status);
        brands.save(b);
        audit.record("BRAND_ARCHIVED".equals(status) ? "BRAND_ARCHIVED" : "BRAND_RESTORED",
                "BRAND", b.getId(), Map.of("name", b.getName()));
        return toView(b);
    }

    private UUID currentCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    private static BrandDtos.BrandView toView(Brand b) {
        return new BrandDtos.BrandView(b.getId().toString(), b.getCode(), b.getName(), b.getWebsite(),
                b.getLogoStorageKey(), b.getStatus(), b.getVersion());
    }
}
