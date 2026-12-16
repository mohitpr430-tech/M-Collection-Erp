package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ChannelReconciliationLogRepository extends JpaRepository<ChannelReconciliationLog, UUID> {
    Page<ChannelReconciliationLog> findByChannelIdOrderByReconciledAtDesc(UUID channelId, Pageable pageable);
    Page<ChannelReconciliationLog> findByCompanyIdOrderByReconciledAtDesc(UUID companyId, Pageable pageable);
}