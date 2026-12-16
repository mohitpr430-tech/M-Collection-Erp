package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WholesaleSalesOrderRepository extends JpaRepository<WholesaleSalesOrder, UUID> {

    @Query("""
            SELECT o FROM WholesaleSalesOrder o
            WHERE o.companyId = :companyId
              AND (:status IS NULL OR o.status = :status)
              AND (:customerId IS NULL OR o.customerId = :customerId)
              AND (:salespersonId IS NULL OR o.salespersonId = :salespersonId)
            ORDER BY o.createdAt DESC
            """)
    Page<WholesaleSalesOrder> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                     @Param("customerId") UUID customerId,
                                     @Param("salespersonId") UUID salespersonId, Pageable pageable);

    Optional<WholesaleSalesOrder> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM WholesaleSalesOrder o WHERE o.id = :id")
    Optional<WholesaleSalesOrder> lockById(@Param("id") UUID id);
}