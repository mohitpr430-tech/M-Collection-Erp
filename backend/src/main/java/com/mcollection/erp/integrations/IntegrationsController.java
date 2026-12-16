package com.mcollection.erp.integrations;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Omnichannel integration endpoints (channels, mappings, pricing, inventory, orders, jobs, errors). */
@RestController
@RequestMapping("/api/v1/integrations")
public class IntegrationsController {

    private final ChannelService channels;
    private final MappingService mappings;
    private final ChannelPricingService pricing;
    private final InventoryAllocationService inventory;
    private final OrderImportService orderImports;
    private final SyncJobService jobs;
    private final IntegrationErrorService errors;
    private final IntegrationReportService reports;
    private final CompanyRepository companies;

    public IntegrationsController(ChannelService channels, MappingService mappings,
                                  ChannelPricingService pricing, InventoryAllocationService inventory,
                                  OrderImportService orderImports, SyncJobService jobs,
                                  IntegrationErrorService errors, IntegrationReportService reports,
                                  CompanyRepository companies) {
        this.channels = channels;
        this.mappings = mappings;
        this.pricing = pricing;
        this.inventory = inventory;
        this.orderImports = orderImports;
        this.jobs = jobs;
        this.errors = errors;
        this.reports = reports;
        this.companies = companies;
    }

    // ---------------------------------------------------------------- channels

    @GetMapping("/channels")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public PageResponse<IntegrationsDtos.ChannelView> listChannels(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SalesChannel> p = channels.search(status, q, page, size);
        return PageResponse.of(p, channels::view);
    }

