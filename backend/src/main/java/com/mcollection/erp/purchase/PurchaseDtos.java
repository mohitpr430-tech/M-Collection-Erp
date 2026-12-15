package com.mcollection.erp.purchase;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Purchase requisition + purchase order payloads. */
public final class PurchaseDtos {
    private PurchaseDtos() {}

    // ------------------------------------------------------- requisitions

    public record RequisitionLineRequest(@NotNull UUID variantId,
                                         @NotNull BigDecimal requestedQty,
                                         UUID preferredSupplierId,
                                         BigDecimal expectedUnitPrice,
                                         String lineNotes) {}

    public record RequisitionCreateRequest(@NotBlank String priority,
                                           LocalDate expectedDate,
                                           String notes,
                                           @NotNull List<RequisitionLineRequest> lines) {}

    public record RequisitionLineView(UUID id, UUID productId, UUID variantId, String sku,
                                      String productName, String sizeValue, BigDecimal requestedQty,
                                      UUID preferredSupplierId, String preferredSupplierName,
                                      BigDecimal expectedUnitPrice, String lineNotes) {}

    public record RequisitionView(UUID id, String requisitionNo, String status, String priority,
                                  String requestedByName, LocalDate expectedDate, String notes,
                                  OffsetDateTime submittedAt, OffsetDateTime approvedAt,
                                  String rejectionReason, UUID convertedPoId, String convertedPoNumber,
                                  long version, List<RequisitionLineView> lines) {}

    // ----------------------------------------------------- purchase orders

    // PoCreateRequest is also built internally for requisition conversion (supplierId
    // comes from the requisition's preferred supplier) — validation is done in the service.
    public record PoLineRequest(java.util.UUID variantId,
                                java.math.BigDecimal orderedQty,
                                java.math.BigDecimal unitPrice,
                                java.math.BigDecimal discountPercent,
                                java.math.BigDecimal taxRatePercent,
                                String origin,
                                String packaging) {}

    public record PoCreateRequest(java.util.UUID supplierId,
                                  java.util.UUID warehouseId,
                                  java.time.LocalDate orderDate,
                                  java.time.LocalDate expectedDelivery,
                                  String supplierRefNo,
                                  String origin,
                                  String paymentTerms,
                                  String deliveryTerms,
                                  String notes,
                                  java.util.List<PoLineRequest> lines) {}

    public record PoUpdateRequest(LocalDate expectedDelivery,
                                  String supplierRefNo,
                                  String paymentTerms,
                                  String deliveryTerms,
                                  String notes) {}

    public record PoLineView(UUID id, int lineNo, UUID productId, UUID variantId, String sku,
                             String article, String sizeValue, String origin, String packaging,
                             String unit, BigDecimal orderedQty, BigDecimal receivedQty,
                             BigDecimal remainingQty, BigDecimal unitPrice, BigDecimal discountPercent,
                             BigDecimal taxRatePercent, BigDecimal lineTotal) {}

    public record PoApprovalView(UUID id, String action, String comment, String actorName,
                                 OffsetDateTime actedAt) {}

    public record PoView(UUID id, String poNumber, UUID supplierId, String supplierCode,
                         String supplierName, UUID warehouseId, String warehouseCode,
                         String status, LocalDate orderDate, LocalDate expectedDelivery,
                         String supplierRefNo, String origin, String currency,
                         String paymentTerms, String deliveryTerms, String notes,
                         BigDecimal subtotal, BigDecimal discountTotal, BigDecimal taxTotal,
                         BigDecimal grandTotal, BigDecimal totalOrderedQty, BigDecimal totalReceivedQty,
                         long version, List<PoLineView> lines, List<PoApprovalView> approvals) {}

    public record PoListRow(UUID id, String poNumber, String supplierName, String status,
                            LocalDate orderDate, LocalDate expectedDelivery,
                            BigDecimal grandTotal, BigDecimal totalOrderedQty,
                            BigDecimal totalReceivedQty, String origin) {}

    public record ConvertRequest(@NotNull UUID warehouseId) {}

    public record RejectRequest(String reason) {}
}
