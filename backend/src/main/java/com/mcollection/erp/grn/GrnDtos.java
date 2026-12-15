package com.mcollection.erp.grn;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** GRN payloads. */
public final class GrnDtos {
    private GrnDtos() {}

    public record ScaffoldLine(UUID poLineId, UUID variantId, String sku, String productName,
                               String sizeValue, String unit, String origin, BigDecimal orderedQty,
                               BigDecimal alreadyReceivedQty, BigDecimal remainingQty,
                               BigDecimal unitPriceNet) {}

    public record ScaffoldView(UUID poId, String poNumber, UUID supplierId, String supplierName,
                               UUID warehouseId, String warehouseCode, String poStatus,
                               List<ScaffoldLine> lines) {}

    public record CreateLineRequest(@NotNull UUID poLineId,
                                    @NotNull UUID variantId,
                                    @NotNull UUID shelfLocationId,
                                    @NotNull BigDecimal receivedQty,
                                    BigDecimal damagedQty,
                                    BigDecimal rejectedQty,
                                    UUID quarantineLocationId,
                                    String notes) {}

    public record CreateRequest(@NotNull UUID poId,
                                LocalDate receiptDate,
                                String supplierChallanNo,
                                String transportRef,
                                String notes,
                                @NotNull List<CreateLineRequest> lines) {}

    public record InspectRequest(@NotNull UUID lineId,
                                 @NotNull BigDecimal acceptedQty,
                                 @NotNull BigDecimal damagedQty,
                                 @NotNull BigDecimal rejectedQty,
                                 UUID quarantineLocationId,
                                 String notes) {}

    public record LineView(UUID id, UUID poLineId, UUID variantId, String sku, String productName,
                           UUID shelfLocationId, String shelfCode, BigDecimal orderedQty,
                           BigDecimal receivedQty, BigDecimal acceptedQty, BigDecimal damagedQty,
                           BigDecimal rejectedQty, UUID quarantineLocationId, String quarantineCode,
                           String notes) {}

    public record InspectionView(UUID id, UUID grnLineId, String inspectedByName,
                                 OffsetDateTime inspectedAt, BigDecimal acceptedQty,
                                 BigDecimal damagedQty, BigDecimal rejectedQty,
                                 UUID quarantineLocationId, String notes) {}

    public record View(UUID id, String grnNumber, UUID poId, String poNumber, UUID supplierId,
                       String supplierCode, String supplierName, UUID warehouseId,
                       String warehouseCode, String status, LocalDate receiptDate,
                       String receivedByName, String supplierChallanNo, String transportRef,
                       String notes, OffsetDateTime postedAt, long version,
                       BigDecimal totalReceivedQty, BigDecimal totalAcceptedQty,
                       List<LineView> lines, List<InspectionView> inspections) {}

    public record ListRow(UUID id, String grnNumber, String poNumber, String supplierName,
                          String status, LocalDate receiptDate, BigDecimal totalReceivedQty,
                          String transportRef) {}
}
