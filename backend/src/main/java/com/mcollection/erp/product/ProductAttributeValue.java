package com.mcollection.erp.product;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** Product-level dynamic attribute value (exactly one of the value columns is set). */
@Entity
@Table(name = "product_attribute_values")
public class ProductAttributeValue extends BaseEntity {

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "attribute_id", nullable = false)
    private UUID attributeId;

    @Column(name = "value_text", columnDefinition = "text")
    private String valueText;

    @Column(name = "value_number", columnDefinition = "numeric(19,4)")
    private java.math.BigDecimal valueNumber;

    @Column(name = "value_bool")
    private Boolean valueBool;

    @Column(name = "value_date")
    private java.time.LocalDate valueDate;

    @Column(name = "option_id")
    private UUID optionId;

    public UUID getProductId() { return productId; }
    public void setProductId(UUID productId) { this.productId = productId; }
    public UUID getAttributeId() { return attributeId; }
    public void setAttributeId(UUID attributeId) { this.attributeId = attributeId; }
    public String getValueText() { return valueText; }
    public void setValueText(String valueText) { this.valueText = valueText; }
    public java.math.BigDecimal getValueNumber() { return valueNumber; }
    public void setValueNumber(java.math.BigDecimal valueNumber) { this.valueNumber = valueNumber; }
    public Boolean getValueBool() { return valueBool; }
    public void setValueBool(Boolean valueBool) { this.valueBool = valueBool; }
    public java.time.LocalDate getValueDate() { return valueDate; }
    public void setValueDate(java.time.LocalDate valueDate) { this.valueDate = valueDate; }
    public UUID getOptionId() { return optionId; }
    public void setOptionId(UUID optionId) { this.optionId = optionId; }
}
