package com.mcollection.erp.landedcost;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LandedCostAllocationRepository extends JpaRepository<LandedCostAllocation, UUID> {
    List<LandedCostAllocation> findByChargeIdOrderByCreatedAtAsc(UUID chargeId);
    boolean existsByChargeId(UUID chargeId);
}
