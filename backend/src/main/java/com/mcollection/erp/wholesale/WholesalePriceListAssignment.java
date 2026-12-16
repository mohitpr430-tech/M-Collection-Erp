package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** Assigns a price list to a customer or to a customer category. */
@Entity
@Table(name = "wholesale_price_list_assignments")
public class WholesalePriceListAssignment extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "price_list_id", nullable = false)
    private UUID priceListId;

    @Column(name = "scope", nullable = false, length = 20)
    private String scope;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getPriceListId() { return priceListId; }
    public void setPriceListId(UUID v) { this.priceListId = v; }
    public String getScope() { return scope; }
    public void setScope(String v) { this.scope = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID v) { this.categoryId = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
