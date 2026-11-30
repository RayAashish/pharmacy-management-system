package com.raysi.pharmaflow.customer.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customer_revision_history")
public class CustomerRevisionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId = 0L;

    @Column(name = "action_type", nullable = false, length = 30)
    private String actionType = "CREATED";

    @Column(name = "changed_by_user_id")
    private @Nullable Long changedByUserId;

    @Column(name = "changed_by_username", nullable = false, length = 100)
    private String changedByUsername = "";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "previous_snapshot_json", nullable = false, columnDefinition = "jsonb")
    private String previousSnapshotJson = "{}";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "new_snapshot_json", columnDefinition = "jsonb")
    private @Nullable String newSnapshotJson;

    @Column(name = "change_summary", nullable = false, columnDefinition = "TEXT")
    private String changeSummary = "";

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    public CustomerRevisionHistory() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public String getActionType() { return actionType; }
    public void setActionType(String actionType) { this.actionType = actionType; }
    public @Nullable Long getChangedByUserId() { return changedByUserId; }
    public void setChangedByUserId(@Nullable Long changedByUserId) { this.changedByUserId = changedByUserId; }
    public String getChangedByUsername() { return changedByUsername; }
    public void setChangedByUsername(String changedByUsername) { this.changedByUsername = changedByUsername; }
    public String getPreviousSnapshotJson() { return previousSnapshotJson; }
    public void setPreviousSnapshotJson(String previousSnapshotJson) { this.previousSnapshotJson = previousSnapshotJson; }
    public @Nullable String getNewSnapshotJson() { return newSnapshotJson; }
    public void setNewSnapshotJson(@Nullable String newSnapshotJson) { this.newSnapshotJson = newSnapshotJson; }
    public String getChangeSummary() { return changeSummary; }
    public void setChangeSummary(String changeSummary) { this.changeSummary = changeSummary; }
    public Instant getChangedAt() { return changedAt; }
    public void setChangedAt(Instant changedAt) { this.changedAt = changedAt; }
}
