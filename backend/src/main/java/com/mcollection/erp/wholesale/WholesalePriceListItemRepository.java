package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesalePriceListItemRepository extends JpaRepository<WholesalePriceListItem, UUID> {
    List<WholesalePriceListItem> findByPriceListIdOrderByMinQtyAsc(UUID priceListId);
    List<WholesalePriceListItem> findByPriceListIdAndVariantId(UUID priceListId, UUID variantId);
}
