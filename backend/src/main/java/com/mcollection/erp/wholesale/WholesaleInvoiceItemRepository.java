package com.mcollection.erp.wholesale;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WholesaleInvoiceItemRepository extends JpaRepository<WholesaleInvoiceItem, UUID> {
    List<WholesaleInvoiceItem> findByInvoiceIdOrderByLineNoAsc(UUID invoiceId);
}