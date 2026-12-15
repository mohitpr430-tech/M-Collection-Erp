package com.mcollection.erp.company;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Company configuration use-cases (single legal entity in Phase 1). */
@Service
public class CompanyService {

    private final CompanyRepository companies;
    private final AuditService audit;

    public CompanyService(CompanyRepository companies, AuditService audit) {
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public CompanyDtos.CompanyView get() {
        return toView(companies.requirePrimary());
    }

    @Transactional
    public CompanyDtos.CompanyView update(CompanyDtos.UpdateCompanyRequest request) {
        Company c = companies.requirePrimary();
        String beforeName = c.getName();
        c.setName(request.name());
        c.setLegalName(request.legalName());
        c.setEmail(request.email());
        c.setPhone(request.phone());
        c.setAddressLine1(request.addressLine1());
        c.setAddressLine2(request.addressLine2());
        c.setCity(request.city());
        c.setState(request.state());
        c.setPostalCode(request.postalCode());
        if (request.countryCode() != null) c.setCountryCode(request.countryCode().toUpperCase());
        if (request.currency() != null) c.setCurrency(request.currency().toUpperCase());
        if (request.timezone() != null) c.setTimezone(request.timezone());
        if (request.fyStartMonth() != null) c.setFyStartMonth(request.fyStartMonth());
        if (request.docNumbering() != null) c.setDocNumbering(request.docNumbering());
        companies.save(c);
        audit.record("COMPANY_UPDATED", "COMPANY", c.getId(), Map.of("nameBefore", beforeName, "nameAfter", request.name()));
        return toView(c);
    }

    private static CompanyDtos.CompanyView toView(Company c) {
        return new CompanyDtos.CompanyView(c.getId().toString(), c.getCode(), c.getName(), c.getLegalName(),
                c.getEmail(), c.getPhone(), c.getAddressLine1(), c.getAddressLine2(), c.getCity(), c.getState(),
                c.getPostalCode(), c.getCountryCode(), c.getCurrency(), c.getTimezone(), c.getFyStartMonth(),
                c.getDocNumbering(), c.getVersion());
    }
}
