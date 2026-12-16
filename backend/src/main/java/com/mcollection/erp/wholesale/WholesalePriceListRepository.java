package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WholesalePriceListRepository extends JpaRepository<WholesalePriceList, UUID> {
    Optional<WholesalePriceList> findByIdAndCompanyId(UUID id, UUID companyId);
    List<WholesalePriceList> findByCompanyIdOrderByPriorityDescCreatedAtDesc(UUID companyId);
    Optional<WholesalePriceList> findByCompanyIdAndIsDefaultTrueAndStatus(UUID companyId, String status);
}
