package com.mcollection.erp.catalog.attribute;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Dynamic attribute definition (data-driven, never a schema change):
 * TEXT, NUMBER, BOOLEAN, SELECT, MULTI_SELECT, COLOR, SIZE, DATE.
 * level=VARIANT attributes feed the variant matrix (size, colour, packaging).
 */
@Entity
@Table(name = "attribute_definitions")
public class AttributeDefinition extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 60)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "data_type", nullable = false, length = 20)
    private String dataType;

    @Column(nullable = false, length = 10)
    private String level = "PRODUCT";

    @Column(length = 20)
    private String unit;

    @Column(name = "is_variant_dimension", nullable = false)
    private boolean variantDimension;

    @Column(name = "is_system", nullable = false)
    private boolean system;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    public boolean isActive() { return "ACTIVE".equals(status); }

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDataType() { return dataType; }
    public void setDataType(String dataType) { this.dataType = dataType; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public boolean isVariantDimension() { return variantDimension; }
    public void setVariantDimension(boolean variantDimension) { this.variantDimension = variantDimension; }
    public boolean isSystem() { return system; }
    public void setSystem(boolean system) { this.system = system; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
