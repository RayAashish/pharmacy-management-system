package com.raysi.pharmaflow.billing.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "sales_returns")
public class SalesReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "return_number", nullable = false, length = 40)
    private String returnNumber = "";

    @Column(name = "original_bill_id")
    private @Nullable Long originalBillId;

    @Column(name = "original_invoice_number", length = 48)
    private @Nullable String originalInvoiceNumber;

    @Column(name = "terminal_id", nullable = false)
    private Long terminalId = 0L;

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "terminal_display_name", nullable = false, length = 100)
    private String terminalDisplayName = "";

    @Column(name = "processed_by_user_id", nullable = false)
    private Long processedByUserId = 0L;

    @Column(name = "processed_by_username", nullable = false, length = 64)
    private String processedByUsername = "";

    @Column(name = "customer_id")
    private @Nullable Long customerId;

    @Column(name = "customer_name", nullable = false, length = 160)
    private String customerName = "Walk-in Customer";

    @Column(name = "customer_phone", nullable = false, length = 40)
    private String customerPhone = "";

    @Column(name = "return_reason", nullable = false, length = 50)
    private String returnReason = "OTHER";

    @Column(name = "refund_mode", nullable = false, length = 40)
    private String refundMode = "CASH";

    @Column(name = "subtotal_refund", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotalRefund = BigDecimal.ZERO;

    @Column(name = "discount_reversed", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountReversed = BigDecimal.ZERO;

    @Column(name = "tax_refund", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxRefund = BigDecimal.ZERO;

    @Column(name = "net_refund_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal netRefundAmount = BigDecimal.ZERO;

    @Column(name = "supervisor_approved_by", length = 64)
    private @Nullable String supervisorApprovedBy;

    @Column(name = "notes", nullable = false, columnDefinition = "TEXT")
    private String notes = "";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "salesReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @BatchSize(size = 50)
    private List<SalesReturnItem> items = new ArrayList<>();

    public SalesReturn() {}

    public void addItem(SalesReturnItem item) {
        item.setSalesReturn(this);
        this.items.add(item);
    }

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getReturnNumber() { return returnNumber; }
    public void setReturnNumber(String returnNumber) { this.returnNumber = returnNumber; }
    public @Nullable Long getOriginalBillId() { return originalBillId; }
    public void setOriginalBillId(@Nullable Long originalBillId) { this.originalBillId = originalBillId; }
    public @Nullable String getOriginalInvoiceNumber() { return originalInvoiceNumber; }
    public void setOriginalInvoiceNumber(@Nullable String originalInvoiceNumber) { this.originalInvoiceNumber = originalInvoiceNumber; }
    public Long getTerminalId() { return terminalId; }
    public void setTerminalId(Long terminalId) { this.terminalId = terminalId; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getTerminalDisplayName() { return terminalDisplayName; }
    public void setTerminalDisplayName(String terminalDisplayName) { this.terminalDisplayName = terminalDisplayName; }
    public Long getProcessedByUserId() { return processedByUserId; }
    public void setProcessedByUserId(Long processedByUserId) { this.processedByUserId = processedByUserId; }
    public String getProcessedByUsername() { return processedByUsername; }
    public void setProcessedByUsername(String processedByUsername) { this.processedByUsername = processedByUsername; }
    public @Nullable Long getCustomerId() { return customerId; }
    public void setCustomerId(@Nullable Long customerId) { this.customerId = customerId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public String getReturnReason() { return returnReason; }
    public void setReturnReason(String returnReason) { this.returnReason = returnReason; }
    public String getRefundMode() { return refundMode; }
    public void setRefundMode(String refundMode) { this.refundMode = refundMode; }
    public BigDecimal getSubtotalRefund() { return subtotalRefund; }
    public void setSubtotalRefund(BigDecimal subtotalRefund) { this.subtotalRefund = subtotalRefund; }
    public BigDecimal getDiscountReversed() { return discountReversed; }
    public void setDiscountReversed(BigDecimal discountReversed) { this.discountReversed = discountReversed; }
    public BigDecimal getTaxRefund() { return taxRefund; }
    public void setTaxRefund(BigDecimal taxRefund) { this.taxRefund = taxRefund; }
    public BigDecimal getNetRefundAmount() { return netRefundAmount; }
    public void setNetRefundAmount(BigDecimal netRefundAmount) { this.netRefundAmount = netRefundAmount; }
    public @Nullable String getSupervisorApprovedBy() { return supervisorApprovedBy; }
    public void setSupervisorApprovedBy(@Nullable String supervisorApprovedBy) { this.supervisorApprovedBy = supervisorApprovedBy; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<SalesReturnItem> getItems() { return items; }
}
