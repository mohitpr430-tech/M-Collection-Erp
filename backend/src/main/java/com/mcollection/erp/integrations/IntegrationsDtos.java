package com.mcollection.erp.integrations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Phase 6 integration payloads. */
public final class IntegrationsDtos {
    private IntegrationsDtos() {}

    public record ChannelView(UUID id, String code, String name, String channelType, String baseUrl,
                              String externalStoreId, String authMethod, String connectionStatus,
                              Map<String, Object> syncConfig, String lastSyncOkAt, String lastSyncFailAt,
                              String notes, long version) {}

    public record ChannelUpsert(String code, String name, String channelType, String baseUrl,
                                String externalStoreId, String authMethod, Map<String, Object> syncConfig,
                                String notes, String status) {}

    public record CredentialSetRequest(String kind, String secret) {}

    public record ConnectionTestView(String status, String message, String connectorOperation,
                                     Map<String, Object> data) {}

    public record MappingView(UUID id, UUID channelId, String externalSku, String externalProductId,
                              String externalVariantId, UUID variantId, String sku, String productName,
                              String sizeValue, String colorName, String status, String lastValidatedAt) {}

    public record MappingUpsert(String externalSku, String externalProductId, String externalVariantId,
                                UUID variantId, String status) {}

    public record UnmappedSkuRow(String externalSku, String channelCode, String source,
                                 String firstSeenAt, String description) {}

    public record PriceRuleView(UUID id, UUID channelId, UUID variantId, String sku, String productName,
                                BigDecimal price, BigDecimal minPrice, BigDecimal maxPrice,
                                BigDecimal discountPercent, LocalDate effectiveFrom, LocalDate effectiveTo,
                                boolean taxInclusive, String status) {}

    public record PriceRuleUpsert(UUID variantId, BigDecimal price, BigDecimal minPrice, BigDecimal maxPrice,
                                  BigDecimal discountPercent, LocalDate effectiveFrom, LocalDate effectiveTo,
                                  Boolean taxInclusive, String status) {}

    public record PriceResolveView(UUID variantId, String sku, BigDecimal unitPrice, String source) {}

    public record AllocationView(UUID id, UUID channelId, UUID variantId, String sku, UUID warehouseId,
                                 String warehouseCode, String mode, Integer allocationQty, int safetyStock) {}

    public record AllocationUpsert(UUID variantId, UUID warehouseId, String mode, Integer allocationQty,
                                   Integer safetyStock) {}

    public record AvailableView(UUID variantId, String sku, int physicalAvailable, int reserved,
                                int safetyStock, int otherChannelAllocations, int channelAvailable,
                                String warehouseCode) {}

    public record InventorySyncRow(UUID id, UUID channelId, String channelCode, UUID variantId, String sku,
                                   int computedAvailable, Integer sentQty, String result,
                                   String responseExcerpt, String errorMessage, String syncedAt) {}

    public record ExternalOrderItemView(UUID id, int lineNo, String externalSku, String mappingStatus,
                                        UUID variantId, String sku, String productName, String sizeValue,
                                        String colorName, BigDecimal qty, BigDecimal unitPrice,
                                        BigDecimal taxAmount, BigDecimal lineTotal) {}

    public record ExternalOrderView(UUID id, UUID channelId, String channelCode, String externalOrderId,
                                    String externalOrderNo, String status, String externalStatus,
                                    String customerName, String customerMobile, String shippingAddress,
                                    String orderDate, String currency, BigDecimal subtotal,
                                    BigDecimal discountTotal, BigDecimal taxTotal, BigDecimal shippingCharge,
                                    BigDecimal totalAmount, String externalPaymentStatus, String paymentMethod,
                                    String fulfillmentStatus, String reviewStatus, String reservationId,
                                    String cancelReason, String syncError, String importedAt, long version,
                                    List<ExternalOrderItemView> items) {}

    public record ExternalOrderListRow(UUID id, UUID channelId, String channelCode, String externalOrderNo,
                                       String customerName, String status, String externalStatus,
                                       BigDecimal totalAmount, String paymentStatus, String fulfillmentStatus,
                                       String importedAt) {}

    public record PaymentRefView(UUID id, UUID orderId, String provider, String externalTxnId,
                                 BigDecimal amount, String paymentDate, String externalStatus,
                                 String currency, String refundReference, String settlementReference) {}

    public record ReturnRefView(UUID id, UUID channelId, String channelCode, String externalReturnId,
                                UUID orderId, String externalOrderNo, UUID erpReturnId, String status,
                                BigDecimal refundAmount, String refundReference, String externalStatus,
                                String recordedAt) {}

    public record OrderImportRequest(String externalOrderId, String externalOrderNo, String externalStatus,
                                     String customerName, String customerMobile, String shippingAddress,
                                     String orderDate, BigDecimal subtotal, BigDecimal discountTotal,
                                     BigDecimal taxTotal, BigDecimal shippingCharge, BigDecimal totalAmount,
                                     String paymentMethod, String externalPaymentStatus,
                                     List<ImportItem> items) {}

    public record ImportItem(String externalSku, String productName, String sizeValue, String colorName,
                             BigDecimal qty, BigDecimal unitPrice, BigDecimal taxAmount) {}

    public record JobView(UUID id, UUID channelId, String channelCode, String jobType, String status,
                          int attempts, int maxAttempts, String nextRunAt, String lastRunAt,
                          String lastError, String payload) {}

    public record JobUpsert(UUID channelId, String jobType, Integer maxAttempts, String nextRunAt,
                            Map<String, Object> payload) {}

    public record WebhookEventView(UUID id, UUID channelId, String channelCode, String eventId,
                                   String eventType, boolean signatureValid, String status,
                                   int processAttempts, String lastError, String receivedAt,
                                   String processedAt) {}

    public record ErrorView(UUID id, UUID channelId, String channelCode, String category, String severity,
                            String message, String referenceType, String referenceId, int retryCount,
                            String nextRetryAt, String resolutionStatus, String operatorNotes,
                            String resolvedAt, String createdAt) {}

    public record ErrorResolveRequest(String resolutionStatus, String operatorNotes) {}

    public record DashboardView(Map<String, Object> channels, Map<String, Object> jobs,
                                Map<String, Object> orders, Map<String, Object> webhooks,
                                Map<String, Object> errors, Map<String, Object> inventory) {}

    public record ReturnRefUpsert(String externalReturnId, UUID orderId, String status,
                                  BigDecimal refundAmount, String refundReference, String externalStatus) {}
}
