package com.mcollection.erp.catalog.attribute;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "attribute_options")
public class AttributeOption extends BaseEntity {

    @Column(name = "attribute_id", nullable = false)
    private UUID attributeId;

    @Column(nullable = false, length = 80)
    private String value;

    @Column(nullable = false, length = 120)
    private String label;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public UUID getAttributeId() { return attributeId; }
    public void setAttributeId(UUID attributeId) { this.attributeId = attributeId; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
