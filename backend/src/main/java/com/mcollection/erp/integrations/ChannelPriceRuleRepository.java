package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelPriceRuleRepository extends JpaRepository<ChannelPriceRule, UUID> {
    List<ChannelPriceRule> findByChannelIdOrderByEffectiveFromDesc(UUID channelId);
    List<ChannelPriceRule> findByVariantIdAndStatus(UUID variantId, String status);
    Optional<ChannelPriceRule> findByIdAndCompanyId(UUID id, UUID companyId);
}