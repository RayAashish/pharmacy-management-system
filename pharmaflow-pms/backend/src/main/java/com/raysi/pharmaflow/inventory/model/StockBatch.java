package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "stock_batches")
public class StockBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "batch_number", nullable = false, length = 64)
    private String batchNumber = "";

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate = LocalDate.now();

    @Column(name = "mrp_per_pack", nullable = false, precision = 12, scale = 2)
    private BigDecimal mrpPerPack = BigDecimal.ZERO;

    @Column(name = "purchase_rate_per_pack", nullable = false, precision = 12, scale = 2)
    private BigDecimal purchaseRatePerPack = BigDecimal.ZERO;

    @Column(name = "base_units_available", nullable = false)
    private long baseUnitsAvailable;

    @Column(name = "initial_base_units", nullable = false)
    private long initialBaseUnits;

    @Column(name = "units_per_pack_snapshot", nullable = false)
    private int unitsPerPackSnapshot = 1;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public StockBatch() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public BigDecimal getMrpPerPack() { return mrpPerPack; }
    public void setMrpPerPack(BigDecimal mrpPerPack) { this.mrpPerPack = mrpPerPack; }
    public BigDecimal getPurchaseRatePerPack() { return purchaseRatePerPack; }
    public void setPurchaseRatePerPack(BigDecimal purchaseRatePerPack) { this.purchaseRatePerPack = purchaseRatePerPack; }
    public long getBaseUnitsAvailable() { return baseUnitsAvailable; }
    public void setBaseUnitsAvailable(long baseUnitsAvailable) { this.baseUnitsAvailable = baseUnitsAvailable; }
    public long getInitialBaseUnits() { return initialBaseUnits; }
    public void setInitialBaseUnits(long initialBaseUnits) { this.initialBaseUnits = initialBaseUnits; }
    public int getUnitsPerPackSnapshot() { return unitsPerPackSnapshot; }
    public void setUnitsPerPackSnapshot(int unitsPerPackSnapshot) { this.unitsPerPackSnapshot = unitsPerPackSnapshot; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
