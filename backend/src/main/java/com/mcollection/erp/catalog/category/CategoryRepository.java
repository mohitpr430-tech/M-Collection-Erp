package com.mcollection.erp.catalog.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    List<Category> findByCompanyIdOrderByDepthAscSortOrderAscNameAsc(UUID companyId);

    List<Category> findByCompanyIdAndStatusOrderByDepthAscSortOrderAsc(UUID companyId, String status);

    Optional<Category> findByCompanyIdAndCodeIgnoreCase(UUID companyId, String code);

    List<Category> findByParentIdAndStatus(UUID parentId, String status);

    boolean existsByCompanyIdAndCodeIgnoreCase(UUID companyId, String code);

    long countByParentIdAndStatus(UUID parentId, String status);

    @Query("SELECT c FROM Category c WHERE c.path LIKE concat(:prefix, '%') AND c.id <> :id")
    List<Category> findSubtreeExcludingSelf(@org.springframework.data.repository.query.Param("prefix") String prefix,
                                            @org.springframework.data.repository.query.Param("id") UUID id);
}
