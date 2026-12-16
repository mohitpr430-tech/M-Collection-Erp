package com.mcollection.erp.wholesale;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Phase 5 wholesale payloads. */
public final class WholesaleDtos {
    private WholesaleDtos() {}

    // ------------------------------------------------------------- customers

    public record CustomerCategoryView(UUID id, String code, String name, String description, boolean isDefault) {}

    public record CategoryCreateRequest(String code, String name, String description) {}

    public record CustomerUpsertRequest(String code, String businessName, String contactPerson,
                                        String mobile, String altMobile, String email,
                                        String billingAddress, String shippingAddress,
                                        String state, String city, String pincode,
                                        String gstin, String pan, String businessType,
                                        UUID categoryId, UUID salespersonId,
                                        BigDecimal creditLimit, Integer creditPeriodDays,
                                        String creditStatus, String paymentTerms,
                                        UUID defaultPriceListId, String status, String internalNotes) {}

    public record CustomerView(UUID id, String code, String businessName, String contactPerson,
                               String mobile, String altMobile, String email,
                               String billingAddress, String shippingAddress, String state, String city,
                               String pincode, String gstin, String pan, String businessType,
                               UUID categoryId, String categoryName, UUID salespersonId,
                               String salespersonName, BigDecimal creditLimit, int creditPeriodDays,
                               String creditStatus, String paymentTerms, UUID defaultPriceListId,
                               String defaultPriceListCode, String status, String internalNotes,
                               long version) {}

    public record CustomerListRow(UUID id, String code, String businessName, String mobile,
                                  String categoryName, String status, String creditStatus,
                                  BigDecimal creditLimit, String salespersonName) {}

    public record CreditView(UUID customerId, String customerCode, String businessName,
                             BigDecimal creditLimit, int creditPeriodDays, String creditStatus,
                             BigDecimal invoiceOutstanding, BigDecimal committedOrderExposure,
                             BigDecimal totalExposure, BigDecimal availableCredit,
                             BigDecimal overdueAmount, BigDecimal unallocatedAdvances,
                             String lastPaymentDate, String oldestOutstandingInvoice,
                             String oldestOutstandingDueDate, long version,
                             List<CreditApprovalView> approvals) {}

    public record CreditApprovalView(UUID id, String type, BigDecimal amount, String reason,
                                     String approvedByName, String approvedAt, UUID orderId) {}

    public record CreditUpdateRequest(BigDecimal creditLimit, Integer creditPeriodDays,
                                      String creditStatus, String paymentTerms) {}

    public record CreditApprovalRequest(String reason) {}

    // ------------------------------------------------------------ price lists

    public record PriceListView(UUID id, String code, String name, String listType, int priority,
                                LocalDate effectiveFrom, LocalDate effectiveTo, boolean isDefault,
                                String status, long version, List<PriceItemView> items) {}

    public record PriceListCreateRequest(String code, String name, String listType, Integer priority,
                                         LocalDate effectiveFrom, LocalDate effectiveTo,
                                         Boolean isDefault, List<PriceItemRequest> items) {}

    public record PriceItemRequest(UUID variantId, BigDecimal minQty, BigDecimal fixedPrice,
                                   BigDecimal discountPercent) {}

    public record PriceItemView(UUID id, UUID variantId, String sku, String productName,
                                BigDecimal minQty, BigDecimal fixedPrice, BigDecimal discountPercent) {}

    public record AssignmentRequest(UUID priceListId, String scope, UUID customerId, UUID categoryId) {}

    public record AssignmentView(UUID id, UUID priceListId, String priceListCode, String scope,
                                 UUID customerId, String customerName, UUID categoryId,
                                 String categoryName) {}

    public record ResolvedPriceView(UUID variantId, String sku, BigDecimal qty,
                                    BigDecimal unitPrice, String source) {}

    // ------------------------------------------------------------- quotations

    public record QuoteItemRequest(UUID variantId, BigDecimal qty, BigDecimal unitPrice,
                                   BigDecimal discountPercent) {}

    public record QuoteUpsertRequest(UUID customerId, LocalDate validUntil, String deliveryNotes,
                                     String paymentTerms, String internalNotes,
                                     List<QuoteItemRequest> items) {}

