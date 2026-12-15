package com.mcollection.erp.purchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PurchaseRequisitionLineRepository extends JpaRepository<PurchaseRequisitionLine, UUID> {
    List<PurchaseRequisitionLine> findByRequisitionIdOrderByCreatedAtAsc(UUID requisitionId);
    void deleteByRequisitionId(UUID requisitionId);
}
