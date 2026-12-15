package com.mcollection.erp.catalog.attribute;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttributeOptionRepository extends JpaRepository<AttributeOption, UUID> {

    List<AttributeOption> findByAttributeIdOrderBySortOrderAscValueAsc(UUID attributeId);

    @Query("SELECT o FROM AttributeOption o WHERE o.attributeId = :attributeId AND lower(o.value) = :value")
    Optional<AttributeOption> findByAttributeIdAndLowerValue(@Param("attributeId") UUID attributeId, @Param("value") String value);
}
