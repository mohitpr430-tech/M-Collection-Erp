package com.mcollection.erp.landedcost;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Landed-cost payloads. */
public final class LandedCostDtos {
    private LandedCostDtos() {}

    public record ChargeCreateRequest(@NotNull UUID poId,
                                      @NotBlank String chargeType,
                                      @NotNull BigDecimal amount,
                                      LocalDate chargeDate,
                                      String invoiceRef,
                                      String notes) {}

    public record ManualLine(@NotNull UUID grnLineId, @NotNull BigDecimal amount) {}

    public record AllocateRequest(@NotBlank String method, // QUANTITY | VALUE | WEIGHT | MANUAL
                                  Map<UUID, BigDecimal> weights, // for WEIGHT (kg per grn line)
                                  List<ManualLine> manual,       // for MANUAL
                                  String overrideReason) {}

    public record AllocationView(UUID id, UUID grnLineId, UUID variantId, String sku,
                                 BigDecimal allocatedAmount, String method, boolean manual,
                                 String overrideReason) {}

    public record ChargeView(UUID id, String chargeNo, UUID poId, String poNumber,
                             String chargeType, BigDecimal amount, String currency,
                             LocalDate chargeDate, String invoiceRef, String status,
                             String allocationMethod, String notes, long version,
                             List<AllocationView> allocations) {}

    public record ChargeListRow(UUID id, String chargeNo, String poNumber, String chargeType,
                                BigDecimal amount, String status, String allocationMethod,
                                LocalDate chargeDate) {}
}
