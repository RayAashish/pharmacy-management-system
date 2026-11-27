package com.raysi.pharmaflow.backup.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "backup_history")
public class BackupHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId = UUID.randomUUID();

    @Column(name = "filename", nullable = false, length = 200)
    private String filename = "";

    @Column(name = "storage_path", nullable = false, length = 500)
    private String storagePath = "";

    @Column(name = "adapter_type", nullable = false, length = 40)
    private String adapterType = "MULTI_CLOUD_AES256";

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "sha256_checksum", nullable = false, length = 64)
    private String sha256Checksum = "";

    @Column(name = "status", nullable = false, length = 24)
    private String status = "COMPLETED";

    @Column(name = "triggered_by", nullable = false, length = 64)
    private String triggeredBy = "";

    @Column(name = "notes", nullable = false, length = 300)
    private String notes = "";

    @Column(name = "encryption_algorithm", nullable = false, length = 40)
    private String encryptionAlgorithm = "AES-256-GCM";

    @Column(name = "snapshot_format", nullable = false, length = 32)
    private String snapshotFormat = "PFBACKUP_AES256";

    @Column(name = "local_status", nullable = false, length = 40)
    private String localStatus = "LOCAL_SAVED";

    @Column(name = "r2_status", nullable = false, length = 40)
    private String r2Status = "SKIPPED_NOT_CONFIGURED";

    @Column(name = "r2_object_key", length = 400)
    private @Nullable String r2ObjectKey;

    @Column(name = "b2_status", nullable = false, length = 40)
    private String b2Status = "SKIPPED_NOT_CONFIGURED";

    @Column(name = "b2_object_key", length = 400)
    private @Nullable String b2ObjectKey;

    @Column(name = "s3_status", nullable = false, length = 40)
    private String s3Status = "SKIPPED_NOT_CONFIGURED";

    @Column(name = "s3_object_key", length = 400)
    private @Nullable String s3ObjectKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public BackupHistory() {}

    public @Nullable Long getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }
    public String getStoragePath() { return storagePath; }
    public void setStoragePath(String storagePath) { this.storagePath = storagePath; }
    public String getAdapterType() { return adapterType; }
    public void setAdapterType(String adapterType) { this.adapterType = adapterType; }
    public long getFileSizeBytes() { return fileSizeBytes; }
    public void setFileSizeBytes(long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }
    public String getSha256Checksum() { return sha256Checksum; }
    public void setSha256Checksum(String sha256Checksum) { this.sha256Checksum = sha256Checksum; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(String triggeredBy) { this.triggeredBy = triggeredBy; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getEncryptionAlgorithm() { return encryptionAlgorithm; }
    public void setEncryptionAlgorithm(String encryptionAlgorithm) { this.encryptionAlgorithm = encryptionAlgorithm; }
    public String getSnapshotFormat() { return snapshotFormat; }
    public void setSnapshotFormat(String snapshotFormat) { this.snapshotFormat = snapshotFormat; }
    public String getLocalStatus() { return localStatus; }
    public void setLocalStatus(String localStatus) { this.localStatus = localStatus; }
    public String getR2Status() { return r2Status; }
    public void setR2Status(String r2Status) { this.r2Status = r2Status; }
    public @Nullable String getR2ObjectKey() { return r2ObjectKey; }
    public void setR2ObjectKey(@Nullable String r2ObjectKey) { this.r2ObjectKey = r2ObjectKey; }
    public String getB2Status() { return b2Status; }
    public void setB2Status(String b2Status) { this.b2Status = b2Status; }
    public @Nullable String getB2ObjectKey() { return b2ObjectKey; }
    public void setB2ObjectKey(@Nullable String b2ObjectKey) { this.b2ObjectKey = b2ObjectKey; }
    public String getS3Status() { return s3Status; }
    public void setS3Status(String s3Status) { this.s3Status = s3Status; }
    public @Nullable String getS3ObjectKey() { return s3ObjectKey; }
    public void setS3ObjectKey(@Nullable String s3ObjectKey) { this.s3ObjectKey = s3ObjectKey; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
