package com.mcollection.erp.warehouse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WarehouseRepository extends JpaRepository<Warehouse, UUID> {

    @Query("SELECT w FROM Warehouse w WHERE w.companyId = :companyId AND lower(w.code) = lower(:code)")
    Optional<Warehouse> findByCompanyAndCode(UUID companyId, String code);

    List<Warehouse> findByCompanyIdOrderByCreatedAtAsc(UUID companyId);
}
