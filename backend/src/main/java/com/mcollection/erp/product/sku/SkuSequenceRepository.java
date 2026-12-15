package com.mcollection.erp.product.sku;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface SkuSequenceRepository extends JpaRepository<SkuSequence, String> {

    /** Pessimistic row lock serializes concurrent SKU generation. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SkuSequence s WHERE s.patternKey = :patternKey")
    Optional<SkuSequence> lockByPatternKey(String patternKey);
}
