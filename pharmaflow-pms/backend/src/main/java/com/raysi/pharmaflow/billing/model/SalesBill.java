package com.raysi.pharmaflow.billing.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "sales_bills")
public class SalesBill {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "invoice_number", unique = true, length = 48)
    private @Nullable String invoiceNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BillStatus status = BillStatus.HELD;

    @Column(name = "terminal_id")
    private @Nullable Long terminalId;

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "terminal_display_name", nullable = false, length = 100)
    private String terminalDisplayName = "";

    @Column(name = "cashier_username", nullable = false, length = 64)
    private String cashierUsername = "";

    @Column(name = "customer_id")
    private @Nullable Long customerId;

    @Column(name = "customer_name", nullable = false, length = 160)
    private String customerName = "Walk-in Customer";

    @Column(name = "customer_phone", nullable = false, length = 40)
    private String customerPhone = "";

    @Column(name = "subtotal_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotalAmount = BigDecimal.ZERO;

    @Column(name = "line_discount_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineDiscountTotal = BigDecimal.ZERO;

    @Column(name = "bill_discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal billDiscountPercent = BigDecimal.ZERO;

    @Column(name = "bill_discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal billDiscountAmount = BigDecimal.ZERO;

    @Column(name = "taxable_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxableAmount = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "change_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal changeAmount = BigDecimal.ZERO;

    @Column(name = "change_given_currency", nullable = false, length = 8)
    private String changeGivenCurrency = "NPR";

    @Column(name = "change_given_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal changeGivenAmount = BigDecimal.ZERO;

    @Column(name = "hold_label", length = 120)
    private @Nullable String holdLabel;

    @Column(name = "notes", nullable = false, length = 400)
    private String notes = "";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "held_controlled_metadata", columnDefinition = "jsonb")
    private @Nullable String heldControlledMetadata;

    @Column(name = "void_reason", length = 400)
    private @Nullable String voidReason;

    @Column(name = "voided_by", length = 64)
    private @Nullable String voidedBy;

    @Column(name = "voided_at")
    private @Nullable Instant voidedAt;

    @Column(name = "finalized_at")
    private @Nullable Instant finalizedAt;

    @Column(name = "client_mutation_id", length = 120)
    private @Nullable String clientMutationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @OneToMany(mappedBy = "bill", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @BatchSize(size = 50)
    private List<SalesBillItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "bill", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @BatchSize(size = 50)
    private List<BillPayment> payments = new ArrayList<>();

    public SalesBill() {}

    public void addItem(SalesBillItem item) {
        item.setBill(this);
        this.items.add(item);
    }

    public void addPayment(BillPayment payment) {
        payment.setBill(this);
        this.payments.add(payment);
    }

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(@Nullable String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public BillStatus getStatus() { return status; }
    public void setStatus(BillStatus status) { this.status = status; }
    public @Nullable Long getTerminalId() { return terminalId; }
    public void setTerminalId(@Nullable Long terminalId) { this.terminalId = terminalId; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getTerminalDisplayName() { return terminalDisplayName; }
    public void setTerminalDisplayName(String terminalDisplayName) { this.terminalDisplayName = terminalDisplayName; }
    public String getCashierUsername() { return cashierUsername; }
    public void setCashierUsername(String cashierUsername) { this.cashierUsername = cashierUsername; }
    public @Nullable Long getCustomerId() { return customerId; }
    public void setCustomerId(@Nullable Long customerId) { this.customerId = customerId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public BigDecimal getSubtotalAmount() { return subtotalAmount; }
    public void setSubtotalAmount(BigDecimal subtotalAmount) { this.subtotalAmount = subtotalAmount; }
    public BigDecimal getLineDiscountTotal() { return lineDiscountTotal; }
    public void setLineDiscountTotal(BigDecimal lineDiscountTotal) { this.lineDiscountTotal = lineDiscountTotal; }
    public BigDecimal getBillDiscountPercent() { return billDiscountPercent; }
    public void setBillDiscountPercent(BigDecimal billDiscountPercent) { this.billDiscountPercent = billDiscountPercent; }
    public BigDecimal getBillDiscountAmount() { return billDiscountAmount; }
    public void setBillDiscountAmount(BigDecimal billDiscountAmount) { this.billDiscountAmount = billDiscountAmount; }
    public BigDecimal getTaxableAmount() { return taxableAmount; }
    public void setTaxableAmount(BigDecimal taxableAmount) { this.taxableAmount = taxableAmount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
    public BigDecimal getGrandTotal() { return grandTotal; }
    public void setGrandTotal(BigDecimal grandTotal) { this.grandTotal = grandTotal; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public BigDecimal getChangeAmount() { return changeAmount; }
    public void setChangeAmount(BigDecimal changeAmount) { this.changeAmount = changeAmount; }
    public String getChangeGivenCurrency() { return changeGivenCurrency; }
    public void setChangeGivenCurrency(String changeGivenCurrency) { this.changeGivenCurrency = changeGivenCurrency; }
    public BigDecimal getChangeGivenAmount() { return changeGivenAmount; }
    public void setChangeGivenAmount(BigDecimal changeGivenAmount) { this.changeGivenAmount = changeGivenAmount; }
    public @Nullable String getHoldLabel() { return holdLabel; }
    public void setHoldLabel(@Nullable String holdLabel) { this.holdLabel = holdLabel; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public @Nullable String getHeldControlledMetadata() { return heldControlledMetadata; }
    public void setHeldControlledMetadata(@Nullable String heldControlledMetadata) { this.heldControlledMetadata = heldControlledMetadata; }
    public @Nullable String getVoidReason() { return voidReason; }
    public void setVoidReason(@Nullable String voidReason) { this.voidReason = voidReason; }
    public @Nullable String getVoidedBy() { return voidedBy; }
    public void setVoidedBy(@Nullable String voidedBy) { this.voidedBy = voidedBy; }
    public @Nullable Instant getVoidedAt() { return voidedAt; }
    public void setVoidedAt(@Nullable Instant voidedAt) { this.voidedAt = voidedAt; }
    public @Nullable Instant getFinalizedAt() { return finalizedAt; }
    public void setFinalizedAt(@Nullable Instant finalizedAt) { this.finalizedAt = finalizedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public List<SalesBillItem> getItems() { return items; }
    public List<BillPayment> getPayments() { return payments; }
    public @Nullable String getClientMutationId() { return clientMutationId; }
    public void setClientMutationId(@Nullable String clientMutationId) { this.clientMutationId = clientMutationId; }
}
