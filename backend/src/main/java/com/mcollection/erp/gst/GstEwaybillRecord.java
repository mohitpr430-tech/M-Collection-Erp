package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/** E-way bill lifecycle; EWB numbers ONLY from a stored portal response. */
@Entity
@Table(name = "gst_ewaybill_records")
public class GstEwaybillRecord extends VersionedEntity {

    public static final String ST_NOT_CONFIGURED = "NOT_CONFIGURED";
    public static final String ST_ELIGIBLE = "ELIGIBLE";
    public static final String ST_REQUESTED = "REQUESTED";
    public static final String ST_GENERATED = "GENERATED";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_CANCELLED = "CANCELLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source_type", length = 40)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "doc_type", length = 20)
    private String docType;

    @Column(name = "doc_no", length = 40)
    private String docNo;

    @Column(name = "doc_date")
    private LocalDate docDate;

    @Column(name = "from_gstin", length = 15)
    private String fromGstin;

    @Column(name = "from_location", length = 200)
    private String fromLocation;

    @Column(name = "to_gstin", length = 15)
    private String toGstin;

    @Column(name = "to_location", length = 200)
    private String toLocation;

    @Column(name = "goods_description", length = 200)
    private String goodsDescription;

    @Column(length = 8)
    private String hsn;

    @Column(precision = 14, scale = 4)
    private BigDecimal qty;

    @Column(precision = 18, scale = 4)
    private BigDecimal value;

    @Column(name = "transporter_id", length = 20)
    private String transporterId;

    @Column(name = "transport_mode", length = 20)
    private String transportMode;

    @Column(name = "vehicle_no", length = 20)
    private String vehicleNo;

    @Column(name = "distance_km")
    private Integer distanceKm;

    @Column(name = "validity_until")
    private OffsetDateTime validityUntil;

    @Column(nullable = false, length = 20)
    private String status = ST_NOT_CONFIGURED;

    @Column(name = "ewb_no", length = 20)
    private String ewbNo;

    @Column(name = "generated_at")
    private OffsetDateTime generatedAt;

    @Column(name = "error_message", length = 400)
    private String errorMessage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "portal_response", columnDefinition = "jsonb")
    private Map<String, Object> portalResponse;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getDocType() { return docType; }
    public void setDocType(String v) { this.docType = v; }
    public String getDocNo() { return docNo; }
    public void setDocNo(String v) { this.docNo = v; }
    public LocalDate getDocDate() { return docDate; }
    public void setDocDate(LocalDate v) { this.docDate = v; }
    public String getFromGstin() { return fromGstin; }
    public void setFromGstin(String v) { this.fromGstin = v; }
    public String getFromLocation() { return fromLocation; }
    public void setFromLocation(String v) { this.fromLocation = v; }
    public String getToGstin() { return toGstin; }
    public void setToGstin(String v) { this.toGstin = v; }
    public String getToLocation() { return toLocation; }
    public void setToLocation(String v) { this.toLocation = v; }
    public String getGoodsDescription() { return goodsDescription; }
    public void setGoodsDescription(String v) { this.goodsDescription = v; }
    public String getHsn() { return hsn; }
    public void setHsn(String v) { this.hsn = v; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }
    public BigDecimal getValue() { return value; }
    public void setValue(BigDecimal v) { this.value = v; }
    public String getTransporterId() { return transporterId; }
    public void setTransporterId(String v) { this.transporterId = v; }
    public String getTransportMode() { return transportMode; }
    public void setTransportMode(String v) { this.transportMode = v; }
    public String getVehicleNo() { return vehicleNo; }
    public void setVehicleNo(String v) { this.vehicleNo = v; }
    public Integer getDistanceKm() { return distanceKm; }
    public void setDistanceKm(Integer v) { this.distanceKm = v; }
    public OffsetDateTime getValidityUntil() { return validityUntil; }
    public void setValidityUntil(OffsetDateTime v) { this.validityUntil = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getEwbNo() { return ewbNo; }
    public void setEwbNo(String v) { this.ewbNo = v; }
    public OffsetDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(OffsetDateTime v) { this.generatedAt = v; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String v) { this.errorMessage = v; }
    public Map<String, Object> getPortalResponse() { return portalResponse; }
    public void setPortalResponse(Map<String, Object> v) { this.portalResponse = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
