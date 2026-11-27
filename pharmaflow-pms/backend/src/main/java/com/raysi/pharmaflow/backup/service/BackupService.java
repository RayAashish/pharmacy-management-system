package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;

public interface BackupService {

    BackupDtos.BackupOverviewDto getOverview();

    BackupDtos.BackupHistoryDto triggerBackup(@Nullable String notes);

    BackupFileResource loadEncryptedSnapshotFile(Long id);

    DecryptedSnapshotResource loadDecryptedSnapshot(Long id);

    BackupDtos.RestoreResultDto restoreBackup(Long id);

    record BackupFileResource(String filename, Resource resource) {}

    record DecryptedSnapshotResource(String filename, byte[] jsonBytes) {}
}
