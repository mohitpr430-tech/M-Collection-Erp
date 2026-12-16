package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesaleQuotationItemRepository extends JpaRepository<WholesaleQuotationItem, UUID> {
    List<WholesaleQuotationItem> findByQuotationIdOrderByLineNoAsc(UUID quotationId);
}