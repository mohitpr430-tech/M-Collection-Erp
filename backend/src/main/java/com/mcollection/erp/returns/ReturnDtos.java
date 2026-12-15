package com.mcollection.erp.returns;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Purchase return + credit note payloads. */
public final class ReturnDtos {
    private ReturnDtos() {}

    public record ReturnLineRequest(@NotNull UUID grnLineId,
                                    @NotNull BigDecimal qty,
                                    String reasonCode) {}

    public record ReturnCreateRequest(@NotNull UUID grnId,
                                      @NotBlank String reasonCode,
                                      String reasonNote,
                                      @NotNull List<ReturnLineRequest> lines) {}

    public record ReturnLineView(UUID id, UUID grnLineId, UUID variantId, String sku,
                                 UUID shelfLocationId, String shelfCode, BigDecimal qty,
                                 BigDecimal unitCost, String reasonCode) {}

    public record ReturnView(UUID id, String returnNo, UUID supplierId, String supplierCode,
                             String supplierName, UUID grnId, String grnNumber, String status,
                             String reasonCode, String reasonNote, BigDecimal totalQty,
                             BigDecimal totalValue, OffsetDateTime postedAt, long version,
                             List<ReturnLineView> lines) {}

    public record ReturnListRow(UUID id, String returnNo, String supplierName, String grnNumber,
                                String status, String reasonCode, BigDecimal totalQty,
                                BigDecimal totalValue) {}

    public record CreditNoteView(UUID id, String creditNoteNo, UUID supplierId,
                                 String supplierName, UUID returnId, String returnNo,
                                 BigDecimal amount, String status, String issueDate, String notes,
                                 long version) {}
}
