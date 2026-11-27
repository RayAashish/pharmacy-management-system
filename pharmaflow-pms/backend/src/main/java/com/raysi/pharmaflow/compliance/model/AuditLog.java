package com.raysi.pharmaflow.compliance.model;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 40)
    private AuditLogEvent.AuditActionType actionType = AuditLogEvent.AuditActionType.BILL_FINALIZED;

    @Column(name = "entity_type", nullable = false, length = 64)
    private String entityType = "";

    @Column(name = "entity_id", nullable = false, length = 64)
    private String entityId = "";

    @Column(name = "actor_username", nullable = false, length = 64)
    private String actorUsername = "";

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "summary", nullable = false, length = 400)
    private String summary = "";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "before_state", columnDefinition = "jsonb")
    private @Nullable String beforeState;

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "after_state", columnDefinition = "jsonb")
    private @Nullable String afterState;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public AuditLog() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public AuditLogEvent.AuditActionType getActionType() { return actionType; }
    public void setActionType(AuditLogEvent.AuditActionType actionType) { this.actionType = actionType; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }
    public String getActorUsername() { return actorUsername; }
    public void setActorUsername(String actorUsername) { this.actorUsername = actorUsername; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public @Nullable String getBeforeState() { return beforeState; }
    public void setBeforeState(@Nullable String beforeState) { this.beforeState = beforeState; }
    public @Nullable String getAfterState() { return afterState; }
    public void setAfterState(@Nullable String afterState) { this.afterState = afterState; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
