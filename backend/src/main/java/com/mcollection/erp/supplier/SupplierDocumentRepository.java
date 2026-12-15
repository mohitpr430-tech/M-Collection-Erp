package com.mcollection.erp.supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupplierDocumentRepository extends JpaRepository<SupplierDocument, UUID> {
    List<SupplierDocument> findBySupplierIdOrderByCreatedAtAsc(UUID supplierId);
}
