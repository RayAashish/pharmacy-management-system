package com.raysi.pharmaflow.billing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "bill_payments")
public class BillPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bill_id", nullable = false)
    private @Nullable SalesBill bill;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_mode", nullable = false, length = 24)
    private PaymentMode paymentMode = PaymentMode.CASH;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "reference_no", nullable = false, length = 80)
    private String referenceNo = "";

    @Column(name = "tender_currency", nullable = false, length = 8)
    private String tenderCurrency = "NPR";

    @Column(name = "tender_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal tenderAmount = BigDecimal.ZERO;

    @Column(name = "exchange_rate_applied", nullable = false, precision = 10, scale = 4)
    private BigDecimal exchangeRateApplied = BigDecimal.ONE;

    @Column(name = "change_given_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal changeGivenAmount = BigDecimal.ZERO;

    @Column(name = "change_given_currency", nullable = false, length = 8)
    private String changeGivenCurrency = "NPR";

    public BillPayment() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable SalesBill getBill() { return bill; }
    public void setBill(@Nullable SalesBill bill) { this.bill = bill; }
    public PaymentMode getPaymentMode() { return paymentMode; }
    public void setPaymentMode(PaymentMode paymentMode) { this.paymentMode = paymentMode; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public String getTenderCurrency() { return tenderCurrency; }
    public void setTenderCurrency(String tenderCurrency) { this.tenderCurrency = tenderCurrency; }
    public BigDecimal getTenderAmount() { return tenderAmount; }
    public void setTenderAmount(BigDecimal tenderAmount) { this.tenderAmount = tenderAmount; }
    public BigDecimal getExchangeRateApplied() { return exchangeRateApplied; }
    public void setExchangeRateApplied(BigDecimal exchangeRateApplied) { this.exchangeRateApplied = exchangeRateApplied; }
    public BigDecimal getChangeGivenAmount() { return changeGivenAmount; }
    public void setChangeGivenAmount(BigDecimal changeGivenAmount) { this.changeGivenAmount = changeGivenAmount; }
    public String getChangeGivenCurrency() { return changeGivenCurrency; }
    public void setChangeGivenCurrency(String changeGivenCurrency) { this.changeGivenCurrency = changeGivenCurrency; }
}
