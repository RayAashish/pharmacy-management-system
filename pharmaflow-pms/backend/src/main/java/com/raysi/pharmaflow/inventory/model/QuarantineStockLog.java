package com.raysi.pharmaflow.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "quarantine_stock_logs")
public class QuarantineStockLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "batch_id", nullable = false)
    private Long batchId = 0L;

    @Column(name = "source_type", nullable = false, length = 30)
    private String sourceType = "SALES_RETURN";

    @Column(name = "source_ref_id")
    private @Nullable Long sourceRefId;

    @Column(name = "base_units", nullable = false)
    private long baseUnits;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason = "";

    @Column(name = "status", nullable = false, length = 30)
    private String status = "PENDING_SUPPLIER_RETURN";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public QuarantineStockLog() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public @Nullable Long getSourceRefId() { return sourceRefId; }
    public void setSourceRefId(@Nullable Long sourceRefId) { this.sourceRefId = sourceRefId; }
    public long getBaseUnits() { return baseUnits; }
    public void setBaseUnits(long baseUnits) { this.baseUnits = baseUnits; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
