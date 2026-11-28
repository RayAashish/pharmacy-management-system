package com.raysi.pharmaflow.backup.repository;

import com.raysi.pharmaflow.backup.model.BackupHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BackupHistoryRepository extends JpaRepository<BackupHistory, Long> {
    List<BackupHistory> findTop30ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<BackupHistory> findByTenantIdAndTriggeredByOrderByCreatedAtDesc(UUID tenantId, String triggeredBy);
    Optional<BackupHistory> findByIdAndTenantId(Long id, UUID tenantId);
}
