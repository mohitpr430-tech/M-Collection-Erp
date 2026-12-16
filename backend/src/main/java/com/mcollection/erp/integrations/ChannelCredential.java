package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_credentials")
public class ChannelCredential extends BaseEntity {

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "kind", length = 30)
    private String kind;

    @Column(name = "ciphertext")
    private byte[] ciphertext;

    @Column(name = "key_version")
    private Integer keyVersion;

    @Column(name = "masked_preview", nullable = false, length = 40)
    private String maskedPreview;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getKind() { return kind; }
    public void setKind(String v) { this.kind = v; }

    public byte[] getCiphertext() { return ciphertext; }
    public void setCiphertext(byte[] v) { this.ciphertext = v; }

    public Integer getKeyVersion() { return keyVersion; }
    public void setKeyVersion(Integer v) { this.keyVersion = v; }

    public String getMaskedPreview() { return maskedPreview; }
    public void setMaskedPreview(String v) { this.maskedPreview = v; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
