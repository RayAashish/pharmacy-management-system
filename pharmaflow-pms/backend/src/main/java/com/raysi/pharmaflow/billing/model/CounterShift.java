package com.raysi.pharmaflow.billing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "counter_shifts")
public class CounterShift {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "shift_number", nullable = false, length = 40)
    private String shiftNumber = "";

    @Column(name = "terminal_id", nullable = false)
    private Long terminalId = 0L;

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "terminal_display_name", nullable = false, length = 100)
    private String terminalDisplayName = "";

    @Column(name = "opened_by_username", nullable = false, length = 64)
    private String openedByUsername = "";

    @Column(name = "closed_by_username", length = 64)
    private @Nullable String closedByUsername;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "opening_cash_float", nullable = false, precision = 12, scale = 2)
    private BigDecimal openingCashFloat = BigDecimal.ZERO;

    @Column(name = "expected_cash", nullable = false, precision = 12, scale = 2)
    private BigDecimal expectedCash = BigDecimal.ZERO;

    @Column(name = "counted_cash", precision = 12, scale = 2)
    private @Nullable BigDecimal countedCash;

    @Column(name = "cash_variance", precision = 12, scale = 2)
    private @Nullable BigDecimal cashVariance;

    @Column(name = "cash_sales_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashSalesTotal = BigDecimal.ZERO;

    @Column(name = "qr_sales_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal qrSalesTotal = BigDecimal.ZERO;

    @Column(name = "card_sales_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal cardSalesTotal = BigDecimal.ZERO;

    @Column(name = "credit_sales_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditSalesTotal = BigDecimal.ZERO;

    @Column(name = "cash_refunds_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashRefundsTotal = BigDecimal.ZERO;

    @Column(name = "credit_repayments_cash_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditRepaymentsCashTotal = BigDecimal.ZERO;

    @Column(name = "opening_inr_float", nullable = false, precision = 14, scale = 2)
    private BigDecimal openingInrFloat = BigDecimal.ZERO;

    @Column(name = "expected_inr_cash", nullable = false, precision = 14, scale = 2)
    private BigDecimal expectedInrCash = BigDecimal.ZERO;

    @Column(name = "counted_inr_cash", precision = 14, scale = 2)
    private @Nullable BigDecimal countedInrCash;

    @Column(name = "inr_cash_variance", precision = 14, scale = 2)
    private @Nullable BigDecimal inrCashVariance;

    @Column(name = "inr_cash_received_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal inrCashReceivedTotal = BigDecimal.ZERO;

    @Column(name = "inr_change_returned_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal inrChangeReturnedTotal = BigDecimal.ZERO;

    @Column(name = "notes", nullable = false, length = 400)
    private String notes = "";

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt = Instant.now();

    @Column(name = "closed_at")
    private @Nullable Instant closedAt;

    public CounterShift() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getShiftNumber() { return shiftNumber; }
    public void setShiftNumber(String shiftNumber) { this.shiftNumber = shiftNumber; }
    public Long getTerminalId() { return terminalId; }
    public void setTerminalId(Long terminalId) { this.terminalId = terminalId; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getTerminalDisplayName() { return terminalDisplayName; }
    public void setTerminalDisplayName(String terminalDisplayName) { this.terminalDisplayName = terminalDisplayName; }
    public String getOpenedByUsername() { return openedByUsername; }
    public void setOpenedByUsername(String openedByUsername) { this.openedByUsername = openedByUsername; }
    public @Nullable String getClosedByUsername() { return closedByUsername; }
    public void setClosedByUsername(@Nullable String closedByUsername) { this.closedByUsername = closedByUsername; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getOpeningCashFloat() { return openingCashFloat; }
    public void setOpeningCashFloat(BigDecimal openingCashFloat) { this.openingCashFloat = openingCashFloat; }
    public BigDecimal getExpectedCash() { return expectedCash; }
    public void setExpectedCash(BigDecimal expectedCash) { this.expectedCash = expectedCash; }
    public @Nullable BigDecimal getCountedCash() { return countedCash; }
    public void setCountedCash(@Nullable BigDecimal countedCash) { this.countedCash = countedCash; }
    public @Nullable BigDecimal getCashVariance() { return cashVariance; }
    public void setCashVariance(@Nullable BigDecimal cashVariance) { this.cashVariance = cashVariance; }
    public BigDecimal getCashSalesTotal() { return cashSalesTotal; }
    public void setCashSalesTotal(BigDecimal cashSalesTotal) { this.cashSalesTotal = cashSalesTotal; }
    public BigDecimal getQrSalesTotal() { return qrSalesTotal; }
    public void setQrSalesTotal(BigDecimal qrSalesTotal) { this.qrSalesTotal = qrSalesTotal; }
    public BigDecimal getCardSalesTotal() { return cardSalesTotal; }
    public void setCardSalesTotal(BigDecimal cardSalesTotal) { this.cardSalesTotal = cardSalesTotal; }
    public BigDecimal getCreditSalesTotal() { return creditSalesTotal; }
    public void setCreditSalesTotal(BigDecimal creditSalesTotal) { this.creditSalesTotal = creditSalesTotal; }
    public BigDecimal getCashRefundsTotal() { return cashRefundsTotal; }
    public void setCashRefundsTotal(BigDecimal cashRefundsTotal) { this.cashRefundsTotal = cashRefundsTotal; }
    public BigDecimal getCreditRepaymentsCashTotal() { return creditRepaymentsCashTotal; }
    public void setCreditRepaymentsCashTotal(BigDecimal creditRepaymentsCashTotal) { this.creditRepaymentsCashTotal = creditRepaymentsCashTotal; }
    public BigDecimal getOpeningInrFloat() { return openingInrFloat; }
    public void setOpeningInrFloat(BigDecimal openingInrFloat) { this.openingInrFloat = openingInrFloat; }
    public BigDecimal getExpectedInrCash() { return expectedInrCash; }
    public void setExpectedInrCash(BigDecimal expectedInrCash) { this.expectedInrCash = expectedInrCash; }
    public @Nullable BigDecimal getCountedInrCash() { return countedInrCash; }
    public void setCountedInrCash(@Nullable BigDecimal countedInrCash) { this.countedInrCash = countedInrCash; }
    public @Nullable BigDecimal getInrCashVariance() { return inrCashVariance; }
    public void setInrCashVariance(@Nullable BigDecimal inrCashVariance) { this.inrCashVariance = inrCashVariance; }
    public BigDecimal getInrCashReceivedTotal() { return inrCashReceivedTotal; }
    public void setInrCashReceivedTotal(BigDecimal inrCashReceivedTotal) { this.inrCashReceivedTotal = inrCashReceivedTotal; }
    public BigDecimal getInrChangeReturnedTotal() { return inrChangeReturnedTotal; }
    public void setInrChangeReturnedTotal(BigDecimal inrChangeReturnedTotal) { this.inrChangeReturnedTotal = inrChangeReturnedTotal; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getOpenedAt() { return openedAt; }
    public void setOpenedAt(Instant openedAt) { this.openedAt = openedAt; }
    public @Nullable Instant getClosedAt() { return closedAt; }
    public void setClosedAt(@Nullable Instant closedAt) { this.closedAt = closedAt; }
}
