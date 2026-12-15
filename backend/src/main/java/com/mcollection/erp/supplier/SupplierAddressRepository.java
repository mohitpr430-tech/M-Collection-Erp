package com.mcollection.erp.supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupplierAddressRepository extends JpaRepository<SupplierAddress, UUID> {
    List<SupplierAddress> findBySupplierIdOrderByCreatedAtAsc(UUID supplierId);
    void deleteBySupplierId(UUID supplierId);
}
