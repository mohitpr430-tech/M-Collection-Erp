package com.mcollection.erp.catalog.brand;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BrandRepository extends JpaRepository<Brand, UUID> {

    List<Brand> findByCompanyIdOrderByNameAsc(UUID companyId);

    @Query("SELECT b FROM Brand b WHERE b.companyId = :companyId AND lower(b.name) = :name")
    Optional<Brand> findByCompanyIdAndLowerName(@Param("companyId") UUID companyId, @Param("name") String name);

    @Query("SELECT COUNT(b) > 0 FROM Brand b WHERE b.companyId = :companyId AND lower(b.name) = :name")
    boolean existsByCompanyIdAndLowerName(@Param("companyId") UUID companyId, @Param("name") String name);
}
