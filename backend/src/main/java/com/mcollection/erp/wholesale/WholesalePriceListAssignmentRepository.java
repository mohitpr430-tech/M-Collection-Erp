package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesalePriceListAssignmentRepository extends JpaRepository<WholesalePriceListAssignment, UUID> {
    List<WholesalePriceListAssignment> findByCustomerId(UUID customerId);
    List<WholesalePriceListAssignment> findByCategoryId(UUID categoryId);
    List<WholesalePriceListAssignment> findByPriceListId(UUID priceListId);
}
