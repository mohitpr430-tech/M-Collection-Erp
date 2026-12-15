package com.mcollection.erp.pos;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosCartRepository extends JpaRepository<PosCart, UUID> {

    List<PosCart> findByCompanyIdAndCashierIdAndStatusOrderByUpdatedAtDesc(UUID companyId, UUID cashierId, String status);

    Optional<PosCart> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PosCart c WHERE c.id = :id")
    Optional<PosCart> lockById(@Param("id") UUID id);
}
