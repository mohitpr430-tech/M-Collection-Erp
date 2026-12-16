package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CustomerPaymentAllocationRepository extends JpaRepository<CustomerPaymentAllocation, UUID> {
    List<CustomerPaymentAllocation> findByReceiptIdOrderByAllocatedAtAsc(UUID receiptId);
    List<CustomerPaymentAllocation> findByInvoiceIdOrderByAllocatedAtAsc(UUID invoiceId);
}