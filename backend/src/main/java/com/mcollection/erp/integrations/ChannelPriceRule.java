package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_price_rules")
public class ChannelPriceRule extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "price", precision = 19, scale = 4)
    private BigDecimal price;

    @Column(name = "min_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal minPrice;

    @Column(name = "max_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal maxPrice;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(name = "effective_to", nullable = false)
    private LocalDate effectiveTo;

    @Column(name = "tax_inclusive")
    private boolean taxInclusive;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal v) { this.price = v; }

    public BigDecimal getMinPrice() { return minPrice; }
    public void setMinPrice(BigDecimal v) { this.minPrice = v; }

    public BigDecimal getMaxPrice() { return maxPrice; }
    public void setMaxPrice(BigDecimal v) { this.maxPrice = v; }

    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal v) { this.discountPercent = v; }

    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate v) { this.effectiveFrom = v; }

    public LocalDate getEffectiveTo() { return effectiveTo; }
    public void setEffectiveTo(LocalDate v) { this.effectiveTo = v; }

    public boolean getTaxInclusive() { return taxInclusive; }
    public void setTaxInclusive(boolean v) { this.taxInclusive = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
