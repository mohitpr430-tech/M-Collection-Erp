package com.mcollection.erp.catalog.attribute;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Binding of an attribute to a category. Composite PK (category_id, attribute_id). */
@Entity
@Table(name = "category_attributes")
@IdClass(CategoryAttribute.Pk.class)
public class CategoryAttribute {

    public static class Pk implements Serializable {
        private UUID categoryId;
        private UUID attributeId;

        public Pk() {}
        public Pk(UUID categoryId, UUID attributeId) {
            this.categoryId = categoryId;
            this.attributeId = attributeId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Pk pk)) return false;
            return Objects.equals(categoryId, pk.categoryId) && Objects.equals(attributeId, pk.attributeId);
        }

        @Override
        public int hashCode() { return Objects.hash(categoryId, attributeId); }
    }

    @Id
    @Column(name = "category_id")
    private UUID categoryId;

    @Id
    @Column(name = "attribute_id")
    private UUID attributeId;

    @Column(name = "is_required", nullable = false)
    private boolean required;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }
    public UUID getAttributeId() { return attributeId; }
    public void setAttributeId(UUID attributeId) { this.attributeId = attributeId; }
    public boolean isRequired() { return required; }
    public void setRequired(boolean required) { this.required = required; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
