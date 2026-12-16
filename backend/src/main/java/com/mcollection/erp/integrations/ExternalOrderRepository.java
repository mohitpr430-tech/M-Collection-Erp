package com.mcollection.erp.integrations;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ExternalOrderRepository extends JpaRepository<ExternalOrder, UUID> {

    boolean existsByChannelIdAndExternalOrderIdIgnoreCase(UUID channelId, String externalOrderId);
    Optional<ExternalOrder> findByChannelIdAndExternalOrderIdIgnoreCase(UUID channelId, String externalOrderId);
    Optional<ExternalOrder> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM ExternalOrder o WHERE o.id = :id")
    Optional<ExternalOrder> lockById(@Param("id") UUID id);

    @Query("""
            SELECT o FROM ExternalOrder o
            WHERE o.companyId = :companyId
              AND (:status IS NULL OR o.status = :status)
              AND (:channelId IS NULL OR o.channelId = :channelId)
              AND (:review IS NULL OR o.reviewStatus = :review)
              AND (:q IS NULL OR lower(o.externalOrderNo) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(o.externalOrderId) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(o.customerName) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY o.importedAt DESC
            """)
    Page<ExternalOrder> search(@Param("companyId") UUID companyId, @Param("status") String status,
                               @Param("channelId") UUID channelId, @Param("review") String review,
                               @Param("q") String q, Pageable pageable);
}