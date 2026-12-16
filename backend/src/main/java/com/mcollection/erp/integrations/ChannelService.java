package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Channel management: CRUD, write-only credentials, honest connection tests.
 * Secrets are accepted, encrypted, stored — and never returned or logged.
 */
@Service
public class ChannelService {

    private final SalesChannelRepository channels;
    private final ChannelCredentialRepository credentials;
    private final CredentialsVault vault;
    private final Map<String, ChannelConnector> connectors;
    private final CompanyRepository companies;
    private final AuditService audit;

    public ChannelService(SalesChannelRepository channels, ChannelCredentialRepository credentials,
                          CredentialsVault vault, List<ChannelConnector> connectorList,
                          CompanyRepository companies, AuditService audit) {
        this.channels = channels;
        this.credentials = credentials;
        this.vault = vault;
        this.connectors = connectorList.stream()
                .collect(java.util.stream.Collectors.toMap(ChannelConnector::channelType, c -> c));
        this.companies = companies;
        this.audit = audit;
    }

    public ChannelConnector connectorFor(SalesChannel channel) {
        ChannelConnector connector = connectors.get(channel.getChannelType());
        if (connector == null) {
            throw new ApiExceptions.ValidationException(
                    "No connector registered for channel type " + channel.getChannelType());
        }
        return connector;
    }

    /** Primary credential for the channel's auth method (HMAC secret / API key). */
    public String primarySecret(SalesChannel channel) {
        String kind = "HMAC_WEBHOOK".equals(channel.getAuthMethod()) ? "HMAC_SECRET" : "API_KEY";
        List<ChannelCredential> rows = credentials.findByChannelIdAndKind(channel.getId(), kind);
        if (rows.isEmpty()) {
            rows = credentials.findByChannelIdOrderByCreatedAtDesc(channel.getId());
        }
        if (rows.isEmpty()) {
            throw new ApiExceptions.ValidationException("Channel has no stored credentials");
        }
        return vault.decrypt(rows.get(0).getCiphertext());
    }

    public boolean hasCredentials(UUID channelId) {
        return !credentials.findByChannelIdOrderByCreatedAtDesc(channelId).isEmpty();
    }

    // ----------------------------------------------------------------- CRUD

