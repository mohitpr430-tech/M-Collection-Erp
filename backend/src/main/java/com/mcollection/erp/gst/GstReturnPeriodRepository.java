package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstReturnPeriodRepository extends JpaRepository<GstReturnPeriod, UUID> {
    List<GstReturnPeriod> findByCompanyIdOrderByPeriodDesc(UUID companyId);
    Optional<GstReturnPeriod> findByCompanyIdAndReturnTypeAndPeriod(UUID companyId, String returnType, String period);
    Optional<GstReturnPeriod> findByIdAndCompanyId(UUID id, UUID companyId);
}
