package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

    boolean existsByChannelIdAndEventId(UUID channelId, String eventId);

    Optional<WebhookEvent> findByChannelIdAndEventId(UUID channelId, String eventId);

    @Query("""
            SELECT e FROM WebhookEvent e
            WHERE e.companyId = :companyId
              AND (:channelId IS NULL OR e.channelId = :channelId)
              AND (:status IS NULL OR e.status = :status)
            ORDER BY e.receivedAt DESC
            """)
    Page<WebhookEvent> search(@Param("companyId") UUID companyId, @Param("channelId") UUID channelId,
                              @Param("status") String status, Pageable pageable);
}