package com.raysi.pharmaflow.common.sync;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SyncOutboxReceiptRepository extends JpaRepository<SyncOutboxReceipt, UUID> {

    Optional<SyncOutboxReceipt> findByTenantIdAndClientMutationId(UUID tenantId, String clientMutationId);

    boolean existsByTenantIdAndClientMutationId(UUID tenantId, String clientMutationId);
}
