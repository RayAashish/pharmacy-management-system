package com.raysi.pharmaflow.common.sync;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sync_outbox_receipts")
public class SyncOutboxReceipt {

    @Id
    private UUID id = UUID.randomUUID();

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "client_mutation_id", nullable = false, length = 120)
    private String clientMutationId = "";

    @Column(name = "operation_type", nullable = false, length = 48)
    private String operationType = "";

    @Column(name = "entity_id", nullable = false, length = 80)
    private String entityId = "";

    @Column(name = "response_json", nullable = false, columnDefinition = "TEXT")
    private String responseJson = "{}";

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    public SyncOutboxReceipt() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getClientMutationId() { return clientMutationId; }
    public void setClientMutationId(String clientMutationId) { this.clientMutationId = clientMutationId; }
    public String getOperationType() { return operationType; }
    public void setOperationType(String operationType) { this.operationType = operationType; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }
    public String getResponseJson() { return responseJson; }
    public void setResponseJson(String responseJson) { this.responseJson = responseJson; }
    public Instant getProcessedAt() { return processedAt; }
    public void setProcessedAt(Instant processedAt) { this.processedAt = processedAt; }
}
