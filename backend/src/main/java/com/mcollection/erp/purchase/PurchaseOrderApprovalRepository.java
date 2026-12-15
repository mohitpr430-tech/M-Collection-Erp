package com.mcollection.erp.purchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PurchaseOrderApprovalRepository extends JpaRepository<PurchaseOrderApproval, UUID> {
    List<PurchaseOrderApproval> findByPoIdOrderByActedAtAsc(UUID poId);
}
