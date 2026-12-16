package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CustomerCreditApprovalRepository extends JpaRepository<CustomerCreditApproval, UUID> {
    List<CustomerCreditApproval> findByCustomerIdOrderByApprovedAtDesc(UUID customerId);
}