package com.raysi.pharmaflow.compliance.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "entity_revision_history")
public class EntityRevisionHistory {

    @Id
    private UUID id = UUID.randomUUID();

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType = "";

    @Column(name = "entity_id", nullable = false, length = 64)
    private String entityId = "";

    @Column(name = "entity_label", nullable = false, length = 180)
    private String entityLabel = "";

    @Column(name = "action_type", nullable = false, length = 24)
    private String actionType = "UPDATED";

    @Column(name = "changed_by_user_id")
    private @Nullable Long changedByUserId;

    @Column(name = "changed_by_username", nullable = false, length = 100)
    private String changedByUsername = "";

    @Column(name = "terminal_name", length = 100)
    private @Nullable String terminalName;

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "field_diffs_json", nullable = false, columnDefinition = "jsonb")
    private String fieldDiffsJson = "[]";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "previous_snapshot_json", columnDefinition = "jsonb")
    private @Nullable String previousSnapshotJson;

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "new_snapshot_json", columnDefinition = "jsonb")
    private @Nullable String newSnapshotJson;

    @Column(name = "change_reason", columnDefinition = "text")
    private @Nullable String changeReason;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    public EntityRevisionHistory() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }
    public String getEntityLabel() { return entityLabel; }
    public void setEntityLabel(String entityLabel) { this.entityLabel = entityLabel; }
    public String getActionType() { return actionType; }
    public void setActionType(String actionType) { this.actionType = actionType; }
    public @Nullable Long getChangedByUserId() { return changedByUserId; }
    public void setChangedByUserId(@Nullable Long changedByUserId) { this.changedByUserId = changedByUserId; }
    public String getChangedByUsername() { return changedByUsername; }
    public void setChangedByUsername(String changedByUsername) { this.changedByUsername = changedByUsername; }
    public @Nullable String getTerminalName() { return terminalName; }
    public void setTerminalName(@Nullable String terminalName) { this.terminalName = terminalName; }
    public String getFieldDiffsJson() { return fieldDiffsJson; }
    public void setFieldDiffsJson(String fieldDiffsJson) { this.fieldDiffsJson = fieldDiffsJson; }
    public @Nullable String getPreviousSnapshotJson() { return previousSnapshotJson; }
    public void setPreviousSnapshotJson(@Nullable String previousSnapshotJson) { this.previousSnapshotJson = previousSnapshotJson; }
    public @Nullable String getNewSnapshotJson() { return newSnapshotJson; }
    public void setNewSnapshotJson(@Nullable String newSnapshotJson) { this.newSnapshotJson = newSnapshotJson; }
    public @Nullable String getChangeReason() { return changeReason; }
    public void setChangeReason(@Nullable String changeReason) { this.changeReason = changeReason; }
    public Instant getChangedAt() { return changedAt; }
    public void setChangedAt(Instant changedAt) { this.changedAt = changedAt; }
}
