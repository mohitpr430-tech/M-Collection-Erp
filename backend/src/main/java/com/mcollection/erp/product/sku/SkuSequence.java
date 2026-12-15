package com.mcollection.erp.product.sku;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.OffsetDateTime;

/**
 * Per-pattern monotonic counter. Rows are locked with SELECT ... FOR UPDATE
 * inside the generation transaction, making concurrent SKU generation safe.
 */
@Entity
@Table(name = "sku_sequences")
public class SkuSequence {

    @Id
    @Column(name = "pattern_key", length = 120)
    private String patternKey;

    @Column(name = "next_value", nullable = false)
    private long nextValue = 1;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @Version
    private long version;

    public long consume() {
        long value = nextValue;
        nextValue = nextValue + 1;
        updatedAt = OffsetDateTime.now();
        return value;
    }

    public String getPatternKey() { return patternKey; }
    public void setPatternKey(String patternKey) { this.patternKey = patternKey; }
    public long getNextValue() { return nextValue; }
    public void setNextValue(long nextValue) { this.nextValue = nextValue; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
