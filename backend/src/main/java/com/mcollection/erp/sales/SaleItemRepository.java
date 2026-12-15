package com.mcollection.erp.sales;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaleItemRepository extends JpaRepository<SaleItem, UUID> {
    List<SaleItem> findBySaleIdOrderByLineNoAsc(UUID saleId);
    Optional<SaleItem> findByIdAndSaleId(UUID id, UUID saleId);
}
