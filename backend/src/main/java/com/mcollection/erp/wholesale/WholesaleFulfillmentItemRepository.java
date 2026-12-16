package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesaleFulfillmentItemRepository extends JpaRepository<WholesaleFulfillmentItem, UUID> {
    List<WholesaleFulfillmentItem> findByFulfillmentId(UUID fulfillmentId);
}