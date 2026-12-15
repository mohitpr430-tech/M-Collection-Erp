package com.mcollection.erp.landedcost;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Landed-cost component (freight, customs, insurance...) against one purchase order. */
@Entity
@Table(name = "purchase_charges")
public class PurchaseCharge extends VersionedEntity {

    public static final String ST_PENDING = "PENDING";
    public static final String ST_ALLOCATED = "ALLOCATED";
    public static final String ST_POSTED = "POSTED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "charge_no", nullable = false, length = 40)
    private String chargeNo;

    @Column(name = "applies_to_po_id", nullable = false)
    private UUID appliesToPoId;

    @Column(name = "charge_type", nullable = false, length = 30)
    private String chargeType;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, columnDefinition = "char(3)")
    private String currency = "INR";

    @Column(name = "invoice_ref", length = 80)
    private String invoiceRef;

    @Column(name = "charge_date", nullable = false)
    private LocalDate chargeDate = LocalDate.now();

    @Column(name = "allocation_method", length = 20)
    private String allocationMethod;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_PENDING;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getChargeNo() { return chargeNo; }
    public void setChargeNo(String chargeNo) { this.chargeNo = chargeNo; }
    public UUID getAppliesToPoId() { return appliesToPoId; }
    public void setAppliesToPoId(UUID appliesToPoId) { this.appliesToPoId = appliesToPoId; }
    public String getChargeType() { return chargeType; }
    public void setChargeType(String chargeType) { this.chargeType = chargeType; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getInvoiceRef() { return invoiceRef; }
    public void setInvoiceRef(String invoiceRef) { this.invoiceRef = invoiceRef; }
    public LocalDate getChargeDate() { return chargeDate; }
    public void setChargeDate(LocalDate chargeDate) { this.chargeDate = chargeDate; }
    public String getAllocationMethod() { return allocationMethod; }
    public void setAllocationMethod(String allocationMethod) { this.allocationMethod = allocationMethod; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID postedBy) { this.postedBy = postedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime postedAt) { this.postedAt = postedAt; }
}
