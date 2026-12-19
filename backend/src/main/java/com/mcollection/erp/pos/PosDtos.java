package com.mcollection.erp.pos;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** POS payloads. */
public final class PosDtos {
    private PosDtos() {}

    public record ProductRow(UUID variantId, String sku, String productName, String article,
                             String sizeValue, String colorName, String categoryName,
                             BigDecimal sellingPrice, BigDecimal availableQty, String productStatus,
                             UUID mainImageId) {}

    public record BarcodeView(UUID variantId, String barcode, String sku, String productName,
                              String article, String sizeValue, String colorName,
                              BigDecimal sellingPrice, BigDecimal availableQty, String productStatus,
                              String barcodeSymbology) {}

    public record SettingsView(UUID id, boolean gstEnabled, boolean pricesTaxInclusive,
                               BigDecimal defaultGstRatePercent, String sellerState,
                               BigDecimal cashierDiscountPercentLimit,
                               BigDecimal shiftVarianceApprovalLimit,
                               String returnPolicyText, String invoiceFooter, long version) {}

    public record SettingsUpdateRequest(Boolean gstEnabled, Boolean pricesTaxInclusive,
                                        BigDecimal defaultGstRatePercent, String sellerState,
                                        BigDecimal cashierDiscountPercentLimit,
                                        BigDecimal shiftVarianceApprovalLimit,
                                        String returnPolicyText, String invoiceFooter) {}

    public record TerminalView(UUID id, String code, String name, UUID warehouseId,
                               String warehouseCode, String status) {}

    public record TerminalCreateRequest(String code, String name, UUID warehouseId) {}

    // ---------------------------------------------------------------- carts

    public record CartItemRequest(UUID variantId, BigDecimal qty, BigDecimal unitPrice,
                                  BigDecimal discountPercent, String discountApprovedBy,
                                  BigDecimal taxRatePercent, String hsn) {}

    public record CartUpsertRequest(UUID warehouseId, UUID terminalId, UUID shiftId,
                                    String customerName, String customerMobile,
                                    String customerGstin, String customerState,
                                    BigDecimal invoiceDiscountPercent,
                                    BigDecimal invoiceDiscountAmount,
                                    String notes,
                                    List<CartItemRequest> items,
                                    String salesChannel,
                                    String customerAddress,
                                    String customerCity,
                                    String customerVillage,
                                    String customerPincode,
                                    String dueDate) {}

    public record CartItemView(UUID variantId, String sku, String productName, String sizeValue,
                               String colorName, BigDecimal qty, BigDecimal unitPrice,
                               boolean priceOverridden, BigDecimal discountPercent,
                               UUID discountApprovedBy, BigDecimal taxRatePercent, String hsn) {}

    public record CartView(UUID id, String status, UUID cashierId, UUID warehouseId,
                           UUID terminalId, UUID shiftId, String customerName,
                           String customerMobile, String customerGstin, String customerState,
                           BigDecimal invoiceDiscountPercent, BigDecimal invoiceDiscountAmount,
                           String notes, long version, List<CartItemView> items,
                           BigDecimal estimatedTotal) {}

    // -------------------------------------------------------------- checkout

    public record PaymentRequest(String method, BigDecimal amount, BigDecimal tenderedAmount,
                                 String referenceNo, String txnId) {}

    public record CheckoutRequest(UUID cartId, List<PaymentRequest> payments, String notes, String salesChannel, String dueDate) {}

    public record CheckoutResponse(UUID saleId, String invoiceNo, BigDecimal grandTotal,
                                   BigDecimal changeDue, String paymentStatus,
                                   BigDecimal balanceDue, String status) {}

    public record SaleItemView(UUID id, int lineNo, UUID variantId, String sku, String productName,
                               String sizeValue, String colorName, String hsn, BigDecimal qty,
                               BigDecimal unitPrice, boolean priceOverridden, BigDecimal discountPercent,
                               BigDecimal discountAmount, BigDecimal taxRatePercent,
                               BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst,
                               BigDecimal igst, BigDecimal lineTotal) {}

    public record PaymentView(UUID id, String method, BigDecimal amount, BigDecimal tenderedAmount,
                              String status, String referenceNo, String txnId,
                              String verifiedByName, String verifiedAt) {}

    public record SaleView(UUID id, String invoiceNo, String status, String paymentStatus,
                           UUID warehouseId, String warehouseCode, UUID terminalId,
                           String terminalCode, UUID shiftId, String cashierName,
                           String customerName, String customerMobile, String customerGstin,
                           String customerState, BigDecimal subtotal, BigDecimal itemDiscountTotal,
                           BigDecimal invoiceDiscount, BigDecimal taxTotal, BigDecimal cgstTotal,
                           BigDecimal sgstTotal, BigDecimal igstTotal, BigDecimal grandTotal,
                           BigDecimal paidTotal, BigDecimal balanceDue, BigDecimal changeDue,
                           String notes, String gstEnabled, BigDecimal gstRatePercent,
                           String sellerState, String returnPolicyText, String invoiceFooter,
                           String createdAt, long version, boolean canCancel,
                           List<SaleItemView> items, List<PaymentView> payments) {}

    public record SaleListRow(UUID id, String invoiceNo, String status, String paymentStatus,
                              String cashierName, String customerName, BigDecimal grandTotal,
                              BigDecimal paidTotal, BigDecimal balanceDue, String createdAt,
                              String paymentMethods) {}

    // --------------------------------------------------------------- returns

    public record ReturnLineRequest(UUID saleItemId, BigDecimal qty, String condition, String reasonCode) {}

    public record ReturnCreateRequest(String reason, String refundMethod, String refundReference,
                                      String exchangeNote, List<ReturnLineRequest> lines) {}

    public record ReturnItemView(UUID id, UUID saleItemId, UUID variantId, String sku,
                                 String productName, BigDecimal qty, String condition,
                                 BigDecimal unitRate, String reasonCode) {}

    public record ReturnView(UUID id, String returnNo, UUID saleId, String invoiceNo,
                             String status, String reason, String refundMethod,
                             String refundReference, BigDecimal refundAmount,
                             String exchangeNote, UUID relatedNewSaleId,
                             String requestedByName, String approvedByName, String postedAt,
                             long version, List<ReturnItemView> items) {}

    public record ReturnListRow(UUID id, String returnNo, String invoiceNo, String status,
                                BigDecimal refundAmount, String requestedByName, String createdAt) {}

    public record ReturnEligibilityRow(UUID saleItemId, UUID variantId, String sku,
                                       String productName, String sizeValue, BigDecimal soldQty,
                                       BigDecimal alreadyReturnedQty, BigDecimal eligibleQty,
                                       BigDecimal unitPrice) {}
}
