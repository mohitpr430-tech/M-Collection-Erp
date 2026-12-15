package com.mcollection.erp.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> {

    Optional<Company> findByCodeIgnoreCase(String code);

    default Company requirePrimary() {
        // Phase 1: single legal entity. First company seeded by migrations.
        return findAll().stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("No company configured"));
    }
}
