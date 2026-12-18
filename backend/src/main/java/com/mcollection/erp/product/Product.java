package com.mcollection.erp.product;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Product master. A product is a catalogue item — NOT a sellable unit.
 * Sellable identities are product_variants. Shoe/clothing characteristics
 * beyond the core columns are dynamic attribute values.
 */
@Entity
@Table(name = "products")
public class Product extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 20)
    private String type = "GENERAL"; // SHOES | CLOTHING | GENERAL

    @Column(nullable = false, length = 60)
    private String code;

    @Column(name = "article_no", length = 60)
    private String articleNo;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "brand_id")
    private UUID brandId;

    @Column(length = 20)
    private String origin; // CHINA | INDIA

    @Column(name = "model_name", length = 160)
    private String modelName;

    @Column(name = "quality_grade", length = 80)
    private String qualityGrade;

    @Column(name = "packaging_default", length = 20)
    private String packagingDefault; // BOX | WITHOUT_BOX

    @Column(name = "hsn_code", length = 20)
    private String hsnCode;

    @Column(nullable = false, length = 20)
    private String status = "DRAFT"; // DRAFT | ACTIVE | ARCHIVED

    @Column(name = "main_image_id")
    private UUID mainImageId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getArticleNo() { return articleNo; }
    public void setArticleNo(String articleNo) { this.articleNo = articleNo; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }
    public UUID getBrandId() { return brandId; }
    public void setBrandId(UUID brandId) { this.brandId = brandId; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public String getQualityGrade() { return qualityGrade; }
    public void setQualityGrade(String qualityGrade) { this.qualityGrade = qualityGrade; }
    public String getPackagingDefault() { return packagingDefault; }
    public void setPackagingDefault(String packagingDefault) { this.packagingDefault = packagingDefault; }
    public String getHsnCode() { return hsnCode; }
    public void setHsnCode(String hsnCode) { this.hsnCode = hsnCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public UUID getMainImageId() { return mainImageId; }
    public void setMainImageId(UUID mainImageId) { this.mainImageId = mainImageId; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID updatedBy) { this.updatedBy = updatedBy; }
}
