package com.mcollection.erp.catalog.attribute;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttributeDefinitionRepository extends JpaRepository<AttributeDefinition, UUID> {

    List<AttributeDefinition> findByCompanyIdOrderByLevelAscCodeAsc(UUID companyId);

    Optional<AttributeDefinition> findByCompanyIdAndCodeIgnoreCase(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeIgnoreCase(UUID companyId, String code);
}
