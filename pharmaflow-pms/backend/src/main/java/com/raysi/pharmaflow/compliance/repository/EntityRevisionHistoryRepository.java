package com.raysi.pharmaflow.compliance.repository;

import com.raysi.pharmaflow.compliance.model.EntityRevisionHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EntityRevisionHistoryRepository extends JpaRepository<EntityRevisionHistory, UUID> {

    Page<EntityRevisionHistory> findByTenantIdAndEntityTypeAndEntityIdOrderByChangedAtDesc(
            UUID tenantId,
            String entityType,
            String entityId,
            Pageable pageable
    );

    Page<EntityRevisionHistory> findByTenantIdOrderByChangedAtDesc(UUID tenantId, Pageable pageable);
}
