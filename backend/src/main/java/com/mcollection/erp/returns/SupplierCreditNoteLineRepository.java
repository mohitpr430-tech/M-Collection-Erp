package com.mcollection.erp.returns;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupplierCreditNoteLineRepository extends JpaRepository<SupplierCreditNoteLine, UUID> {
    List<SupplierCreditNoteLine> findByCreditNoteIdOrderByCreatedAtAsc(UUID creditNoteId);
}
