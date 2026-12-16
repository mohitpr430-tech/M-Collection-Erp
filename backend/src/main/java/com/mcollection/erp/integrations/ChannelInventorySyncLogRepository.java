package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ChannelInventorySyncLogRepository extends JpaRepository<ChannelInventorySyncLog, UUID> {
    Page<ChannelInventorySyncLog> findByCompanyIdOrderBySyncedAtDesc(UUID companyId, Pageable pageable);
    Page<ChannelInventorySyncLog> findByChannelIdOrderBySyncedAtDesc(UUID channelId, Pageable pageable);

    @Query("""
            SELECT l FROM ChannelInventorySyncLog l
            WHERE l.companyId = :companyId AND (:channelId IS NULL OR l.channelId = :channelId)
              AND (:result IS NULL OR l.result = :result)
            ORDER BY l.syncedAt DESC
            """)
    Page<ChannelInventorySyncLog> search(@Param("companyId") UUID companyId,
                                         @Param("channelId") UUID channelId,
                                         @Param("result") String result, Pageable pageable);
}