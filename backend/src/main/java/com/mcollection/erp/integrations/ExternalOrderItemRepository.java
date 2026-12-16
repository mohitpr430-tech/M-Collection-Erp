package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExternalOrderItemRepository extends JpaRepository<ExternalOrderItem, UUID> {
    List<ExternalOrderItem> findByOrderIdOrderByLineNoAsc(UUID orderId);
}