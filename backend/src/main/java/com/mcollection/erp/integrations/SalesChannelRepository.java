package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SalesChannelRepository extends JpaRepository<SalesChannel, UUID> {

    @Query("""
            SELECT c FROM SalesChannel c
            WHERE c.companyId = :companyId
              AND (:status IS NULL OR c.connectionStatus = :status)
              AND (:q IS NULL OR lower(c.name) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(c.code) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY c.createdAt DESC
            """)
    Page<SalesChannel> search(@Param("companyId") UUID companyId, @Param("status") String status,
                              @Param("q") String q, Pageable pageable);

    Optional<SalesChannel> findByIdAndCompanyId(UUID id, UUID companyId);
    Optional<SalesChannel> findByCompanyIdAndCodeIgnoreCase(UUID companyId, String code);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM SalesChannel c WHERE c.id = :id")
    Optional<SalesChannel> lockById(@Param("id") UUID id);

    List<SalesChannel> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);
}