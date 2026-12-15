package com.mcollection.erp.product.barcode;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BarcodeLookupTokenRepository extends JpaRepository<BarcodeLookupToken, UUID> {

    Optional<BarcodeLookupToken> findByTokenHashAndStatus(String tokenHash, String status);

    @Query("SELECT t FROM BarcodeLookupToken t WHERE t.barcodeId = :barcodeId AND t.status = 'ACTIVE' ORDER BY t.createdAt DESC")
    List<BarcodeLookupToken> findActiveByBarcode(UUID barcodeId);
}
