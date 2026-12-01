package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "supplier_ledger_entries")
public class SupplierLedgerEntry {

    @Id
    private UUID id = UUID.randomUUID();

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId = 0L;

    @Column(name = "purchase_invoice_id")
    private @Nullable Long purchaseInvoiceId;

    @Column(name = "supplier_return_id")
    private @Nullable Long supplierReturnId;

    @Column(name = "entry_type", nullable = false, length = 30)
    private String entryType = "PURCHASE_CREDIT_DEBIT";

    @Column(name = "reference_number", nullable = false, length = 80)
    private String referenceNumber = "";

    @Column(name = "payment_mode", length = 30)
    private @Nullable String paymentMode;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "running_payable_balance", nullable = false, precision = 14, scale = 2)
    private BigDecimal runningPayableBalance = BigDecimal.ZERO;

    @Column(name = "notes", columnDefinition = "TEXT")
    private @Nullable String notes;

    @Column(name = "recorded_by_username", nullable = false, length = 100)
    private String recordedByUsername = "";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public SupplierLedgerEntry() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public @Nullable Long getPurchaseInvoiceId() { return purchaseInvoiceId; }
    public void setPurchaseInvoiceId(@Nullable Long purchaseInvoiceId) { this.purchaseInvoiceId = purchaseInvoiceId; }
    public @Nullable Long getSupplierReturnId() { return supplierReturnId; }
    public void setSupplierReturnId(@Nullable Long supplierReturnId) { this.supplierReturnId = supplierReturnId; }
    public String getEntryType() { return entryType; }
    public void setEntryType(String entryType) { this.entryType = entryType; }
    public String getReferenceNumber() { return referenceNumber; }
    public void setReferenceNumber(String referenceNumber) { this.referenceNumber = referenceNumber; }
    public @Nullable String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(@Nullable String paymentMode) { this.paymentMode = paymentMode; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getRunningPayableBalance() { return runningPayableBalance; }
    public void setRunningPayableBalance(BigDecimal runningPayableBalance) { this.runningPayableBalance = runningPayableBalance; }
    public @Nullable String getNotes() { return notes; }
    public void setNotes(@Nullable String notes) { this.notes = notes; }
    public String getRecordedByUsername() { return recordedByUsername; }
    public void setRecordedByUsername(String recordedByUsername) { this.recordedByUsername = recordedByUsername; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
