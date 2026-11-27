package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.model.BackupHistory;
import com.raysi.pharmaflow.backup.repository.BackupHistoryRepository;
import com.raysi.pharmaflow.backup.port.CloudBackupPort;

import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Service
public class BackupServiceImpl implements BackupService {

    private final BackupHistoryRepository backupHistoryRepository;
    private final CloudBackupPort cloudBackupPort;

    public BackupServiceImpl(
            BackupHistoryRepository backupHistoryRepository,
            CloudBackupPort cloudBackupPort
    ) {
        this.backupHistoryRepository = backupHistoryRepository;
        this.cloudBackupPort = cloudBackupPort;
    }

    @Override
    @Transactional(readOnly = true)
    public BackupDtos.BackupOverviewDto getOverview() {
        List<BackupDtos.BackupHistoryDto> history = backupHistoryRepository.findTop30ByOrderByCreatedAtDesc()
                .stream()
                .map(this::toDto)
                .toList();
        BackupDtos.BackupHistoryDto latest = history.isEmpty() ? null : history.getFirst();
        return new BackupDtos.BackupOverviewDto(
                cloudBackupPort.adapterType(),
                false,
                latest,
                history
        );
    }

    @Override
    @Transactional
    public BackupDtos.BackupHistoryDto triggerBackup(@Nullable String notes) {
        String actor = SecurityUtils.currentUsername();
        String noteText = notes != null ? notes.trim() : "";
        try {
            CloudBackupPort.BackupSnapshotResult result = cloudBackupPort.createSnapshot(actor, noteText);
            BackupHistory entity = new BackupHistory();
            entity.setFilename(result.filename());
            entity.setStoragePath(result.storagePath());
            entity.setAdapterType(result.adapterType());
            entity.setFileSizeBytes(result.fileSizeBytes());
            entity.setSha256Checksum(result.sha256Checksum());
            entity.setStatus("COMPLETED");
            entity.setTriggeredBy(actor);
            entity.setNotes(result.notes());
            entity.setCreatedAt(Instant.now());
            return toDto(backupHistoryRepository.save(entity));
        } catch (RuntimeException ex) {
            BackupHistory failed = new BackupHistory();
            failed.setFilename("failed-snapshot");
            failed.setStoragePath("");
            failed.setAdapterType(cloudBackupPort.adapterType());
            failed.setFileSizeBytes(0);
            failed.setSha256Checksum("0".repeat(64));
            failed.setStatus("FAILED");
            failed.setTriggeredBy(actor);
            failed.setNotes(ex.getMessage() != null ? ex.getMessage().substring(0, Math.min(300, ex.getMessage().length())) : "Backup failed");
            failed.setCreatedAt(Instant.now());
            backupHistoryRepository.save(failed);
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public BackupFileResource loadSnapshotFile(Long id) {
        BackupHistory history = backupHistoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Backup record not found: " + id));
        Path path = Path.of(history.getStoragePath());
        if (history.getStoragePath().isBlank() || !Files.exists(path)) {
            throw new NotFoundException("Backup snapshot file not found on disk: " + history.getFilename());
        }
        return new BackupFileResource(history.getFilename(), new FileSystemResource(path));
    }

    private BackupDtos.BackupHistoryDto toDto(BackupHistory h) {
        return new BackupDtos.BackupHistoryDto(
                Objects.requireNonNull(h.getId()),
                h.getFilename(),
                h.getStoragePath(),
                h.getAdapterType(),
                h.getFileSizeBytes(),
                h.getSha256Checksum(),
                h.getStatus(),
                h.getTriggeredBy(),
                h.getNotes(),
                h.getCreatedAt()
        );
    }
}
