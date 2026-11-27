package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stock_adjustments")
public class StockAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "batch_id", nullable = false)
    private Long batchId = 0L;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "delta_base_units", nullable = false)
    private long deltaBaseUnits;

    @Column(name = "previous_base_units", nullable = false)
    private long previousBaseUnits;

    @Column(name = "new_base_units", nullable = false)
    private long newBaseUnits;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_type", nullable = false, length = 36)
    private AdjustmentType adjustmentType = AdjustmentType.STOCK_COUNT_CORRECTION;

    @Column(name = "reason", nullable = false, length = 400)
    private String reason = "";

    @Column(name = "adjusted_by", nullable = false, length = 64)
    private String adjustedBy = "";

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public StockAdjustment() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public long getDeltaBaseUnits() { return deltaBaseUnits; }
    public void setDeltaBaseUnits(long deltaBaseUnits) { this.deltaBaseUnits = deltaBaseUnits; }
    public long getPreviousBaseUnits() { return previousBaseUnits; }
    public void setPreviousBaseUnits(long previousBaseUnits) { this.previousBaseUnits = previousBaseUnits; }
    public long getNewBaseUnits() { return newBaseUnits; }
    public void setNewBaseUnits(long newBaseUnits) { this.newBaseUnits = newBaseUnits; }
    public AdjustmentType getAdjustmentType() { return adjustmentType; }
    public void setAdjustmentType(AdjustmentType adjustmentType) { this.adjustmentType = adjustmentType; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getAdjustedBy() { return adjustedBy; }
    public void setAdjustedBy(String adjustedBy) { this.adjustedBy = adjustedBy; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
