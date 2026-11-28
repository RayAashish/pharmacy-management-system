package com.raysi.pharmaflow.compliance.repository;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.compliance.model.AuditLog;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE a.tenantId = :tenantId
              AND (:actionType IS NULL OR a.actionType = :actionType)
              AND (:q = '' OR LOWER(a.summary) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.actorUsername) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.entityId) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.entityType) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> searchLogs(
            @Param("tenantId") UUID tenantId,
            @Param("actionType") AuditLogEvent.@Nullable AuditActionType actionType,
            @Param("q") String q
    );
    List<AuditLog> findTop25ByTenantIdAndEntityIdOrderByCreatedAtDesc(UUID tenantId, String entityId);
}
