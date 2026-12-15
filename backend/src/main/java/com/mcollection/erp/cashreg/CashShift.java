package com.mcollection.erp.cashreg;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Cash register shift. A CLOSED shift is immutable history. */
@Entity
@Table(name = "cash_register_shifts")
public class CashShift extends VersionedEntity {

    public static final String ST_OPEN = "OPEN";
    public static final String ST_CLOSED = "CLOSED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "terminal_id", nullable = false)
    private UUID terminalId;

    @Column(name = "cashier_id", nullable = false)
    private UUID cashierId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = ST_OPEN;

    @Column(name = "opening_cash", nullable = false, precision = 19, scale = 4)
    private BigDecimal openingCash = BigDecimal.ZERO;

    @Column(name = "opening_notes", length = 300)
    private String openingNotes;

    @Column(name = "opened_at", nullable = false)
    private OffsetDateTime openedAt = OffsetDateTime.now();

    @Column(name = "expected_cash", precision = 19, scale = 4)
    private BigDecimal expectedCash;

    @Column(name = "counted_cash", precision = 19, scale = 4)
    private BigDecimal countedCash;

    @Column(name = "cash_variance", precision = 19, scale = 4)
    private BigDecimal cashVariance;

    @Column(name = "cash_sales_total", precision = 19, scale = 4)
    private BigDecimal cashSalesTotal;

    @Column(name = "upi_total", precision = 19, scale = 4)
    private BigDecimal upiTotal;

    @Column(name = "card_total", precision = 19, scale = 4)
    private BigDecimal cardTotal;

    @Column(name = "refund_total", precision = 19, scale = 4)
    private BigDecimal refundTotal = BigDecimal.ZERO;

    @Column(name = "closing_notes", length = 300)
    private String closingNotes;

    @Column(name = "approval_required", nullable = false)
    private boolean approvalRequired;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getTerminalId() { return terminalId; }
    public void setTerminalId(UUID terminalId) { this.terminalId = terminalId; }
    public UUID getCashierId() { return cashierId; }
    public void setCashierId(UUID cashierId) { this.cashierId = cashierId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getOpeningCash() { return openingCash; }
    public void setOpeningCash(BigDecimal openingCash) { this.openingCash = openingCash; }
    public String getOpeningNotes() { return openingNotes; }
    public void setOpeningNotes(String openingNotes) { this.openingNotes = openingNotes; }
    public OffsetDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(OffsetDateTime openedAt) { this.openedAt = openedAt; }
    public BigDecimal getExpectedCash() { return expectedCash; }
    public void setExpectedCash(BigDecimal expectedCash) { this.expectedCash = expectedCash; }
    public BigDecimal getCountedCash() { return countedCash; }
    public void setCountedCash(BigDecimal countedCash) { this.countedCash = countedCash; }
    public BigDecimal getCashVariance() { return cashVariance; }
    public void setCashVariance(BigDecimal cashVariance) { this.cashVariance = cashVariance; }
    public BigDecimal getCashSalesTotal() { return cashSalesTotal; }
    public void setCashSalesTotal(BigDecimal cashSalesTotal) { this.cashSalesTotal = cashSalesTotal; }
    public BigDecimal getUpiTotal() { return upiTotal; }
    public void setUpiTotal(BigDecimal upiTotal) { this.upiTotal = upiTotal; }
    public BigDecimal getCardTotal() { return cardTotal; }
    public void setCardTotal(BigDecimal cardTotal) { this.cardTotal = cardTotal; }
    public BigDecimal getRefundTotal() { return refundTotal; }
    public void setRefundTotal(BigDecimal refundTotal) { this.refundTotal = refundTotal; }
    public String getClosingNotes() { return closingNotes; }
    public void setClosingNotes(String closingNotes) { this.closingNotes = closingNotes; }
    public boolean isApprovalRequired() { return approvalRequired; }
    public void setApprovalRequired(boolean approvalRequired) { this.approvalRequired = approvalRequired; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID approvedBy) { this.approvedBy = approvedBy; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime approvedAt) { this.approvedAt = approvedAt; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(OffsetDateTime closedAt) { this.closedAt = closedAt; }
}
