package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelSyncJobRepository extends JpaRepository<ChannelSyncJob, UUID> {

    @Query("""
            SELECT j FROM ChannelSyncJob j
            WHERE j.companyId = :companyId
              AND (:status IS NULL OR j.status = :status)
              AND (:jobType IS NULL OR j.jobType = :jobType)
              AND (:channelId IS NULL OR j.channelId = :channelId)
            ORDER BY j.updatedAt DESC
            """)
    Page<ChannelSyncJob> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                @Param("jobType") String jobType, @Param("channelId") UUID channelId,
                                Pageable pageable);

    /** Due-job claim: SKIP LOCKED so overlapping scheduler ticks never double-run. */
    @Query(value = """
            SELECT * FROM channel_sync_jobs
            WHERE status = 'PENDING' AND next_run_at <= now()
            ORDER BY next_run_at
            FOR UPDATE SKIP LOCKED LIMIT 1
            """, nativeQuery = true)
    Optional<ChannelSyncJob> claimDueJob();

    List<ChannelSyncJob> findByCompanyIdAndStatus(UUID companyId, String status);
}