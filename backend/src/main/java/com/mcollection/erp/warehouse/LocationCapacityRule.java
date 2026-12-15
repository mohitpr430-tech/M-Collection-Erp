package com.mcollection.erp.warehouse;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * How much shelf space one unit of a packaging type consumes
 * (pair-equivalents). FALLBACK: explicit BOX/WITHOUT_BOX rule → DEFAULT
 * rule → 1.0. Seeded example: BOX = 1.5, WITHOUT_BOX = 1.0.
 */
@Entity
@Table(name = "location_capacity_rules")
public class LocationCapacityRule extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    private WarehouseLocation location;

    @Column(nullable = false, length = 20)
    private String packaging; // DEFAULT | BOX | WITHOUT_BOX

    @Column(name = "units_per_item", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitsPerItem;

    public WarehouseLocation getLocation() { return location; }
    public void setLocation(WarehouseLocation location) { this.location = location; }
    public String getPackaging() { return packaging; }
    public void setPackaging(String packaging) { this.packaging = packaging; }
    public BigDecimal getUnitsPerItem() { return unitsPerItem; }
    public void setUnitsPerItem(BigDecimal unitsPerItem) { this.unitsPerItem = unitsPerItem; }
}
