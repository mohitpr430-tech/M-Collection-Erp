package com.mcollection.erp.company;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/company")
@Tag(name = "Company")
@SecurityRequirement(name = "bearerAuth")
public class CompanyController {

    private final CompanyService companyService;

    public CompanyController(CompanyService companyService) {
        this.companyService = companyService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.COMPANY_VIEW + "')")
    public CompanyDtos.CompanyView get() {
        return companyService.get();
    }

    @PutMapping
    @PreAuthorize("hasAuthority('" + Permissions.COMPANY_UPDATE + "')")
    public CompanyDtos.CompanyView update(@Valid @RequestBody CompanyDtos.UpdateCompanyRequest request) {
        return companyService.update(request);
    }
}
