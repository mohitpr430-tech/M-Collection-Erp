package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, UUID> {

    List<InventoryReservation> findBySourceAndReferenceOrderIdAndStatus(String source, String referenceOrderId, String status);

    Optional<InventoryReservation> findFirstByCompanyIdAndSourceAndReferenceOrderIdAndStatusOrderByCreatedAtAsc(
            UUID companyId, String source, String referenceOrderId, String status);

    Page<InventoryReservation> findByCompanyIdOrderByCreatedAtDescIdDesc(UUID companyId, Pageable pageable);

    Page<InventoryReservation> findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(UUID companyId, String status, Pageable pageable);

    @Query("SELECT r FROM InventoryReservation r WHERE r.status = 'ACTIVE' AND r.expiresAt < CURRENT_TIMESTAMP")
    List<InventoryReservation> findExpiredActive();
}
