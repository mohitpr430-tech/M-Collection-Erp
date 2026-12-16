package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    @Query("""
            SELECT c FROM Customer c
            WHERE c.companyId = :companyId
              AND (:status IS NULL OR c.status = :status)
              AND (:categoryId IS NULL OR c.categoryId = :categoryId)
              AND (:salespersonId IS NULL OR c.salespersonId = :salespersonId)
              AND (:q IS NULL OR lower(c.businessName) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(c.code) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR c.mobile LIKE concat('%', cast(:q as string), '%'))
            ORDER BY c.businessName
            """)
    Page<Customer> search(@Param("companyId") UUID companyId, @Param("status") String status,
                          @Param("categoryId") UUID categoryId, @Param("salespersonId") UUID salespersonId,
                          @Param("q") String q, Pageable pageable);

    Optional<Customer> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Customer c WHERE c.id = :id")
    Optional<Customer> lockById(@Param("id") UUID id);

    List<Customer> findByCompanyIdAndSalespersonId(UUID companyId, UUID salespersonId);
}
