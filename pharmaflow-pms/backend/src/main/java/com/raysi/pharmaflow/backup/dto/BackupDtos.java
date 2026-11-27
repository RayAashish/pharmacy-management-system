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
            Instant createdAt
    ) {}

    public record BackupOverviewDto(
            String activeAdapterType,
            boolean s3Ready,
            @Nullable BackupHistoryDto latestBackup,
            List<BackupHistoryDto> history
    ) {}
}
