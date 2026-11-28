package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;

import java.util.List;
import java.util.UUID;

public interface BackupService {

    BackupDtos.BackupOverviewDto getOverview();

    BackupDtos.BackupHistoryDto triggerBackup(@Nullable String notes);

    BackupDtos.BackupHistoryDto triggerBackupForTenant(
            UUID tenantId,
            String tenantSlug,
            String triggeredBy,
            @Nullable String notes,
            @Nullable String customFilename,
            boolean publishAuditEvent
    );

    List<BackupDtos.BackupHistoryDto> listTenantBackupHistory(UUID tenantId, int limit);

    int pruneAutoSnapshots(UUID tenantId, int keepLatest);

    BackupFileResource loadEncryptedSnapshotFile(Long id);

    DecryptedSnapshotResource loadDecryptedSnapshot(Long id);

    BackupDtos.RestoreResultDto restoreBackup(Long id);

    record BackupFileResource(String filename, Resource resource) {}

    record DecryptedSnapshotResource(String filename, byte[] jsonBytes) {}
}
