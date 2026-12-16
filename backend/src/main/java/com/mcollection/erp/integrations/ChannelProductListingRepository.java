package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelProductListingRepository extends JpaRepository<ChannelProductListing, UUID> {
    List<ChannelProductListing> findByChannelIdOrderByUpdatedAtDesc(UUID channelId);
    Optional<ChannelProductListing> findByChannelIdAndVariantId(UUID channelId, UUID variantId);
    List<ChannelProductListing> findByChannelIdAndStatus(UUID channelId, String status);
}