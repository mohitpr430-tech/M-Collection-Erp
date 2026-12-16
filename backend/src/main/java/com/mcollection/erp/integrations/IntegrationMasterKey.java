package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "integration_master_keys")
public class IntegrationMasterKey extends BaseEntity {

    @Column(name = "key_version", nullable = false)
    private Integer keyVersion;

    @Column(name = "key_base64", nullable = false, length = 64)
    private String keyBase64;

    public Integer getKeyVersion() { return keyVersion; }
    public void setKeyVersion(Integer v) { this.keyVersion = v; }

    public String getKeyBase64() { return keyBase64; }
    public void setKeyBase64(String v) { this.keyBase64 = v; }
}
