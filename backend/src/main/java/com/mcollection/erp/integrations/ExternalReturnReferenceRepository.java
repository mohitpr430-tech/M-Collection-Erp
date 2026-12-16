package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ExternalReturnReferenceRepository extends JpaRepository<ExternalReturnReference, UUID> {
    Page<ExternalReturnReference> findByCompanyIdOrderByRecordedAtDesc(UUID companyId, Pageable pageable);
    Page<ExternalReturnReference> findByChannelIdOrderByRecordedAtDesc(UUID channelId, Pageable pageable);
    boolean existsByChannelIdAndExternalReturnId(UUID channelId, String externalReturnId);
}