package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "purchase_invoices")
public class PurchaseInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId = 0L;

    @Column(name = "invoice_number", nullable = false, length = 80)
    private String invoiceNumber = "";

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate = LocalDate.now();

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "entered_by_username", nullable = false, length = 64)
    private String enteredByUsername = "";

    @Column(name = "notes", nullable = false, length = 400)
    private String notes = "";

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "payment_status", nullable = false, length = 24)
    private String paymentStatus = "UNPAID_CREDIT";

    @Column(name = "payment_mode", length = 30)
    private @Nullable String paymentMode;

    @Column(name = "amount_paid", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    @Column(name = "balance_payable", nullable = false, precision = 14, scale = 2)
    private BigDecimal balancePayable = BigDecimal.ZERO;

    @Column(name = "credit_days", nullable = false)
    private int creditDays = 30;

    @Column(name = "due_date")
    private @Nullable LocalDate dueDate;

    @Column(name = "payment_reference", length = 100)
    private @Nullable String paymentReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "purchaseInvoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PurchaseItem> items = new ArrayList<>();

    public PurchaseInvoice() {}

    public void addItem(PurchaseItem item) {
        item.setPurchaseInvoice(this);
        this.items.add(item);
    }

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getEnteredByUsername() { return enteredByUsername; }
    public void setEnteredByUsername(String enteredByUsername) { this.enteredByUsername = enteredByUsername; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }
    public @Nullable String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(@Nullable String paymentMode) { this.paymentMode = paymentMode; }
    public BigDecimal getAmountPaid() { return amountPaid; }
    public void setAmountPaid(BigDecimal amountPaid) { this.amountPaid = amountPaid; }
    public BigDecimal getBalancePayable() { return balancePayable; }
    public void setBalancePayable(BigDecimal balancePayable) { this.balancePayable = balancePayable; }
    public int getCreditDays() { return creditDays; }
    public void setCreditDays(int creditDays) { this.creditDays = creditDays; }
    public @Nullable LocalDate getDueDate() { return dueDate; }
    public void setDueDate(@Nullable LocalDate dueDate) { this.dueDate = dueDate; }
    public @Nullable String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(@Nullable String paymentReference) { this.paymentReference = paymentReference; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<PurchaseItem> getItems() { return items; }
}
