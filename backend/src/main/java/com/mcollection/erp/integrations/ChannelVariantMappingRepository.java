package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelVariantMappingRepository extends JpaRepository<ChannelVariantMapping, UUID> {
    List<ChannelVariantMapping> findByChannelIdOrderByCreatedAtDesc(UUID channelId);
    List<ChannelVariantMapping> findByChannelIdAndStatus(UUID channelId, String status);
    Optional<ChannelVariantMapping> findByChannelIdAndExternalSkuIgnoreCase(UUID channelId, String externalSku);
    List<ChannelVariantMapping> findByVariantId(UUID variantId);
}