package com.mcollection.erp.purchase;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, UUID> {

    List<PurchaseOrderLine> findByPoIdOrderByLineNoAsc(UUID poId);

    Optional<PurchaseOrderLine> findByIdAndPoId(UUID id, UUID poId);

    boolean existsByPoIdAndVariantId(UUID poId, UUID variantId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT l FROM PurchaseOrderLine l WHERE l.id = :id")
    Optional<PurchaseOrderLine> lockById(@org.springframework.data.repository.query.Param("id") UUID id);
}