    @Transactional
    public IntegrationsDtos.ChannelView create(IntegrationsDtos.ChannelUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_CHANNEL_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Channel code and name are required");
        }
        if (!List.of("WEBSITE", "SHOPIFY", "WOOCOMMERCE", "AMAZON", "FLIPKART", "MEESHO", "OTHER")
                .contains(req.channelType())) {
            throw new ApiExceptions.ValidationException("Invalid channel type");
        }
        if (channels.findByCompanyIdAndCodeIgnoreCase(companyId, req.code().trim()).isPresent()) {
            throw new ApiExceptions.ConflictException("Channel code already exists");
        }
        SalesChannel c = new SalesChannel();
        c.setCompanyId(companyId);
        c.setCode(req.code().trim().toUpperCase());
        c.setName(req.name().trim());
        c.setChannelType(req.channelType());
        c.setBaseUrl(req.baseUrl());
        c.setExternalStoreId(req.externalStoreId());
        c.setAuthMethod(req.authMethod() == null ? "HMAC_WEBHOOK" : req.authMethod());
        c.setConnectionStatus("NOT_CONNECTED");
        c.setSyncConfig(json(req.syncConfig()));
        c.setNotes(req.notes());
        c.setCreatedBy(SecurityUtils.requireUser().userId());
        c = channels.save(c);
        audit.record("CHANNEL_CREATED", "SALES_CHANNEL", c.getId(),
                Map.of("code", c.getCode(), "type", c.getChannelType()));
        return view(c.getId());
    }

    @Transactional
    public IntegrationsDtos.ChannelView update(UUID id, IntegrationsDtos.ChannelUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_CHANNEL_EDIT);
        SalesChannel c = require(id);
        Map<String, Object> before = Map.of("name", c.getName(), "baseUrl",
                String.valueOf(c.getBaseUrl()), "status", c.getConnectionStatus());
        if (req.name() != null && !req.name().isBlank()) c.setName(req.name().trim());
        if (req.baseUrl() != null) c.setBaseUrl(req.baseUrl());
        if (req.externalStoreId() != null) c.setExternalStoreId(req.externalStoreId());
        if (req.syncConfig() != null) c.setSyncConfig(json(req.syncConfig()));
        if (req.notes() != null) c.setNotes(req.notes());
        if (req.status() != null) {
            SecurityUtils.requirePermission(Permissions.INTEGRATION_CHANNEL_DISCONNECT);
            if (!List.of("NOT_CONNECTED", "CONNECTED", "AUTHENTICATION_FAILED", "CONFIGURATION_REQUIRED",
                    "SYNC_PAUSED", "ERROR", "DISABLED").contains(req.status())) {
                throw new ApiExceptions.ValidationException("Invalid channel status");
            }
            c.setConnectionStatus(req.status());
        }
        c.setUpdatedBy(SecurityUtils.requireUser().userId());
        c = channels.save(c);
        audit.record("CHANNEL_UPDATED", "SALES_CHANNEL", id,
                Map.of("before", before, "after", Map.of("name", c.getName(),
                        "baseUrl", String.valueOf(c.getBaseUrl()), "status", c.getConnectionStatus())));
        return view(id);
    }

    /** Write-only credential set: encrypts, stores, audits WITHOUT the secret. */
    @Transactional
    public void setCredential(UUID channelId, IntegrationsDtos.CredentialSetRequest req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_CREDENTIAL_MANAGE);
        SalesChannel c = require(channelId);
        if (!List.of("API_KEY", "API_SECRET", "HMAC_SECRET", "ACCESS_TOKEN").contains(req.kind())) {
            throw new ApiExceptions.ValidationException("Invalid credential kind");
        }
        if (req.secret() == null || req.secret().isBlank()) {
            throw new ApiExceptions.ValidationException("Secret value is required");
        }
        ChannelCredential row = new ChannelCredential();
        row.setChannelId(c.getId());
        row.setKind(req.kind());
        row.setCiphertext(vault.encrypt(req.secret()));
        row.setKeyVersion(vault.currentKeyVersion());
        row.setMaskedPreview(vault.mask(req.secret()));
        row.setCreatedBy(SecurityUtils.requireUser().userId());
        credentials.save(row);
        audit.record("CHANNEL_CREDENTIAL_SET", "SALES_CHANNEL", channelId,
                Map.of("kind", req.kind(), "preview", row.getMaskedPreview(),
                        "keyVersion", row.getKeyVersion()));
    }

    /** Run the connector's honest connection test and record the outcome. */
    @Transactional
    public IntegrationsDtos.ConnectionTestView testConnection(UUID channelId) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_CHANNEL_CONNECT);
        SalesChannel c = channels.lockById(channelId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Channel not found"));
        if (!c.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Channel not found");
        }
        ChannelConnector connector = connectorFor(c);
        String result;
        try {
            if (!hasCredentials(c.getId())) {
                result = "FAILED: no credentials stored for this channel";
            } else {
                var r = connector.testConnection(c, primarySecret(c));
                result = r.status() + ": " + r.message();
            }
        } catch (Exception e) {
            result = "FAILED: " + e.getMessage();
        }
        String status = result.startsWith("SUCCESS") ? "CONNECTED" : "AUTHENTICATION_FAILED";
        if (status.equals("CONNECTED")) {
            c.setConnectionStatus("CONNECTED");
            c.setLastSyncOkAt(java.time.OffsetDateTime.now());
        } else {
            c.setConnectionStatus("AUTHENTICATION_FAILED");
            c.setLastSyncFailAt(java.time.OffsetDateTime.now());
        }
        channels.save(c);
        audit.record("CHANNEL_CONNECTION_TEST", "SALES_CHANNEL", channelId,
                Map.of("result", result, "connector", connector.channelType()));
        return new IntegrationsDtos.ConnectionTestView(
                status, result, connector.channelType(), Map.of());
    }

    @Transactional
    public IntegrationsDtos.ChannelView disconnect(UUID id) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_CHANNEL_DISCONNECT);
        SalesChannel c = require(id);
        c.setConnectionStatus("NOT_CONNECTED");
        c.setUpdatedBy(SecurityUtils.requireUser().userId());
        channels.save(c);
        audit.record("CHANNEL_DISCONNECTED", "SALES_CHANNEL", id, Map.of());
        return view(id);
    }

    // ---------------------------------------------------------------- reads

    public SalesChannel require(UUID id) {
        return channels.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Channel not found"));
    }

    public SalesChannel requireByCode(String code) {
        return channels.findByCompanyIdAndCodeIgnoreCase(companies.requirePrimary().getId(), code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Channel not found: " + code));
    }

    public Page<SalesChannel> search(String status, String q, int page, int size) {
        return channels.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status,
                q == null || q.isBlank() ? null : q, PageRequest.of(page, Math.min(size, 100)));
    }

    public IntegrationsDtos.ChannelView view(UUID id) {
        SalesChannel c = require(id);
        return view(c);
    }

    public IntegrationsDtos.ChannelView view(SalesChannel c) {
        return new IntegrationsDtos.ChannelView(c.getId(), c.getCode(), c.getName(), c.getChannelType(),
                c.getBaseUrl(), c.getExternalStoreId(), c.getAuthMethod(), c.getConnectionStatus(),
                c.getSyncConfig() == null ? Map.of() : parseJson(c.getSyncConfig()),
                c.getLastSyncOkAt() == null ? null : c.getLastSyncOkAt().toString(),
                c.getLastSyncFailAt() == null ? null : c.getLastSyncFailAt().toString(),
                c.getNotes(), c.getVersion());
    }

    private String json(Map<String, Object> map) {
        try {
            return new tools.jackson.databind.ObjectMapper().writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String json) {
        try {
            return new tools.jackson.databind.ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return new HashMap<>();
        }
    }
}
