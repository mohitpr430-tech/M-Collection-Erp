package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Channel inventory: allocation + availability + synchronization + reconciliation.
 *
 * Channel Available = max(0, Σ physical on_hand − Σ reserved − safety
 *                        − Σ FIXED allocations of OTHER channels)
 * computed per source warehouse from Phase 2 stock_balances (SELLABLE),
 * under variant-row locks so concurrent syncs/orders cannot over-allocate.
 * The ERP master stock is never modified here — channels CONSUME availability.
 */
@Service
public class InventoryAllocationService {

    private final ChannelInventoryAllocationRepository allocations;
    private final ChannelInventorySyncLogRepository syncLogs;
    private final ChannelReconciliationLogRepository reconciliations;
    private final ChannelVariantMappingRepository mappings;
    private final ChannelService channels;
    private final CredentialsVault vault;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public InventoryAllocationService(ChannelInventoryAllocationRepository allocations,
                                      ChannelInventorySyncLogRepository syncLogs,
                                      ChannelReconciliationLogRepository reconciliations,
                                      ChannelVariantMappingRepository mappings,
                                      ChannelService channels,
                                      CredentialsVault vault, PosQueryService posQueries,
                                      CompanyRepository companies, AuditService audit, JdbcTemplate jdbc) {
        this.allocations = allocations;
        this.syncLogs = syncLogs;
        this.reconciliations = reconciliations;
        this.mappings = mappings;
        this.channels = channels;
        this.vault = vault;
        this.posQueries = posQueries;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ config

    @Transactional
    public IntegrationsDtos.AllocationView upsert(UUID channelId, IntegrationsDtos.AllocationUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_INVENTORY_SYNC);
        SalesChannel channel = channels.require(channelId);
        if (req.variantId() == null || req.warehouseId() == null) {
            throw new ApiExceptions.ValidationException("variantId and warehouseId are required");
        }
        String mode = req.mode() == null ? "FIXED" : req.mode();
        if (!List.of("FIXED", "ALL_AVAILABLE", "NONE").contains(mode)) {
            throw new ApiExceptions.ValidationException("mode must be FIXED, ALL_AVAILABLE or NONE");
        }
        if ("FIXED".equals(mode) && (req.allocationQty() == null || req.allocationQty() < 0)) {
            throw new ApiExceptions.ValidationException("FIXED allocations need a non-negative allocationQty");
        }
        int safety = req.safetyStock() == null || req.safetyStock() < 0 ? 0 : req.safetyStock();
        ChannelInventoryAllocation a = allocations
                .findByChannelId(channel.getId()).stream()
                .filter(x -> x.getVariantId().equals(req.variantId()) && x.getWarehouseId().equals(req.warehouseId()))
                .findFirst().orElseGet(ChannelInventoryAllocation::new);
        boolean isNew = a.getId() == null;
        a.setCompanyId(channel.getCompanyId());
        a.setChannelId(channel.getId());
        a.setVariantId(req.variantId());
        a.setWarehouseId(req.warehouseId());
        a.setMode(mode);
        a.setAllocationQty("FIXED".equals(mode) ? req.allocationQty() : null);
        a.setSafetyStock(safety);
        if (isNew) a.setCreatedBy(SecurityUtils.requireUser().userId());
        a = allocations.save(a);
        audit.record("CHANNEL_ALLOCATION_SET", "CHANNEL_INVENTORY_ALLOCATION", a.getId(),
                Map.of("channel", channel.getCode(), "mode", mode,
                        "allocationQty", String.valueOf(a.getAllocationQty()),
                        "safetyStock", safety));
        return view(a.getId());
    }

    public IntegrationsDtos.AllocationView view(UUID id) {
        ChannelInventoryAllocation a = allocations.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Allocation not found"));
        return view(a);
    }

    private IntegrationsDtos.AllocationView view(ChannelInventoryAllocation a) {
        Map<String, Object> head = posQueries.variantHead(a.getVariantId());
        String whCode = jdbc.queryForObject("SELECT code FROM warehouses WHERE id = ?",
                String.class, a.getWarehouseId());
        return new IntegrationsDtos.AllocationView(a.getId(), a.getChannelId(), a.getVariantId(),
                (String) head.get("sku"), a.getWarehouseId(), whCode, a.getMode(),
                a.getAllocationQty(), a.getSafetyStock());
    }

