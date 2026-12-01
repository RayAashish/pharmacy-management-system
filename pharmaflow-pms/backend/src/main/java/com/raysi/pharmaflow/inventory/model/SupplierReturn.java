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
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "supplier_returns")
public class SupplierReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "debit_note_number", nullable = false, length = 40)
    private String debitNoteNumber = "";

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId = 0L;

    @Column(name = "terminal_id")
    private @Nullable Long terminalId;

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "terminal_display_name", nullable = false, length = 100)
    private String terminalDisplayName = "";

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy = "";

    @Column(name = "return_date", nullable = false)
    private LocalDate returnDate = LocalDate.now();

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "notes", nullable = false, length = 400)
    private String notes = "";

    @Column(name = "adjust_against_payable", nullable = false)
    private boolean adjustAgainstPayable = false;

    @Column(name = "credit_offset_applied", nullable = false, precision = 14, scale = 2)
    private BigDecimal creditOffsetApplied = BigDecimal.ZERO;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "supplierReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @BatchSize(size = 50)
    private List<SupplierReturnItem> items = new ArrayList<>();

    public SupplierReturn() {}

    public void addItem(SupplierReturnItem item) {
        item.setSupplierReturn(this);
        this.items.add(item);
    }

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getDebitNoteNumber() { return debitNoteNumber; }
    public void setDebitNoteNumber(String debitNoteNumber) { this.debitNoteNumber = debitNoteNumber; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public @Nullable Long getTerminalId() { return terminalId; }
    public void setTerminalId(@Nullable Long terminalId) { this.terminalId = terminalId; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getTerminalDisplayName() { return terminalDisplayName; }
    public void setTerminalDisplayName(String terminalDisplayName) { this.terminalDisplayName = terminalDisplayName; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDate getReturnDate() { return returnDate; }
    public void setReturnDate(LocalDate returnDate) { this.returnDate = returnDate; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public boolean isAdjustAgainstPayable() { return adjustAgainstPayable; }
    public void setAdjustAgainstPayable(boolean adjustAgainstPayable) { this.adjustAgainstPayable = adjustAgainstPayable; }
    public BigDecimal getCreditOffsetApplied() { return creditOffsetApplied; }
    public void setCreditOffsetApplied(BigDecimal creditOffsetApplied) { this.creditOffsetApplied = creditOffsetApplied; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<SupplierReturnItem> getItems() { return items; }
}
