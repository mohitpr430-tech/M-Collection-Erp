package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChannelCredentialRepository extends JpaRepository<ChannelCredential, UUID> {
    List<ChannelCredential> findByChannelIdOrderByCreatedAtDesc(UUID channelId);
    List<ChannelCredential> findByChannelIdAndKind(UUID channelId, String kind);
}