    public List<IntegrationsDtos.AllocationView> listFor(UUID channelId) {
        List<IntegrationsDtos.AllocationView> out = new ArrayList<>();
        for (ChannelInventoryAllocation a : allocations.findByChannelId(channelId)) {
            out.add(view(a));
        }
        return out;
    }

    // ------------------------------------------------------------ availability

    /** Physical SELLABLE minus reserved across the warehouse (Phase 2 truth). */
    @Transactional(readOnly = true)
    public int warehouseAvailable(UUID variantId, UUID warehouseId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND warehouse_id = ?::uuid AND stock_status = 'SELLABLE'
                """, BigDecimal.class, variantId, warehouseId);
        return v == null ? 0 : Math.max(0, v.intValue());
    }

    /**
     * Channel availability under the variant-row lock: physical − reserved
     * − safety − Σ FIXED allocations of OTHER channels (never below zero).
     */
    @Transactional
    public IntegrationsDtos.AvailableView computeAvailable(UUID channelId, UUID variantId) {
        SalesChannel channel = channels.require(channelId);
        allocations.lockByVariant(variantId); // serialize concurrent channel math
        List<ChannelInventoryAllocation> mine = allocations.findByChannelId(channelId).stream()
                .filter(a -> a.getVariantId().equals(variantId) && !"NONE".equals(a.getMode()))
                .toList();
        if (mine.isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "No inventory allocation configured for this variant on channel " + channel.getCode());
        }
        ChannelInventoryAllocation primary = mine.get(0);
        int physical = warehouseAvailable(variantId, primary.getWarehouseId());
        int reserved = primary.getSafetyStock();
        int others = 0;
        for (ChannelInventoryAllocation other : allocations.findByVariantIdAndChannelIdNot(variantId, channelId)) {
            if ("FIXED".equals(other.getMode()) && other.getAllocationQty() != null
                    && other.getWarehouseId().equals(primary.getWarehouseId())) {
                others += other.getAllocationQty();
            }
        }
        int available;
        if ("FIXED".equals(primary.getMode())) {
            // capped by both the fixed allocation and what remains for this channel
            available = Math.min(primary.getAllocationQty(), Math.max(0, physical - reserved - others));
        } else { // ALL_AVAILABLE
            available = Math.max(0, physical - reserved - others);
        }
        String whCode = jdbc.queryForObject("SELECT code FROM warehouses WHERE id = ?",
                String.class, primary.getWarehouseId());
        Map<String, Object> head = posQueries.variantHead(variantId);
        return new IntegrationsDtos.AvailableView(variantId, (String) head.get("sku"),
                physical, 0, reserved, others, available, whCode);
    }

    // -------------------------------------------------------------------- sync

    /**
     * Inventory sync for one channel: compute per mapping, record the log,
     * and call the connector's updateInventory when supported. UNSUPPORTED is
     * recorded honestly — a framework without platform credentials never
     * claims the marketplace stock was updated.
     */
    @Transactional
    public Map<String, Object> syncChannel(UUID channelId) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_INVENTORY_SYNC);
        SalesChannel channel = channels.require(channelId);
        ChannelConnector connector = channels.connectorFor(channel);
        String secret = channels.hasCredentials(channelId) ? channels.primarySecret(channel) : null;
        int sent = 0;
        int skipped = 0;
        int failed = 0;
        for (ChannelVariantMapping m : mappings.findByChannelIdAndStatus(channel.getId(), "MAPPED")) {
            IntegrationsDtos.AvailableView avail;
            try {
                avail = computeAvailable(channel.getId(), m.getVariantId());
            } catch (ApiExceptions.ValidationException noAllocation) {
                recordLog(channel, m, 0, null, "SKIPPED_NO_MAPPING", null, noAllocation.getMessage());
                skipped++;
                continue;
            }
            if (!connector.capabilities().contains("updateInventory")) {
                recordLog(channel, m, avail.channelAvailable(), null, "SKIPPED_UNSUPPORTED", null,
                        connector.channelType() + " updateInventory unsupported — availability computed, push pending connector");
                skipped++;
                continue;
            }
            var result = connector.updateInventory(channel, secret, m.getExternalSku(), avail.channelAvailable());
            if (result.isSuccess()) {
                recordLog(channel, m, avail.channelAvailable(), avail.channelAvailable(), "SENT",
                        String.valueOf(result.data()), null);
                sent++;
            } else {
                recordLog(channel, m, avail.channelAvailable(), null, "FAILED", null, result.message());
                failed++;
            }
        }
        boolean anyConfigured = sent + skipped + failed > 0;
        if (anyConfigured) {
            if (failed == 0) channel.setLastSyncOkAt(java.time.OffsetDateTime.now());
            else channel.setLastSyncFailAt(java.time.OffsetDateTime.now());
            channels.require(channel.getId());
        }
        audit.record("CHANNEL_INVENTORY_SYNCED", "SALES_CHANNEL", channelId,
                Map.of("sent", sent, "skipped", skipped, "failed", failed));
        return Map.of("sent", sent, "skipped", skipped, "failed", failed);
    }

    private void recordLog(SalesChannel channel, ChannelVariantMapping m, int computed,
                           Integer sentQty, String result, String response, String error) {
        ChannelInventorySyncLog log = new ChannelInventorySyncLog();
        log.setCompanyId(channel.getCompanyId());
        log.setChannelId(channel.getId());
        log.setVariantId(m.getVariantId());
        log.setComputedAvailable(computed);
        log.setSentQty(sentQty);
        log.setResult(result);
        log.setResponseExcerpt(response);
        log.setErrorMessage(error);
        log.setSyncedAt(java.time.OffsetDateTime.now());
        syncLogs.save(log);
    }

    /** Reconciliation: last computed vs last sent per mapping; discrepancies logged. */
    @Transactional
    public Map<String, Object> reconcile(UUID channelId) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_INVENTORY_SYNC);
        SalesChannel channel = channels.require(channelId);
        int ok = 0;
        int discrepancies = 0;
        for (ChannelVariantMapping m : mappings.findByChannelIdAndStatus(channel.getId(), "MAPPED")) {
            IntegrationsDtos.AvailableView avail = computeAvailable(channelId, m.getVariantId());
            Integer lastSent = null;
            var logs = syncLogs.search(channel.getCompanyId(), channel.getId(), null,
                    PageRequest.of(0, 200)).getContent();
            for (ChannelInventorySyncLog l : logs) {
                if (l.getVariantId().equals(m.getVariantId()) && l.getSentQty() != null) {
                    lastSent = l.getSentQty();
                    break;
                }
            }
            ChannelReconciliationLog r = new ChannelReconciliationLog();
            r.setCompanyId(channel.getCompanyId());
            r.setChannelId(channel.getId());
            r.setKind("INVENTORY");
            r.setVariantId(m.getVariantId());
            r.setExternalRef(m.getExternalSku());
            r.setExpectedValue(BigDecimal.valueOf(avail.channelAvailable()));
            if (lastSent == null) {
                r.setNotes("Nothing has been sent yet — no reconciliation basis");
                r.setDiscrepancy(null);
                reconciliations.save(r);
                continue;
            }
            r.setExternalValue(BigDecimal.valueOf(lastSent));
            int diff = avail.channelAvailable() - lastSent;
            r.setDiscrepancy(BigDecimal.valueOf(diff));
            r.setNotes(diff == 0 ? "Match" : "Channel quantity differs from current ERP availability");
            reconciliations.save(r);
            if (diff == 0) {
                ok++;
                recordLog(channel, m, avail.channelAvailable(), lastSent, "RECONCILED_OK", null, null);
            } else {
                discrepancies++;
                recordLog(channel, m, avail.channelAvailable(), null, "DISCREPANCY", null,
                        "Last sent " + lastSent + " vs computed " + avail.channelAvailable());
            }
        }
        audit.record("CHANNEL_INVENTORY_RECONCILED", "SALES_CHANNEL", channelId,
                Map.of("ok", ok, "discrepancies", discrepancies));
        return Map.of("reconciled", ok, "discrepancies", discrepancies);
    }

    public Page<ChannelInventorySyncLog> logs(UUID channelId, String result, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return syncLogs.search(companyId, channelId, result == null || result.isBlank() ? null : result,
                PageRequest.of(page, Math.min(size, 100)));
    }
}
