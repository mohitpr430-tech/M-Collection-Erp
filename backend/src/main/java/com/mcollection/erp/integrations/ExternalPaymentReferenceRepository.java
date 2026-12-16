package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExternalPaymentReferenceRepository extends JpaRepository<ExternalPaymentReference, UUID> {
    List<ExternalPaymentReference> findByOrderIdOrderByRecordedAtAsc(UUID orderId);
    boolean existsByOrderIdAndExternalTxnIdAndExternalStatus(UUID orderId, String externalTxnId, String externalStatus);
}