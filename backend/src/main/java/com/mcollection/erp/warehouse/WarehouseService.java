package com.mcollection.erp.warehouse;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WarehouseService {

    private final WarehouseRepository warehouses;
    private final CompanyRepository companies;
    private final AuditService audit;

    public WarehouseService(WarehouseRepository warehouses, CompanyRepository companies, AuditService audit) {
        this.warehouses = warehouses;
        this.companies = companies;
        this.audit = audit;
    }

    public record WarehouseRequest(String code, String name, String addressLine1, String addressLine2,
                                   String city, String state, String postalCode, String status) {}

    @Transactional(readOnly = true)
    public List<Warehouse> list() {
        return warehouses.findByCompanyIdOrderByCreatedAtAsc(currentCompanyId());
    }

    @Transactional
    public Warehouse create(WarehouseRequest req) {
        UUID companyId = currentCompanyId();
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Warehouse code and name are required");
        }
        if (!req.code().matches("[A-Za-z0-9_-]{2,20}")) {
            throw new ApiExceptions.ValidationException("Warehouse code must be 2-20 characters (letters, digits, dash, underscore)");
        }
        if (warehouses.findByCompanyAndCode(companyId, req.code()).isPresent()) {
            throw new ApiExceptions.ConflictException("Warehouse code already exists: " + req.code());
        }
        Warehouse w = new Warehouse();
        w.setCompanyId(companyId);
        w.setCode(req.code().toUpperCase());
        w.setName(req.name());
        applyOptional(w, req);
        warehouses.save(w);
        audit.record("WAREHOUSE_CREATED", "WAREHOUSE", w.getId(), Map.of("code", w.getCode(), "name", w.getName()));
        return w;
    }

    @Transactional
    public Warehouse update(UUID id, WarehouseRequest req, Long version) {
        Warehouse w = warehouses.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Warehouse not found"));
        if (version != null && version != w.getVersion()) {
            throw new ApiExceptions.ConflictException("Concurrent modification — reload and retry");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Warehouse name is required");
        }
        w.setName(req.name());
        applyOptional(w, req);
        w.setUpdatedAt(OffsetDateTime.now());
        warehouses.save(w);
        audit.record("WAREHOUSE_UPDATED", "WAREHOUSE", w.getId(), Map.of("code", w.getCode()));
        return w;
    }

    private void applyOptional(Warehouse w, WarehouseRequest req) {
        if (req.addressLine1() != null) w.setAddressLine1(req.addressLine1());
        if (req.addressLine2() != null) w.setAddressLine2(req.addressLine2());
        if (req.city() != null) w.setCity(req.city());
        if (req.state() != null) w.setState(req.state());
        if (req.postalCode() != null) w.setPostalCode(req.postalCode());
        if (req.status() != null) {
            if (!"ACTIVE".equals(req.status()) && !"INACTIVE".equals(req.status())) {
                throw new ApiExceptions.ValidationException("status must be ACTIVE or INACTIVE");
            }
            w.setStatus(req.status());
        }
    }

    private UUID currentCompanyId() {
        var p = SecurityUtils.requireUser();
        return p.companyId() != null ? p.companyId() : companies.requirePrimary().getId();
    }
}
