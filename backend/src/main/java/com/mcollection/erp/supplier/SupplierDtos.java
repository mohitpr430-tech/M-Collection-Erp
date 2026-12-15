package com.mcollection.erp.supplier;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Supplier request/response payloads. */
public final class SupplierDtos {
    private SupplierDtos() {}

    public record ContactRequest(String name, String designation, String mobile,
                                 String whatsapp, String email, Boolean primary) {}

    public record AddressRequest(@NotBlank String label, @NotBlank String addressLine,
                                 String city, String state, @NotBlank String country, String pincode,
                                 Boolean defaultAddress) {}

    public record CreateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Pattern(regexp = "MANUFACTURER|WHOLESALER|DISTRIBUTOR|IMPORTER") String supplierType,
            @NotBlank @Pattern(regexp = "CHINA|INDIA|OTHER") String origin,
            String contactPerson, String mobile, String whatsapp, String email,
            String addressLine, String city, String state, @NotBlank String country,
            String gstin, String pan, String paymentTerms,
            BigDecimal creditLimit, BigDecimal openingBalance, String notes,
            List<ContactRequest> contacts, List<AddressRequest> addresses) {}

    public record UpdateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank String supplierType,
            @NotBlank String origin,
            String contactPerson, String mobile, String whatsapp, String email,
            String addressLine, String city, String state, @NotBlank String country,
            String gstin, String pan, String paymentTerms,
            BigDecimal creditLimit, String notes,
            List<ContactRequest> contacts, List<AddressRequest> addresses) {}

    public record ContactView(UUID id, String name, String designation, String mobile,
                              String whatsapp, String email, boolean primary) {}

    public record AddressView(UUID id, String label, String addressLine, String city,
                              String state, String country, String pincode, boolean defaultAddress) {}

    public record DocumentView(UUID id, String docType, String fileName, String mimeType,
                               long sizeBytes, OffsetDateTime createdAt) {}

    public record View(UUID id, String code, String name, String supplierType, String origin,
                       String contactPerson, String mobile, String whatsapp, String email,
                       String addressLine, String city, String state, String country,
                       String gstin, String pan, String paymentTerms,
                       BigDecimal creditLimit, BigDecimal openingBalance, String notes,
                       String status, OffsetDateTime archivedAt, long version,
                       List<ContactView> contacts, List<AddressView> addresses) {}

    public record PurchaseHistoryRow(String docType, String docNo, String status,
                                     LocalDate docDate, BigDecimal amount, UUID docId) {}

    public record HistoryPage(List<PurchaseHistoryRow> content, long totalElements,
                              int page, int size) {}

    public record OutstandingView(UUID supplierId, String supplierCode, String supplierName,
                                  BigDecimal openingBalance, BigDecimal balanceLedgerTotal,
                                  BigDecimal outstanding, BigDecimal openInvoiceTotal,
                                  List<Map<String, Object>> openInvoices) {}
}
