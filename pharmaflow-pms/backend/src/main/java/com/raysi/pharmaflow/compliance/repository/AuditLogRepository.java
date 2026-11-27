package com.raysi.pharmaflow.compliance.repository;

import com.raysi.pharmaflow.compliance.model.AuditLog;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:actionType IS NULL OR a.actionType = :actionType)
              AND (:q = '' OR LOWER(a.summary) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.actorUsername) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.entityId) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(a.entityType) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> searchLogs(
            @Param("actionType") AuditLogEvent.@Nullable AuditActionType actionType,
            @Param("q") String q
    );
}
