package com.raysi.pharmaflow.backup.port;

public interface CloudBackupPort {

    String adapterType();

    BackupSnapshotResult createSnapshot(String triggeredBy, String notes);

    record BackupSnapshotResult(
            String filename,
            String storagePath,
            String adapterType,
            long fileSizeBytes,
            String sha256Checksum,
            String notes
    ) {}
}
