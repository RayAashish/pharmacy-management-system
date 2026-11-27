package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "purchase_items")
public class PurchaseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_invoice_id", nullable = false)
    private @Nullable PurchaseInvoice purchaseInvoice;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "batch_id", nullable = false)
    private Long batchId = 0L;

    @Column(name = "batch_number", nullable = false, length = 64)
    private String batchNumber = "";

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate = LocalDate.now();

    @Column(name = "packs_quantity", nullable = false)
    private int packsQuantity;

    @Column(name = "free_packs_quantity", nullable = false)
    private int freePacksQuantity;

    @Column(name = "units_per_pack", nullable = false)
    private int unitsPerPack = 1;

    @Column(name = "base_units_added", nullable = false)
    private long baseUnitsAdded;

    @Column(name = "purchase_rate_per_pack", nullable = false, precision = 12, scale = 2)
    private BigDecimal purchaseRatePerPack = BigDecimal.ZERO;

    @Column(name = "mrp_per_pack", nullable = false, precision = 12, scale = 2)
    private BigDecimal mrpPerPack = BigDecimal.ZERO;

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    public PurchaseItem() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable PurchaseInvoice getPurchaseInvoice() { return purchaseInvoice; }
    public void setPurchaseInvoice(@Nullable PurchaseInvoice purchaseInvoice) { this.purchaseInvoice = purchaseInvoice; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public int getPacksQuantity() { return packsQuantity; }
    public void setPacksQuantity(int packsQuantity) { this.packsQuantity = packsQuantity; }
    public int getFreePacksQuantity() { return freePacksQuantity; }
    public void setFreePacksQuantity(int freePacksQuantity) { this.freePacksQuantity = freePacksQuantity; }
    public int getUnitsPerPack() { return unitsPerPack; }
    public void setUnitsPerPack(int unitsPerPack) { this.unitsPerPack = unitsPerPack; }
    public long getBaseUnitsAdded() { return baseUnitsAdded; }
    public void setBaseUnitsAdded(long baseUnitsAdded) { this.baseUnitsAdded = baseUnitsAdded; }
    public BigDecimal getPurchaseRatePerPack() { return purchaseRatePerPack; }
    public void setPurchaseRatePerPack(BigDecimal purchaseRatePerPack) { this.purchaseRatePerPack = purchaseRatePerPack; }
    public BigDecimal getMrpPerPack() { return mrpPerPack; }
    public void setMrpPerPack(BigDecimal mrpPerPack) { this.mrpPerPack = mrpPerPack; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public void setLineTotal(BigDecimal lineTotal) { this.lineTotal = lineTotal; }
}
