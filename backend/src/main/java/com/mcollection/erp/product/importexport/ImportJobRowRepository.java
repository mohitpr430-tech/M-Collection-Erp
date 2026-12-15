package com.mcollection.erp.product.importexport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ImportJobRowRepository extends JpaRepository<ImportJobRow, UUID> {

    List<ImportJobRow> findByJobIdOrderByRowNumberAsc(UUID jobId);
}