    public record QuoteItemView(UUID id, int lineNo, UUID variantId, String sku, String productName,
                                String sizeValue, String colorName, BigDecimal qty, BigDecimal unitPrice,
                                String priceSource, BigDecimal discountPercent, BigDecimal taxRatePercent,
                                BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
                                BigDecimal lineTotal) {}

    public record QuotationView(UUID id, String quoteNo, UUID customerId, String customerName,
                                String status, LocalDate validUntil, String deliveryNotes,
                                String paymentTerms, String internalNotes, UUID salespersonId,
                                String salespersonName, BigDecimal subtotal, BigDecimal discountTotal,
                                BigDecimal taxTotal, BigDecimal cgstTotal, BigDecimal sgstTotal,
                                BigDecimal igstTotal, BigDecimal grandTotal, UUID convertedOrderId,
                                String createdAt, long version, boolean canConvert,
                                List<QuoteItemView> items) {}

    // ----------------------------------------------------------------- orders

    public record OrderItemRequest(UUID variantId, BigDecimal qty, BigDecimal unitPrice,
                                   BigDecimal discountPercent, BigDecimal minQty) {}

    public record OrderUpsertRequest(UUID customerId, UUID warehouseId, UUID quotationId,
                                     UUID salespersonId, String deliveryAddress, String deliveryNotes,
                                     String paymentTerms, List<OrderItemRequest> items) {}

    public record OrderItemView(UUID id, int lineNo, UUID variantId, String sku, String productName,
                                String sizeValue, String colorName, BigDecimal qty, BigDecimal minQty,
                                BigDecimal unitPrice, String priceSource, boolean priceOverridden,
                                BigDecimal discountPercent, BigDecimal taxRatePercent,
                                BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst,
                                BigDecimal igst, BigDecimal lineTotal, BigDecimal reservedQty,
                                BigDecimal fulfilledQty, BigDecimal invoicedQty) {}

    public record OrderView(UUID id, String orderNo, UUID customerId, String customerName,
                            UUID warehouseId, String warehouseCode, String status, UUID quotationId,
                            String quotationNo, UUID salespersonId, String salespersonName,
                            String deliveryAddress, String deliveryNotes, String paymentTerms,
                            boolean creditException, BigDecimal subtotal, BigDecimal discountTotal,
                            BigDecimal taxTotal, BigDecimal cgstTotal, BigDecimal sgstTotal,
                            BigDecimal igstTotal, BigDecimal grandTotal, String cancelReason,
                            String createdAt, long version, List<OrderItemView> items) {}

    public record OrderListRow(UUID id, String orderNo, String customerName, String status,
                               BigDecimal grandTotal, String salespersonName, String createdAt) {}

    public record ReserveRequest(List<UUID> orderItemIds) {}

    public record FulfillLineRequest(UUID orderItemId, BigDecimal qty, UUID locationId) {}

    public record FulfillRequest(String notes, List<FulfillLineRequest> lines) {}

    public record FulfillmentView(UUID id, String fulfillmentNo, UUID orderId, String orderNo,
                                  String warehouseCode, String status, String notes,
                                  String fulfilledByName, String createdAt,
                                  List<FulfillmentItemView> items) {}

    public record FulfillmentItemView(UUID id, UUID orderItemId, String sku, String productName,
                                      BigDecimal qty, String locationCode) {}

    // --------------------------------------------------------------- invoices

    public record InvoiceItemView(UUID id, int lineNo, UUID orderItemId, UUID variantId, String sku,
                                  String productName, String sizeValue, String colorName, BigDecimal qty,
                                  BigDecimal unitPrice, BigDecimal discountPercent, BigDecimal taxRatePercent,
                                  BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst,
                                  BigDecimal igst, BigDecimal lineTotal) {}

    public record InvoiceView(UUID id, String invoiceNo, UUID customerId, String customerName,
                              String customerGstin, String billingAddress, String shippingAddress,
                              UUID orderId, String orderNo, String status, LocalDate invoiceDate,
                              LocalDate dueDate, String paymentTerms, BigDecimal subtotal,
                              BigDecimal discountTotal, BigDecimal taxTotal, BigDecimal cgstTotal,
                              BigDecimal sgstTotal, BigDecimal igstTotal, BigDecimal grandTotal,
                              BigDecimal paidTotal, BigDecimal creditNoteTotal, BigDecimal outstanding,
                              String paymentStatus, String createdAt, long version,
                              List<InvoiceItemView> items) {}

