package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "supplier_settlement_splits")
public class SupplierSettlementSplit {

    @Id
    private UUID id = UUID.randomUUID();

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId = 0L;

    @Column(name = "settlement_group_id", nullable = false)
    private UUID settlementGroupId = UUID.randomUUID();

    @Column(name = "ledger_entry_id")
    private @Nullable UUID ledgerEntryId;

    @Column(name = "payment_mode", nullable = false, length = 32)
    private String paymentMode = "CASH";

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "reference_number", length = 120)
    private @Nullable String referenceNumber;

    @Column(name = "cheque_date")
    private @Nullable LocalDate chequeDate;

    @Column(name = "notes", columnDefinition = "text")
    private @Nullable String notes;

    @Column(name = "paid_at", nullable = false)
    private Instant paidAt = Instant.now();

    @Column(name = "recorded_by_username", nullable = false, length = 100)
    private String recordedByUsername = "";

    public SupplierSettlementSplit() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public UUID getSettlementGroupId() { return settlementGroupId; }
    public void setSettlementGroupId(UUID settlementGroupId) { this.settlementGroupId = settlementGroupId; }
    public @Nullable UUID getLedgerEntryId() { return ledgerEntryId; }
    public void setLedgerEntryId(@Nullable UUID ledgerEntryId) { this.ledgerEntryId = ledgerEntryId; }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public @Nullable String getReferenceNumber() { return referenceNumber; }
    public void setReferenceNumber(@Nullable String referenceNumber) { this.referenceNumber = referenceNumber; }
    public @Nullable LocalDate getChequeDate() { return chequeDate; }
    public void setChequeDate(@Nullable LocalDate chequeDate) { this.chequeDate = chequeDate; }
    public @Nullable String getNotes() { return notes; }
    public void setNotes(@Nullable String notes) { this.notes = notes; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
    public String getRecordedByUsername() { return recordedByUsername; }
    public void setRecordedByUsername(String recordedByUsername) { this.recordedByUsername = recordedByUsername; }
}
