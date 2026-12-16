package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** B2B customer master (Phase 5 — first customer table in the ERP). */
@Entity
@Table(name = "customers")
public class Customer extends VersionedEntity {

    public static final String ST_ACTIVE = "ACTIVE";
    public static final String ST_INACTIVE = "INACTIVE";
    public static final String ST_ON_HOLD = "ON_HOLD";
    public static final String ST_BLOCKED = "BLOCKED";

    public static final String CR_NOT_ENABLED = "NOT_ENABLED";
    public static final String CR_ACTIVE = "ACTIVE";
    public static final String CR_ON_HOLD = "ON_HOLD";
    public static final String CR_SUSPENDED = "SUSPENDED";
    public static final String CR_BLOCKED = "BLOCKED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;

    @Column(name = "contact_person", length = 120)
    private String contactPerson;

    @Column(name = "mobile", nullable = false, length = 40)
    private String mobile;

    @Column(name = "alt_mobile", length = 40)
    private String altMobile;

    @Column(name = "email", length = 160)
    private String email;

    @Column(name = "billing_address", length = 400)
    private String billingAddress;

    @Column(name = "shipping_address", length = 400)
    private String shippingAddress;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "pincode", length = 16)
    private String pincode;

    @Column(name = "gstin", length = 20)
    private String gstin;

    @Column(name = "pan", length = 20)
    private String pan;

    @Column(name = "business_type", length = 60)
    private String businessType;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "salesperson_id")
    private UUID salespersonId;

    @Column(name = "credit_limit", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditLimit = BigDecimal.ZERO;

    @Column(name = "credit_period_days", nullable = false)
    private int creditPeriodDays;

    @Column(name = "credit_status", nullable = false, length = 20)
    private String creditStatus = CR_NOT_ENABLED;

    @Column(name = "payment_terms", length = 200)
    private String paymentTerms;

    @Column(name = "default_price_list_id")
    private UUID defaultPriceListId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_ACTIVE;

    @Column(name = "internal_notes", length = 1000)
    private String internalNotes;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String v) { this.businessName = v; }
    public String getContactPerson() { return contactPerson; }
    public void setContactPerson(String v) { this.contactPerson = v; }
    public String getMobile() { return mobile; }
    public void setMobile(String v) { this.mobile = v; }
    public String getAltMobile() { return altMobile; }
    public void setAltMobile(String v) { this.altMobile = v; }
    public String getEmail() { return email; }
    public void setEmail(String v) { this.email = v; }
    public String getBillingAddress() { return billingAddress; }
    public void setBillingAddress(String v) { this.billingAddress = v; }
    public String getShippingAddress() { return shippingAddress; }
    public void setShippingAddress(String v) { this.shippingAddress = v; }
    public String getState() { return state; }
    public void setState(String v) { this.state = v; }
    public String getCity() { return city; }
    public void setCity(String v) { this.city = v; }
    public String getPincode() { return pincode; }
    public void setPincode(String v) { this.pincode = v; }
    public String getGstin() { return gstin; }
    public void setGstin(String v) { this.gstin = v == null || v.isBlank() ? null : v.trim().toUpperCase(); }
    public String getPan() { return pan; }
    public void setPan(String v) { this.pan = v == null || v.isBlank() ? null : v.trim().toUpperCase(); }
    public String getBusinessType() { return businessType; }
    public void setBusinessType(String v) { this.businessType = v; }
    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID v) { this.categoryId = v; }
    public UUID getSalespersonId() { return salespersonId; }
    public void setSalespersonId(UUID v) { this.salespersonId = v; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public void setCreditLimit(BigDecimal v) { this.creditLimit = v; }
    public int getCreditPeriodDays() { return creditPeriodDays; }
    public void setCreditPeriodDays(int v) { this.creditPeriodDays = v; }
    public String getCreditStatus() { return creditStatus; }
    public void setCreditStatus(String v) { this.creditStatus = v; }
    public String getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(String v) { this.paymentTerms = v; }
    public UUID getDefaultPriceListId() { return defaultPriceListId; }
    public void setDefaultPriceListId(UUID v) { this.defaultPriceListId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getInternalNotes() { return internalNotes; }
    public void setInternalNotes(String v) { this.internalNotes = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
