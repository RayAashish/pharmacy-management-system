package com.raysi.pharmaflow.backup.controller;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.service.BackupService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/backups")
public class BackupController {

    private final BackupService backupService;

    public BackupController(BackupService backupService) {
        this.backupService = backupService;
    }

    @GetMapping
    public BackupDtos.BackupOverviewDto overview() {
        return backupService.getOverview();
    }

    @PostMapping("/trigger")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public BackupDtos.BackupHistoryDto trigger(
            @RequestBody(required = false) @Valid BackupDtos.@Nullable TriggerBackupRequest request
    ) {
        return backupService.triggerBackup(request != null ? request.notes() : null);
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Resource> downloadEncrypted(@PathVariable Long id) {
        BackupService.BackupFileResource file = backupService.loadEncryptedSnapshotFile(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(file.resource());
    }

    @GetMapping("/{id}/download-decrypted")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> downloadDecrypted(@PathVariable Long id) {
        BackupService.DecryptedSnapshotResource file = backupService.loadDecryptedSnapshot(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(file.jsonBytes());
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasRole('ADMIN')")
    public BackupDtos.RestoreResultDto restore(@PathVariable Long id) {
        return backupService.restoreBackup(id);
    }
}
