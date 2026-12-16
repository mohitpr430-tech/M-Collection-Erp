package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WholesaleCreditNoteRepository extends JpaRepository<WholesaleCreditNote, UUID> {
    Optional<WholesaleCreditNote> findByIdAndCompanyId(UUID id, UUID companyId);
    List<WholesaleCreditNote> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);
    Optional<WholesaleCreditNote> findByReturnIdAndStatusNot(UUID returnId, String status);
}