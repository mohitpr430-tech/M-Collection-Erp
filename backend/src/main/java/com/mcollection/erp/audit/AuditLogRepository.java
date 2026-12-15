package com.mcollection.erp.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    // cast(:x as …) forces proper JDBC typing of nullable params on PostgreSQL
    @Query("""
            SELECT a FROM AuditLog a
            WHERE (cast(:entityType as string) IS NULL OR a.entityType = :entityType)
              AND (cast(:entityId as string) IS NULL OR a.entityId = :entityId)
              AND (cast(:action as string) IS NULL OR a.action = :action)
              AND (cast(:actor as string) IS NULL OR lower(a.actorUsername) = lower(cast(:actor as string)))
              AND (cast(:from as Instant) IS NULL OR a.createdAt >= :from)
              AND (cast(:to as Instant) IS NULL OR a.createdAt <= :to)
            ORDER BY a.createdAt DESC
            """)
    Page<AuditLog> search(@Param("entityType") String entityType,
                          @Param("entityId") String entityId,
                          @Param("action") String action,
                          @Param("actor") String actor,
                          @Param("from") OffsetDateTime from,
                          @Param("to") OffsetDateTime to,
                          Pageable pageable);
}
