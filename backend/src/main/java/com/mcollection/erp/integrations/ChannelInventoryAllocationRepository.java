package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelInventoryAllocationRepository extends JpaRepository<ChannelInventoryAllocation, UUID> {
    List<ChannelInventoryAllocation> findByChannelId(UUID channelId);
    List<ChannelInventoryAllocation> findByVariantIdAndChannelIdNot(UUID variantId, UUID excludedChannelId);
    List<ChannelInventoryAllocation> findByVariantId(UUID variantId);
    Optional<ChannelInventoryAllocation> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM ChannelInventoryAllocation a WHERE a.variantId = :variantId")
    List<ChannelInventoryAllocation> lockByVariant(@Param("variantId") UUID variantId);
}