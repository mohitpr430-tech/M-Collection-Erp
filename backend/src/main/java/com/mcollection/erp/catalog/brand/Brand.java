package com.mcollection.erp.catalog.brand;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "brands")
public class Brand extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(length = 40)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "logo_storage_key", length = 500)
    private String logoStorageKey;

    @Column(length = 200)
    private String website;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    public boolean isActive() { return "ACTIVE".equals(status); }

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getLogoStorageKey() { return logoStorageKey; }
    public void setLogoStorageKey(String logoStorageKey) { this.logoStorageKey = logoStorageKey; }
    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
