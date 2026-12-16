package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstRegistrationRepository extends JpaRepository<GstRegistration, UUID> {
    List<GstRegistration> findByCompanyIdOrderByCreatedAtAsc(UUID companyId);
    Optional<GstRegistration> findByIdAndCompanyId(UUID id, UUID companyId);
}
