package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_inventory_allocations")
public class ChannelInventoryAllocation extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "warehouse_id")
    private UUID warehouseId;

    @Column(name = "mode", length = 20)
    private String mode;

    @Column(name = "allocation_qty", nullable = false)
    private Integer allocationQty;

    @Column(name = "safety_stock")
    private Integer safetyStock;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID v) { this.warehouseId = v; }

    public String getMode() { return mode; }
    public void setMode(String v) { this.mode = v; }

    public Integer getAllocationQty() { return allocationQty; }
    public void setAllocationQty(Integer v) { this.allocationQty = v; }

    public Integer getSafetyStock() { return safetyStock; }
    public void setSafetyStock(Integer v) { this.safetyStock = v; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
