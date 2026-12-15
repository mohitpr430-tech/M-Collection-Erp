package com.mcollection.erp.sales;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SalesReturnItemRepository extends JpaRepository<SalesReturnItem, UUID> {
    List<SalesReturnItem> findByReturnIdOrderByCreatedAtAsc(UUID returnId);
}
