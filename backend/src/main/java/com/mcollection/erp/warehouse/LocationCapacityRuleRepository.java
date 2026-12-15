package com.mcollection.erp.warehouse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface LocationCapacityRuleRepository extends JpaRepository<LocationCapacityRule, UUID> {

    @Query("SELECT r FROM LocationCapacityRule r WHERE r.location.id = :locationId")
    List<LocationCapacityRule> findByLocation(UUID locationId);
}
