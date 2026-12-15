package com.mcollection.erp.supplier;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SupplierRepository extends JpaRepository<Supplier, UUID> {

    Optional<Supplier> findByIdAndCompanyId(UUID id, UUID companyId);

    @Query("SELECT COUNT(s) > 0 FROM Supplier s WHERE s.companyId = :companyId AND upper(s.code) = upper(:code)")
    boolean existsByCode(@Param("companyId") UUID companyId, @Param("code") String code);

    @Query("SELECT COUNT(s) > 0 FROM Supplier s WHERE s.companyId = :companyId AND lower(s.name) = lower(:name)")
    boolean existsByName(@Param("companyId") UUID companyId, @Param("name") String name);

    @Query("""
            SELECT s FROM Supplier s
            WHERE s.companyId = :companyId
              AND (:q IS NULL OR lower(s.name) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(s.code) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(coalesce(s.contactPerson, '')) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(coalesce(s.city, '')) LIKE lower(concat('%', cast(:q as string), '%')))
              AND (:type IS NULL OR s.supplierType = :type)
              AND (:origin IS NULL OR s.origin = :origin)
              AND (:status IS NULL OR s.status = :status)
              AND (:country IS NULL OR s.country = :country)
            ORDER BY s.name
            """)
    Page<Supplier> search(@Param("companyId") UUID companyId, @Param("q") String q,
                          @Param("type") String type, @Param("origin") String origin,
                          @Param("status") String status, @Param("country") String country,
                          Pageable pageable);
}
