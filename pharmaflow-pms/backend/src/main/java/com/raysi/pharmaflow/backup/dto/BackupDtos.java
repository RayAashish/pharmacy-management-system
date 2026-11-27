package com.raysi.pharmaflow.backup.dto;

import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

public final class BackupDtos {

    private BackupDtos() {}

    public record TriggerBackupRequest(
            @Nullable @Size(max = 300) String notes
    ) {}

    public record CloudTargetStatusDto(
            String providerCode,
            String displayName,
            String status,
            String bucket,
            boolean configured
    ) {}

    public record BackupHistoryDto(
            Long id,
            String filename,
            String storagePath,
            String adapterType,
            long fileSizeBytes,
            String sha256Checksum,
            String status,
            String triggeredBy,
            String notes,
            String encryptionAlgorithm,
            String snapshotFormat,
            String localStatus,
            String r2Status,
            @Nullable String r2ObjectKey,
            String b2Status,
            @Nullable String b2ObjectKey,
            String s3Status,
            @Nullable String s3ObjectKey,
            Instant createdAt
    ) {}

    public record BackupOverviewDto(
            String activeAdapterType,
            String encryptionAlgorithm,
            List<CloudTargetStatusDto> targets,
            @Nullable BackupHistoryDto latestBackup,
            List<BackupHistoryDto> history
    ) {}

    public record RestoreResultDto(
            Long backupId,
            String filename,
            int restoredTables,
            long restoredRows,
            Instant restoredAt
    ) {}
}
