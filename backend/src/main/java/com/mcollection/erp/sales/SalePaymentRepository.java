package com.mcollection.erp.sales;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SalePaymentRepository extends JpaRepository<SalePayment, UUID> {
    List<SalePayment> findBySaleIdOrderByCreatedAtAsc(UUID saleId);
    Optional<SalePayment> findByIdAndSaleId(UUID id, UUID saleId);
}
