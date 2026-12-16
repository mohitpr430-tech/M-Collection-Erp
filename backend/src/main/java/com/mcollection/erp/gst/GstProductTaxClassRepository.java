package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstProductTaxClassRepository extends JpaRepository<GstProductTaxClass, UUID> {
    List<GstProductTaxClass> findByCompanyIdAndProductIdOrderByEffectiveFromDesc(UUID companyId, UUID productId);
}
