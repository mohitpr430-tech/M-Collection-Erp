package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Variant mapping: every external SKU binds to the exact ERP variant. */
@Service
public class MappingService {

    private final ChannelVariantMappingRepository mappings;
    private final ChannelService channels;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public MappingService(ChannelVariantMappingRepository mappings, ChannelService channels,
                          PosQueryService posQueries, CompanyRepository companies,
                          AuditService audit, JdbcTemplate jdbc) {
        this.mappings = mappings;
        this.channels = channels;
        this.posQueries = posQueries;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Transactional
    public IntegrationsDtos.MappingView upsert(UUID channelId, IntegrationsDtos.MappingUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_PRODUCT_MAP);
        SalesChannel channel = channels.require(channelId);
        if (req.externalSku() == null || req.externalSku().isBlank()) {
            throw new ApiExceptions.ValidationException("externalSku is required");
        }
        if (req.variantId() == null) {
            throw new ApiExceptions.ValidationException("variantId is required — map to the exact ERP variant");
        }
        Map<String, Object> head;
        try {
            head = posQueries.variantHead(req.variantId());
        } catch (Exception unknownVariant) {
            throw new ApiExceptions.ValidationException("ERP variant not found for this mapping");
        }
        ChannelVariantMapping m = mappings
                .findByChannelIdAndExternalSkuIgnoreCase(channel.getId(), req.externalSku().trim())
                .orElseGet(ChannelVariantMapping::new);
        boolean isNew = m.getId() == null;
        m.setCompanyId(channel.getCompanyId());
        m.setChannelId(channel.getId());
        m.setExternalSku(req.externalSku().trim());
        m.setExternalProductId(req.externalProductId());
        m.setExternalVariantId(req.externalVariantId());
        m.setVariantId(req.variantId());
        m.setStatus(req.status() == null ? "MAPPED" : req.status());
        m.setLastValidatedAt(java.time.OffsetDateTime.now());
        if (isNew) m.setCreatedBy(SecurityUtils.requireUser().userId());
        m = mappings.save(m);
        audit.record(isNew ? "VARIANT_MAPPING_CREATED" : "VARIANT_MAPPING_UPDATED",
                "CHANNEL_VARIANT_MAPPING", m.getId(),
                Map.of("channel", channel.getCode(), "externalSku", m.getExternalSku(),
                        "erpSku", String.valueOf(head.get("sku"))));
        return view(m.getId());
    }

    public IntegrationsDtos.MappingView view(UUID id) {
        ChannelVariantMapping m = mappings.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Mapping not found"));
        return view(m);
    }

    private IntegrationsDtos.MappingView view(ChannelVariantMapping m) {
        Map<String, Object> head = posQueries.variantHead(m.getVariantId());
        return new IntegrationsDtos.MappingView(m.getId(), m.getChannelId(), m.getExternalSku(),
                m.getExternalProductId(), m.getExternalVariantId(), m.getVariantId(),
                (String) head.get("sku"), (String) head.get("product_name"),
                (String) head.get("size_value"), (String) head.get("color_name"),
                m.getStatus(), m.getLastValidatedAt() == null ? null : m.getLastValidatedAt().toString());
    }

    public List<IntegrationsDtos.MappingView> listFor(UUID channelId) {
        List<IntegrationsDtos.MappingView> out = new ArrayList<>();
        for (ChannelVariantMapping m : mappings.findByChannelIdOrderByCreatedAtDesc(channelId)) {
            out.add(view(m));
        }
        return out;
    }

    /** Resolve an external SKU to the ERP variant for a channel; honest UNMAPPED result. */
    @Transactional(readOnly = true)
    public MappedVariant resolve(UUID channelId, String externalSku) {
        if (externalSku == null || externalSku.isBlank()) {
            return new MappedVariant(null, null);
        }
        var m = mappings.findByChannelIdAndExternalSkuIgnoreCase(channelId, externalSku.trim())
                .filter(x -> "MAPPED".equals(x.getStatus()));
        if (m.isEmpty()) {
            return new MappedVariant(null, null);
        }
        return new MappedVariant(m.get().getVariantId(), m.get().getId());
    }

    public record MappedVariant(UUID variantId, UUID mappingId) {}

    /** Unmapped SKUs seen in webhook payloads / failed imports (real records). */
    public List<IntegrationsDtos.UnmappedSkuRow> unmappedSkus() {
        UUID companyId = companies.requirePrimary().getId();
        List<IntegrationsDtos.UnmappedSkuRow> out = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT i.external_sku, c.code AS channel_code, o.external_order_no,
                       o.imported_at::text AS first_seen, 'EXTERNAL_ORDER' AS source,
                       COALESCE(i.product_name, '') AS description
                FROM external_order_items i
                JOIN external_orders o ON o.id = i.order_id
                JOIN sales_channels c ON c.id = o.channel_id
                WHERE i.company_id = ?::uuid AND i.mapping_status = 'UNMAPPED'
                ORDER BY o.imported_at DESC LIMIT 200
                """, companyId)) {
            out.add(new IntegrationsDtos.UnmappedSkuRow(
                    (String) row.get("external_sku"), (String) row.get("channel_code"),
                    (String) row.get("source"), (String) row.get("first_seen"),
                    (String) row.get("description")));
        }
        return out;
    }
}
