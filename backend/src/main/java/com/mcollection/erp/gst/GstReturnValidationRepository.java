package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstReturnValidationRepository extends JpaRepository<GstReturnValidation, UUID> {
    java.util.List<GstReturnValidation> findByPeriodIdOrderByCreatedAtDesc(UUID periodId);

    List<GstReturnValidation> findByPeriodIdAndResolvedFalse(UUID periodId);
}
