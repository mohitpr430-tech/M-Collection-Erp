package com.mcollection.erp.returns;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface PurchaseReturnLineRepository extends JpaRepository<PurchaseReturnLine, UUID> {

    List<PurchaseReturnLine> findByReturnIdOrderByCreatedAtAsc(UUID returnId);

    /** Total returned qty per GRN line (over ALL returns incl. drafts, for eligibility math). */
    @Query("SELECT COALESCE(SUM(l.qty), 0) FROM PurchaseReturnLine l JOIN PurchaseReturn r ON l.returnId = r.id " +
           "WHERE l.grnLineId = :grnLineId AND r.status IN ('DRAFT','APPROVED','POSTED')")
    BigDecimal sumReturnedForGrnLine(@Param("grnLineId") UUID grnLineId);
}
