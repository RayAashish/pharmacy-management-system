package com.raysi.pharmaflow.customer.model;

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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "customer_credit_payments")
public class CustomerCreditPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId = 0L;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "payment_mode", nullable = false, length = 30)
    private String paymentMode = "CASH";

    @Column(name = "transaction_type", nullable = false, length = 30)
    private String transactionType = "REPAYMENT";

    @Column(name = "reference_no", nullable = false, length = 80)
    private String referenceNo = "";

    @Column(name = "notes", nullable = false, length = 300)
    private String notes = "";

    @Column(name = "received_by", nullable = false, length = 64)
    private String receivedBy = "";

    @Column(name = "terminal_id")
    private @Nullable Long terminalId;

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "terminal_display_name", nullable = false, length = 100)
    private String terminalDisplayName = "";

    @Column(name = "client_mutation_id", length = 120)
    private @Nullable String clientMutationId;

    @Column(name = "settlement_group_id")
    private @Nullable UUID settlementGroupId;

    @Column(name = "cheque_date")
    private @Nullable LocalDate chequeDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public CustomerCreditPayment() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }
    public String getTransactionType() { return transactionType; }
    public void setTransactionType(String transactionType) { this.transactionType = transactionType; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getReceivedBy() { return receivedBy; }
    public void setReceivedBy(String receivedBy) { this.receivedBy = receivedBy; }
    public @Nullable Long getTerminalId() { return terminalId; }
    public void setTerminalId(@Nullable Long terminalId) { this.terminalId = terminalId; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getTerminalDisplayName() { return terminalDisplayName; }
    public void setTerminalDisplayName(String terminalDisplayName) { this.terminalDisplayName = terminalDisplayName; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public @Nullable String getClientMutationId() { return clientMutationId; }
    public void setClientMutationId(@Nullable String clientMutationId) { this.clientMutationId = clientMutationId; }
    public @Nullable UUID getSettlementGroupId() { return settlementGroupId; }
    public void setSettlementGroupId(@Nullable UUID settlementGroupId) { this.settlementGroupId = settlementGroupId; }
    public @Nullable LocalDate getChequeDate() { return chequeDate; }
    public void setChequeDate(@Nullable LocalDate chequeDate) { this.chequeDate = chequeDate; }
}
