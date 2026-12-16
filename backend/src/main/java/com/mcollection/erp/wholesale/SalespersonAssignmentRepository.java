package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SalespersonAssignmentRepository extends JpaRepository<SalespersonAssignment, UUID> {
    List<SalespersonAssignment> findByCustomerIdOrderByAssignedFromDesc(UUID customerId);
    List<SalespersonAssignment> findByCustomerIdAndAssignedToIsNull(UUID customerId);
}