package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface IntegrationErrorLogRepository extends JpaRepository<IntegrationErrorLog, UUID> {

    @Query("""
            SELECT e FROM IntegrationErrorLog e
            WHERE e.companyId = :companyId
              AND (:resolution IS NULL OR e.resolutionStatus = :resolution)
              AND (:category IS NULL OR e.category = :category)
              AND (:channelId IS NULL OR e.channelId = :channelId)
            ORDER BY e.createdAt DESC
            """)
    Page<IntegrationErrorLog> search(@Param("companyId") UUID companyId, @Param("resolution") String resolution,
                                     @Param("category") String category, @Param("channelId") UUID channelId,
                                     Pageable pageable);
}