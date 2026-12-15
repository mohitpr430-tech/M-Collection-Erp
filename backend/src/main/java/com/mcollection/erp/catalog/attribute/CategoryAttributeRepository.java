package com.mcollection.erp.catalog.attribute;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryAttributeRepository extends JpaRepository<CategoryAttribute, UUID> {

    List<CategoryAttribute> findByCategoryIdOrderBySortOrderAsc(UUID categoryId);

    void deleteByCategoryId(UUID categoryId);
}