    @PostMapping("/channels")

    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_CREATE + "')")
    public IntegrationsDtos.ChannelView createChannel(@RequestBody IntegrationsDtos.ChannelUpsert req) {
        return channels.create(req);
    }

    @GetMapping("/channels/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public IntegrationsDtos.ChannelView channel(@PathVariable UUID id) {
        return channels.view(id);
    }

    @PutMapping("/channels/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_EDIT + "')")
    public IntegrationsDtos.ChannelView updateChannel(@PathVariable UUID id,
                                                      @RequestBody IntegrationsDtos.ChannelUpsert req) {
        return channels.update(id, req);
    }

    @PostMapping("/channels/{id}/credentials")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CREDENTIAL_MANAGE + "')")
    public Map<String, String> setCredential(@PathVariable UUID id,
                                             @RequestBody IntegrationsDtos.CredentialSetRequest req) {
        channels.setCredential(id, req);
        return Map.of("status", "STORED", "note",
                "Secret encrypted at rest; never returned by any API");
    }

    @PostMapping("/channels/{id}/test")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_CONNECT + "')")
    public IntegrationsDtos.ConnectionTestView testChannel(@PathVariable UUID id) {
        return channels.testConnection(id);
    }

    @PostMapping("/channels/{id}/disconnect")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_DISCONNECT + "')")
    public IntegrationsDtos.ChannelView disconnect(@PathVariable UUID id) {
        return channels.disconnect(id);
    }

    // -------------------------------------------------------- product mappings

    @GetMapping("/channels/{id}/products")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public List<IntegrationsDtos.MappingView> mappings(@PathVariable UUID id) {
        channels.require(id);
        return mappings.listFor(id);
    }

    @PostMapping("/channels/{id}/products/map")

    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRODUCT_MAP + "')")
    public IntegrationsDtos.MappingView map(@PathVariable UUID id,
                                            @RequestBody IntegrationsDtos.MappingUpsert req) {
        return mappings.upsert(id, req);
    }

    @PostMapping("/channels/{id}/products/sync")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRODUCT_PUBLISH + "')")
    public Map<String, Object> syncProducts(@PathVariable UUID id) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_PRODUCT_PUBLISH);
        var channel = channels.require(id);
        var connector = channels.connectorFor(channel);
        var result = connector.capabilities().contains("publishProduct")
                ? connector.publishProduct(channel,
                        channels.hasCredentials(id) ? channels.primarySecret(channel) : null, Map.of())
                : ChannelConnector.ConnectorResult.unsupported("publishProduct", channel.getChannelType());
        return Map.of("status", result.status().toString(), "message", result.message());
    }

    @GetMapping("/integrations/unmapped-skus")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRODUCT_MAP + "')")
    public List<IntegrationsDtos.UnmappedSkuRow> unmappedSkus() {
        return mappings.unmappedSkus();
    }

    // ---------------------------------------------------------------- pricing

    @GetMapping("/channels/{id}/prices")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRICE_SYNC + "')")
    public List<IntegrationsDtos.PriceRuleView> priceRules(@PathVariable UUID id) {
        channels.require(id);
        return pricing.listFor(id);
    }

    @PostMapping("/channels/{id}/prices")

    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRICE_SYNC + "')")
    public IntegrationsDtos.PriceRuleView setPrice(@PathVariable UUID id,
                                                   @RequestBody IntegrationsDtos.PriceRuleUpsert req) {
        return pricing.upsert(id, req);
    }

    @GetMapping("/channels/{id}/prices/resolve")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_PRICE_SYNC + "')")
    public IntegrationsDtos.PriceResolveView resolvePrice(@PathVariable UUID id,
                                                          @RequestParam UUID variantId) {
        return pricing.resolve(id, variantId);
    }

    // -------------------------------------------------------------- inventory

    @GetMapping("/channels/{id}/inventory")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_INVENTORY_SYNC + "')")
    public List<IntegrationsDtos.AllocationView> allocations(@PathVariable UUID id) {
        channels.require(id);
        return inventory.listFor(id);
    }

    @PostMapping("/channels/{id}/inventory")

    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_INVENTORY_SYNC + "')")
    public IntegrationsDtos.AllocationView setAllocation(@PathVariable UUID id,
                                                         @RequestBody IntegrationsDtos.AllocationUpsert req) {
        return inventory.upsert(id, req);
    }

    @GetMapping("/channels/{id}/inventory/available")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_INVENTORY_SYNC + "')")
    public IntegrationsDtos.AvailableView available(@PathVariable UUID id,
                                                    @RequestParam UUID variantId) {
        return inventory.computeAvailable(id, variantId);
    }

    @PostMapping("/channels/{id}/inventory/sync")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_INVENTORY_SYNC + "')")
    public Map<String, Object> syncInventory(@PathVariable UUID id) {
        return inventory.syncChannel(id);
    }

    @PostMapping("/channels/{id}/inventory/reconcile")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_INVENTORY_SYNC + "')")
    public Map<String, Object> reconcileInventory(@PathVariable UUID id) {
        return inventory.reconcile(id);
    }

    @GetMapping("/inventory/logs")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public PageResponse<ChannelInventorySyncLog> inventoryLogs(
            @RequestParam(required = false) UUID channelId,
            @RequestParam(required = false) String result,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ChannelInventorySyncLog> p = inventory.logs(channelId, result, page, size);
        return PageResponse.of(p, l -> l);
    }

    // ----------------------------------------------------------------- orders

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_VIEW + "')")
    public PageResponse<IntegrationsDtos.ExternalOrderListRow> orders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID channelId,
            @RequestParam(required = false) String review,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ExternalOrder> p = orderImports.search(status, channelId, review, q, page, size);
        return PageResponse.of(p, o -> orderRow(o));
    }

    @GetMapping("/orders/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_VIEW + "')")
    public IntegrationsDtos.ExternalOrderView order(@PathVariable UUID id) {
        return orderImports.view(id);
    }

    @GetMapping("/orders/{id}/payments")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_VIEW + "')")
    public List<IntegrationsDtos.PaymentRefView> orderPayments(@PathVariable UUID id) {
        orderImports.require(id);
        return orderImports.paymentsFor(id);
    }

    @PostMapping("/orders")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_RETRY + "')")
    public Map<String, Object> importOrder(@RequestParam UUID channelId,
                                           @RequestBody IntegrationsDtos.OrderImportRequest req,
                                           @RequestParam(defaultValue = "MANUAL") String source) {
        UUID id = orderImports.importOrder(channelId, req, source);
        return Map.of("orderId", id.toString());
    }

    @PostMapping("/orders/{id}/acknowledge")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_RETRY + "')")
    public Map<String, Object> acknowledge(@PathVariable UUID id,
                                           @RequestParam String externalOrderId,
                                           @RequestBody(required = false) Map<String, String> body) {
        UUID orderId = orderImports.acknowledgeExisting(id, externalOrderId,
                body == null ? null : body.get("externalStatus"));
        return Map.of("orderId", orderId.toString());
    }

    @PostMapping("/orders/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_RETRY + "')")
    public Map<String, Object> cancelOrder(@PathVariable UUID id,
                                           @RequestBody Map<String, String> body) {
        UUID orderId = orderImports.cancelOrder(id, body.get("reason"));
        return Map.of("orderId", orderId.toString());
    }

    @PostMapping("/orders/returns")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_RETRY + "')")
    public Map<String, Object> importReturn(@RequestParam UUID channelId,
                                            @RequestBody IntegrationsDtos.ReturnRefUpsert req) {
        UUID id = orderImports.importReturn(channelId, req);
        return Map.of("returnRefId", id.toString());
    }

    @PostMapping("/orders/{id}/refunds")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ORDER_RETRY + "')")
    public Map<String, Object> recordRefund(@PathVariable UUID id,
                                            @RequestBody Map<String, Object> body) {
        orderImports.recordRefund(id, (String) body.get("refundReference"),
                new java.math.BigDecimal(String.valueOf(body.get("amount"))),
                (String) body.get("externalStatus"));
        return Map.of("recorded", true);
    }

    // ------------------------------------------------------------------- jobs

    @GetMapping("/jobs")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public PageResponse<IntegrationsDtos.JobView> jobs(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) UUID channelId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ChannelSyncJob> p = jobs.search(status, jobType, channelId, page, size);
        return PageResponse.of(p, job -> jobs.view(job.getId()));
    }

    @PostMapping("/jobs")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_JOB_MANAGE + "')")
    public Map<String, Object> createJob(@RequestParam(required = false) UUID channelId,
                                         @RequestBody IntegrationsDtos.JobUpsert req) {
        UUID id = jobs.create(channelId, req);
        return Map.of("jobId", id.toString());
    }

    @PostMapping("/jobs/{id}/run")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_JOB_MANAGE + "')")
    public IntegrationsDtos.JobView runJob(@PathVariable UUID id) {
        jobs.execute(id);
        return jobs.view(id);
    }

    @PostMapping("/jobs/{id}/retry")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_JOB_MANAGE + "')")
    public IntegrationsDtos.JobView retryJob(@PathVariable UUID id) {
        jobs.retry(id);
        return jobs.view(id);
    }

    // ----------------------------------------------------------------- errors

    @GetMapping("/errors")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public PageResponse<IntegrationErrorLog> listErrors(
            @RequestParam(required = false) String resolution,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) UUID channelId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<IntegrationErrorLog> p = errors.search(resolution, category, channelId, page, size);
        return PageResponse.of(p, e -> e);
    }

    @GetMapping("/errors/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public IntegrationsDtos.ErrorView error(@PathVariable UUID id) {
        return errors.view(id);
    }

    @PostMapping("/errors/{id}/resolve")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_ERROR_RESOLVE + "')")
    public IntegrationsDtos.ErrorView resolveError(@PathVariable UUID id,
                                                   @RequestBody IntegrationsDtos.ErrorResolveRequest req) {
        return errors.resolve(id, req);
    }

    // -------------------------------------------------------------- dashboard

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('" + Permissions.INTEGRATION_CHANNEL_VIEW + "')")
    public IntegrationsDtos.DashboardView dashboard() {
        return reports.dashboard();
    }

    private IntegrationsDtos.ExternalOrderListRow orderRow(ExternalOrder o) {
        var v = orderImports.view(o);
        return new IntegrationsDtos.ExternalOrderListRow(v.id(), v.channelId(), v.channelCode(),
                v.externalOrderNo(), v.customerName(), v.status(), v.externalStatus(),
                v.totalAmount(), v.externalPaymentStatus(), v.fulfillmentStatus(), v.importedAt());
    }
}
