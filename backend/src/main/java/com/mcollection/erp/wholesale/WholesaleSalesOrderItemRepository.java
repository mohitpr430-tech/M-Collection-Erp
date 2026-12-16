package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesaleSalesOrderItemRepository extends JpaRepository<WholesaleSalesOrderItem, UUID> {
    List<WholesaleSalesOrderItem> findByOrderIdOrderByLineNoAsc(UUID orderId);
}