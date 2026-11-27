package com.raysi.pharmaflow.backup.adapter;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class LocalSnapshotBackupAdapter {

    private final BackupCloudProperties properties;

    public LocalSnapshotBackupAdapter(BackupCloudProperties properties) {
        this.properties = properties;
    }

    public Path writeTenantSnapshot(String tenantSlug, String filename, byte[] encryptedBytes) {
        Path tenantDir = resolveBaseBackupDir().resolve(sanitizeSlug(tenantSlug));
        try {
            Files.createDirectories(tenantDir);
            Path target = tenantDir.resolve(filename).normalize();
            Files.write(target, encryptedBytes);
            return target.toAbsolutePath().normalize();
        } catch (IOException ex) {
            throw new BusinessRuleException("LOCAL_BACKUP_WRITE_FAILED", "Failed to save local encrypted snapshot: " + ex.getMessage());
        }
    }

    public byte[] readSnapshotBytes(String storagePath) {
        try {
            Path path = Path.of(storagePath);
            if (!Files.exists(path)) {
                throw new BusinessRuleException("SNAPSHOT_FILE_MISSING", "Snapshot file not found at: " + storagePath);
            }
            return Files.readAllBytes(path);
        } catch (IOException ex) {
            throw new BusinessRuleException("SNAPSHOT_READ_FAILED", "Unable to read snapshot file: " + ex.getMessage());
        }
    }

    private Path resolveBaseBackupDir() {
        String configured = properties.getLocalDir();
        if (configured == null || configured.isBlank() || "auto".equalsIgnoreCase(configured)) {
            Path parentBackups = Path.of("../backups").toAbsolutePath().normalize();
            if (Files.isDirectory(parentBackups) || Files.exists(Path.of("../frontend").toAbsolutePath().normalize())) {
                return parentBackups;
            }
            return Path.of("backups").toAbsolutePath().normalize();
        }
        return Path.of(configured).toAbsolutePath().normalize();
    }

    private static String sanitizeSlug(String slug) {
        return slug.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