    public record InvoiceListRow(UUID id, String invoiceNo, String customerName, String status,
                                 String paymentStatus, LocalDate invoiceDate, LocalDate dueDate,
                                 BigDecimal grandTotal, BigDecimal outstanding) {}

    // ------------------------------------------------------------- receivables

    public record ReceiptCreateRequest(UUID customerId, BigDecimal amount, String method,
                                       String referenceNo, String txnId, String notes,
                                       LocalDate receiptDate) {}

    public record AllocationLine(UUID invoiceId, BigDecimal amount) {}

    public record AllocationRequest(List<AllocationLine> lines) {}

    public record AllocationView(UUID id, UUID invoiceId, String invoiceNo, BigDecimal amount,
                                 String allocatedByName, String allocatedAt) {}

    public record ReceiptView(UUID id, String receiptNo, UUID customerId, String customerName,
                              LocalDate receiptDate, BigDecimal amount, String method,
                              String referenceNo, String txnId, String status,
                              BigDecimal allocatedAmount, BigDecimal unallocatedAmount, String notes,
                              String recordedByName, String verifiedByName, String verifiedAt,
                              String reversedByName, String reversedAt, String reversalReason,
                              List<AllocationView> allocations) {}

    public record ReceiptListRow(UUID id, String receiptNo, String customerName, LocalDate receiptDate,
                                 BigDecimal amount, String method, String status,
                                 BigDecimal unallocatedAmount) {}

    public record OutstandingInvoiceRow(UUID invoiceId, String invoiceNo, LocalDate invoiceDate,
                                        LocalDate dueDate, BigDecimal grandTotal, BigDecimal paidTotal,
                                        BigDecimal creditNoteTotal, BigDecimal outstanding,
                                        String bucket) {}

    public record OutstandingView(UUID customerId, String customerCode, String businessName,
                                  BigDecimal creditLimit, String creditStatus, BigDecimal totalOutstanding,
                                  BigDecimal currentDue, BigDecimal overdueAmount,
                                  BigDecimal availableCredit, BigDecimal unallocatedAdvances,
                                  String lastPaymentDate, String oldestOutstandingInvoice,
                                  List<OutstandingInvoiceRow> invoices) {}

    public record StatementRow(String date, String type, String reference, String description,
                               BigDecimal debit, BigDecimal credit, BigDecimal balance) {}

    public record StatementView(UUID customerId, String customerCode, String businessName,
                                String openingBalanceNote, BigDecimal closingBalance,
                                List<StatementRow> rows) {}

    // ----------------------------------------------------------------- returns

    public record WReturnLineRequest(UUID invoiceItemId, BigDecimal qty, String condition, String reasonCode) {}

    public record WReturnCreateRequest(String reason, List<WReturnLineRequest> lines) {}

    public record WReturnApproveRequest(String refundMethod, String refundReference) {}

    public record WReturnItemView(UUID id, UUID invoiceItemId, UUID variantId, String sku,
                                  String productName, BigDecimal qty, String condition,
                                  BigDecimal unitRate, String reasonCode) {}

    public record WReturnView(UUID id, String returnNo, UUID invoiceId, String invoiceNo,
                              String customerName, String status, String reason,
                              String refundMethod, String refundReference, BigDecimal refundAmount,
                              UUID creditNoteId, String creditNo, String requestedByName,
                              String approvedByName, String postedAt, long version,
                              List<WReturnItemView> items) {}

    public record WReturnListRow(UUID id, String returnNo, String invoiceNo, String customerName,
                                 String status, BigDecimal refundAmount, String createdAt) {}

    public record WReturnEligibilityRow(UUID invoiceItemId, UUID variantId, String sku,
                                        String productName, BigDecimal invoicedQty,
                                        BigDecimal alreadyReturnedQty, BigDecimal eligibleQty,
                                        BigDecimal unitPrice) {}

    public record CreditNoteView(UUID id, String creditNo, UUID invoiceId, String invoiceNo,
                                 UUID returnId, String returnNo, String customerName,
                                 BigDecimal amount, BigDecimal taxAdjustment, String status,
                                 String reason, String issuedByName, String issuedAt) {}
}
