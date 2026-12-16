package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerCategoryRepository extends JpaRepository<CustomerCategory, UUID> {
    List<CustomerCategory> findByCompanyIdOrderByNameAsc(UUID companyId);
    Optional<CustomerCategory> findByIdAndCompanyId(UUID id, UUID companyId);
}
