package com.mcollection.erp.shared.domain;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

import java.time.OffsetDateTime;

/**
 * Base for user-editable aggregates: optimistic-lock version + update timestamp.
 * Concurrent edits produce a 409 CONCURRENT_MODIFICATION instead of lost updates.
 */
@MappedSuperclass
public abstract class VersionedEntity extends BaseEntity {

    @Version
    private long version;

    private OffsetDateTime updatedAt = OffsetDateTime.now();

    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
