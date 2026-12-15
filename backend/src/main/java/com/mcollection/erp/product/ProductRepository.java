package com.mcollection.erp.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    @Query("SELECT COUNT(p) > 0 FROM Product p WHERE p.companyId = :companyId AND lower(p.code) = lower(:code)")
    boolean existsByCompanyIdAndLowerCode(@Param("companyId") UUID companyId, @Param("code") String code);

    @Query("SELECT p FROM Product p WHERE p.companyId = :companyId AND lower(p.code) = lower(:code)")
    Optional<Product> findByCompanyIdAndLowerCode(@Param("companyId") UUID companyId, @Param("code") String code);

    long countByCategoryId(UUID categoryId);

    java.util.List<Product> findByCompanyId(UUID companyId);
}
