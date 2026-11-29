package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.backup.adapter.LocalSnapshotBackupAdapter;
import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.model.BackupHistory;
import com.raysi.pharmaflow.backup.port.CloudBackupPort;
import com.raysi.pharmaflow.backup.port.CloudBackupPort.CloudProvider;
import com.raysi.pharmaflow.backup.repository.BackupHistoryRepository;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.BackupCompletedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class BackupServiceImpl implements BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupServiceImpl.class);
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter PATH_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd")
            .withZone(ZoneOffset.UTC);

    // Ordered parent -> child for safe FK restoration
    private static final List<String> SNAPSHOT_TABLES = List.of(
            "tenant_settings",
            "tenant_invoice_sequences",
            "tenant_return_sequences",
            "users",
            "terminals",
            "customers",
            "catalog_items",
            "suppliers",
            "stock_batches",
            "purchase_invoices",
            "invoice_scan_logs",
            "purchase_items",
            "stock_adjustments",
            "sales_bills",
            "sales_bill_items",
            "bill_payments",
            "sales_returns",
            "sales_return_items",
            "quarantine_stock_logs",
            "supplier_returns",
            "supplier_return_items",
            "customer_credit_payments",
            "counter_shifts",
            "controlled_drug_entries",
            "audit_logs"
    );

    private static final List<String> SERIAL_ID_TABLES = List.of(
            "users", "terminals", "customers", "catalog_items", "suppliers",
            "stock_batches", "purchase_invoices", "purchase_items",
            "stock_adjustments", "sales_bills", "sales_bill_items",
            "bill_payments", "sales_returns", "sales_return_items",
            "quarantine_stock_logs", "supplier_returns", "supplier_return_items",
            "customer_credit_payments", "counter_shifts",
            "controlled_drug_entries", "audit_logs"
    );

    private final BackupHistoryRepository backupHistoryRepository;
    private final TenantRepository tenantRepository;
    private final LocalSnapshotBackupAdapter localAdapter;
    private final CloudBackupPort cloudBackupPort;
    private final SnapshotCryptoService cryptoService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public BackupServiceImpl(
            BackupHistoryRepository backupHistoryRepository,
            TenantRepository tenantRepository,
            LocalSnapshotBackupAdapter localAdapter,
            CloudBackupPort cloudBackupPort,
            SnapshotCryptoService cryptoService,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            ApplicationEventPublisher eventPublisher
    ) {
        this.backupHistoryRepository = backupHistoryRepository;
        this.tenantRepository = tenantRepository;
        this.localAdapter = localAdapter;
        this.cloudBackupPort = cloudBackupPort;
        this.cryptoService = cryptoService;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public BackupDtos.BackupOverviewDto getOverview() {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<BackupDtos.BackupHistoryDto> history = backupHistoryRepository
                .findTop30ByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .map(this::toDto)
                .toList();
        BackupDtos.BackupHistoryDto latest = history.isEmpty() ? null : history.getFirst();

        String s3DisplayName = isTigrisEndpoint(cloudBackupPort.getConfiguredEndpoint(CloudProvider.AWS_S3))
                ? "Tigris S3"
                : "AWS S3";
        List<BackupDtos.CloudTargetStatusDto> targets = List.of(
                new BackupDtos.CloudTargetStatusDto(
                        "LOCAL_VAULT",
                        "Local Encrypted Vault",
                        "ACTIVE",
                        "./backups/" + SecurityUtils.currentTenantSlug(),
                        true
                ),
                cloudTargetStatus(CloudProvider.CLOUDFLARE_R2, "Cloudflare R2"),
                cloudTargetStatus(CloudProvider.BACKBLAZE_B2, "Backblaze B2"),
                cloudTargetStatus(CloudProvider.AWS_S3, s3DisplayName)
        );

        return new BackupDtos.BackupOverviewDto(
                "MULTI_CLOUD_AES256",
                "AES-256-GCM",
                targets,
                latest,
                history
        );
    }

    @Override
    public BackupDtos.BackupHistoryDto triggerBackup(@Nullable String notes) {
        return triggerBackupForTenant(
                SecurityUtils.currentTenantId(),
                SecurityUtils.currentTenantSlug(),
                SecurityUtils.currentUsername(),
                notes,
                null,
                true
        );
    }

    @Override
    public BackupDtos.BackupHistoryDto triggerBackupForTenant(
            UUID tenantId,
            String tenantSlug,
            String triggeredBy,
            @Nullable String notes,
            @Nullable String customFilename,
            boolean publishAuditEvent
    ) {
        String noteText = notes != null && !notes.isBlank() ? notes.trim() : "Encrypted tenant snapshot";
        String actor = triggeredBy != null && !triggeredBy.isBlank() ? triggeredBy.trim() : "SYSTEM";

        Instant now = Instant.now();
        String timestamp = FILE_TS.format(now);
        String filename = customFilename != null && !customFilename.isBlank()
                ? customFilename.trim()
                : tenantSlug + "_" + timestamp + ".pfbackup.enc";
        String objectKey = "tenants/" + tenantSlug + "/" + PATH_DATE.format(now) + "/" + filename;

        byte[] plainSnapshotJson = exportTenantSnapshotJson(tenantId, tenantSlug, now);
        byte[] encryptedBytes = cryptoService.compressAndEncrypt(plainSnapshotJson);
        String sha256 = cryptoService.sha256Hex(encryptedBytes);
        Path savedPath = localAdapter.writeTenantSnapshot(tenantSlug, filename, encryptedBytes);

        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        boolean cloudAllowed = tenant == null || tenant.isMultiCloudBackupEnabled();
        boolean r2Ready = cloudAllowed && cloudBackupPort.isProviderConfigured(CloudProvider.CLOUDFLARE_R2);
        boolean b2Ready = cloudAllowed && cloudBackupPort.isProviderConfigured(CloudProvider.BACKBLAZE_B2);
        boolean s3Ready = cloudAllowed && cloudBackupPort.isProviderConfigured(CloudProvider.AWS_S3);

        BackupHistory saved = Objects.requireNonNull(transactionTemplate.execute(status -> {
            BackupHistory entity = new BackupHistory();
            entity.setTenantId(tenantId);
            entity.setFilename(filename);
            entity.setStoragePath(savedPath.toString());
            entity.setAdapterType("MULTI_CLOUD_AES256");
            entity.setFileSizeBytes(encryptedBytes.length);
            entity.setSha256Checksum(sha256);
            entity.setStatus("COMPLETED");
            entity.setTriggeredBy(actor);
            entity.setNotes(truncate(noteText, 300));
            entity.setEncryptionAlgorithm("AES-256-GCM");
            entity.setSnapshotFormat("PFBACKUP_AES256");
            entity.setLocalStatus("LOCAL_SAVED");
            entity.setR2Status(r2Ready ? "SYNCING" : (cloudAllowed ? "SKIPPED_NOT_CONFIGURED" : "DISABLED_BY_PLAN"));
            entity.setR2ObjectKey(r2Ready ? objectKey : null);
            entity.setB2Status(b2Ready ? "SYNCING" : (cloudAllowed ? "SKIPPED_NOT_CONFIGURED" : "DISABLED_BY_PLAN"));
            entity.setB2ObjectKey(b2Ready ? objectKey : null);
            entity.setS3Status(s3Ready ? "SYNCING" : (cloudAllowed ? "SKIPPED_NOT_CONFIGURED" : "DISABLED_BY_PLAN"));
            entity.setS3ObjectKey(s3Ready ? objectKey : null);
            entity.setCreatedAt(now);
            BackupHistory persisted = backupHistoryRepository.saveAndFlush(entity);

            if (publishAuditEvent) {
                eventPublisher.publishEvent(new AuditLogEvent(
                        tenantId,
                        AuditLogEvent.AuditActionType.BACKUP_CREATED,
                        "BackupHistory",
                        String.valueOf(persisted.getId()),
                        actor,
                        "Backup-Engine",
                        "Created AES-256-GCM snapshot " + filename + " (" + encryptedBytes.length + " bytes)",
                        null,
                        Map.of("filename", filename, "sha256", sha256)
                ));
            }
            return persisted;
        }));

        if (r2Ready || b2Ready || s3Ready) {
            Long backupId = Objects.requireNonNull(saved.getId());
            fanOutCloudUploadsAsync(backupId, tenantId, objectKey, encryptedBytes, r2Ready, b2Ready, s3Ready);
        }

        eventPublisher.publishEvent(new BackupCompletedEvent(tenantId, filename, saved.getStatus()));

        return toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BackupDtos.BackupHistoryDto> listTenantBackupHistory(UUID tenantId, int limit) {
        return backupHistoryRepository.findTop30ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .limit(Math.max(1, limit))
                .map(this::toDto)
                .toList();
    }

    @Override
    public int pruneAutoSnapshots(UUID tenantId, int keepLatest) {
        if (keepLatest < 1) return 0;
        Integer deleted = transactionTemplate.execute(status -> {
            List<BackupHistory> autoList = backupHistoryRepository
                    .findByTenantIdAndTriggeredByOrderByCreatedAtDesc(tenantId, "AUTO_SYNC");
            if (autoList.size() <= keepLatest) {
                return 0;
            }
            int removed = 0;
            for (int i = keepLatest; i < autoList.size(); i++) {
                BackupHistory old = autoList.get(i);
                try {
                    if (!old.getStoragePath().isBlank()) {
                        Files.deleteIfExists(Path.of(old.getStoragePath()));
                    }
                } catch (Exception ignored) {
                }
                backupHistoryRepository.delete(old);
                removed++;
            }
            return removed;
        });
        return deleted != null ? deleted : 0;
    }

    @Override
    @Transactional(readOnly = true)
    public BackupFileResource loadEncryptedSnapshotFile(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        BackupHistory history = backupHistoryRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Backup record not found: " + id));
        Path path = Path.of(history.getStoragePath());
        if (!history.getStoragePath().isBlank() && Files.exists(path)) {
            return new BackupFileResource(history.getFilename(), new FileSystemResource(path));
        }
        byte[] fromCloud = tryFetchFromCloud(history);
        if (fromCloud != null) {
            return new BackupFileResource(history.getFilename(), new ByteArrayResource(fromCloud));
        }
        throw new NotFoundException("Backup snapshot file not found on disk or cloud: " + history.getFilename());
    }

    @Override
    @Transactional(readOnly = true)
    public DecryptedSnapshotResource loadDecryptedSnapshot(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        BackupHistory history = backupHistoryRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Backup record not found: " + id));
        byte[] rawBytes = loadRawBytes(history);
        byte[] decrypted = decryptIfNeeded(history, rawBytes);
        String outName = history.getFilename().replace(".pfbackup.enc", ".pfbackup.json");
        if (outName.equals(history.getFilename())) {
            outName = history.getFilename() + ".decrypted.json";
        }
        return new DecryptedSnapshotResource(outName, decrypted);
    }

    @Override
    @Transactional
    public BackupDtos.RestoreResultDto restoreBackup(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String actor = SecurityUtils.currentUsername();
        String terminalCode = SecurityUtils.currentTerminalCode();

        BackupHistory history = backupHistoryRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Backup record not found: " + id));

        if (!"PFBACKUP_AES256".equals(history.getSnapshotFormat())) {
            throw new BusinessRuleException("UNSUPPORTED_RESTORE_FORMAT", "Only tenant-isolated .pfbackup.enc snapshots support one-click restore.");
        }

        byte[] rawBytes = loadRawBytes(history);
        byte[] decryptedJson = cryptoService.decryptAndDecompress(rawBytes);
        Map<String, Object> snapshot = objectMapper.readValue(decryptedJson, new TypeReference<>() {});

        String snapshotTenantId = String.valueOf(snapshot.getOrDefault("tenantId", ""));
        if (!tenantId.toString().equals(snapshotTenantId)) {
            throw new BusinessRuleException("CROSS_TENANT_RESTORE_FORBIDDEN", "Snapshot tenantId does not match active pharmacy.");
        }

        Object tablesObj = snapshot.get("tables");
        if (!(tablesObj instanceof Map<?, ?> rawTables)) {
            throw new BusinessRuleException("INVALID_SNAPSHOT_STRUCTURE", "Snapshot payload missing tables section.");
        }

        Map<String, Map<String, String>> columnTypesByTable = loadColumnTypes();

        // Delete strictly tenant rows in reverse FK order (child -> parent)
        List<String> deleteOrder = new ArrayList<>(SNAPSHOT_TABLES);
        Collections.reverse(deleteOrder);
        for (String table : deleteOrder) {
            jdbcTemplate.update("DELETE FROM " + table + " WHERE tenant_id = ?", tenantId);
        }

        int restoredTables = 0;
        long restoredRows = 0;

        for (String table : SNAPSHOT_TABLES) {
            Object tableRowsObj = rawTables.get(table);
            if (!(tableRowsObj instanceof List<?> rows) || rows.isEmpty()) {
                continue;
            }
            Map<String, String> colTypes = columnTypesByTable.getOrDefault(table, Map.of());
            restoredTables++;
            for (Object rowObj : rows) {
                if (!(rowObj instanceof Map<?, ?> rowMap)) {
                    continue;
                }
                insertRestoredRow(table, tenantId, rowMap, colTypes);
                restoredRows++;
            }
        }

        for (String seqTable : SERIAL_ID_TABLES) {
            jdbcTemplate.queryForObject(
                    "SELECT setval(pg_get_serial_sequence(?, 'id'), COALESCE((SELECT MAX(id) FROM " + seqTable + "), 1), true)",
                    Long.class,
                    seqTable
            );
        }

        Instant restoredAt = Instant.now();
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.BACKUP_RESTORED,
                "BackupHistory",
                String.valueOf(history.getId()),
                actor,
                terminalCode,
                "Restored tenant snapshot " + history.getFilename() + " (" + restoredRows + " rows across " + restoredTables + " tables)",
                null,
                Map.of("backupId", id, "filename", history.getFilename(), "restoredRows", restoredRows)
        ));

        return new BackupDtos.RestoreResultDto(id, history.getFilename(), restoredTables, restoredRows, restoredAt);
    }

    private byte[] exportTenantSnapshotJson(UUID tenantId, String tenantSlug, Instant exportedAt) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("format", "pharmaflow-tenant-snapshot-v2");
        snapshot.put("tenantId", tenantId.toString());
        snapshot.put("tenantSlug", tenantSlug);
        snapshot.put("exportedAt", exportedAt.toString());

        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        for (String table : SNAPSHOT_TABLES) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT * FROM " + table + " WHERE tenant_id = ?",
                    tenantId
            );
            List<Map<String, Object>> normalized = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                Map<String, Object> clean = new LinkedHashMap<>();
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    clean.put(entry.getKey(), normalizeExportValue(entry.getValue()));
                }
                normalized.add(clean);
            }
            tables.put(table, normalized);
        }
        snapshot.put("tables", tables);
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(snapshot);
    }

    private @Nullable Object normalizeExportValue(@Nullable Object val) {
        if (val == null) return null;
        if ("org.postgresql.util.PGobject".equals(val.getClass().getName())) {
            return val.toString();
        }
        if (val instanceof Timestamp ts) {
            return ts.toInstant().toString();
        }
        if (val instanceof Date d) {
            return d.toLocalDate().toString();
        }
        if (val instanceof UUID u) {
            return u.toString();
        }
        return val;
    }

    private void insertRestoredRow(
            String table,
            UUID tenantId,
            Map<?, ?> rawRow,
            Map<String, String> colTypes
    ) {
        List<String> cols = new ArrayList<>();
        List<String> placeholders = new ArrayList<>();
        List<@Nullable Object> args = new ArrayList<>();

        for (Map.Entry<?, ?> entry : rawRow.entrySet()) {
            String col = String.valueOf(entry.getKey());
            String udt = colTypes.get(col);
            if (udt == null) {
                continue;
            }
            Object rawVal = "tenant_id".equals(col) ? tenantId.toString() : entry.getValue();
            cols.add(col);
            if ("jsonb".equalsIgnoreCase(udt) || "json".equalsIgnoreCase(udt)) {
                placeholders.add("?::jsonb");
            } else {
                placeholders.add("?");
            }
            args.add(convertRestoreValue(rawVal, udt));
        }

        String sql = "INSERT INTO " + table + " (" + String.join(", ", cols) + ") VALUES (" + String.join(", ", placeholders) + ")";
        jdbcTemplate.update(sql, args.toArray());
    }

    private @Nullable Object convertRestoreValue(@Nullable Object val, String udt) {
        if (val == null) {
            return null;
        }
        String type = udt.toLowerCase();
        if ("uuid".equals(type)) {
            return UUID.fromString(String.valueOf(val));
        }
        if ("timestamptz".equals(type) || "timestamp".equals(type)) {
            return Timestamp.from(Instant.parse(String.valueOf(val)));
        }
        if ("date".equals(type)) {
            return Date.valueOf(LocalDate.parse(String.valueOf(val)));
        }
        if ("int8".equals(type) || "bigint".equals(type)) {
            return val instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(val));
        }
        if ("int4".equals(type) || "integer".equals(type)) {
            return val instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(val));
        }
        if ("numeric".equals(type) || "decimal".equals(type)) {
            return new BigDecimal(String.valueOf(val));
        }
        if ("bool".equals(type) || "boolean".equals(type)) {
            return val instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(val));
        }
        if ("jsonb".equals(type) || "json".equals(type)) {
            return val instanceof String s ? s : objectMapper.writeValueAsString(val);
        }
        return String.valueOf(val);
    }

    private Map<String, Map<String, String>> loadColumnTypes() {
        Map<String, Map<String, String>> map = new HashMap<>();
        jdbcTemplate.query(
                "SELECT table_name, column_name, udt_name FROM information_schema.columns WHERE table_schema = 'public'",
                rs -> {
                    String t = rs.getString("table_name");
                    String c = rs.getString("column_name");
                    String u = rs.getString("udt_name");
                    map.computeIfAbsent(t, ignored -> new LinkedHashMap<>()).put(c, u);
                }
        );
        return map;
    }

    private byte[] loadRawBytes(BackupHistory history) {
        if (!history.getStoragePath().isBlank() && Files.exists(Path.of(history.getStoragePath()))) {
            return localAdapter.readSnapshotBytes(history.getStoragePath());
        }
        byte[] cloudBytes = tryFetchFromCloud(history);
        if (cloudBytes != null) {
            return cloudBytes;
        }
        throw new NotFoundException("Backup file not available locally or in configured cloud storage: " + history.getFilename());
    }

    private byte @Nullable [] tryFetchFromCloud(BackupHistory history) {
        if ("R2_SYNCED".equals(history.getR2Status()) && history.getR2ObjectKey() != null
                && cloudBackupPort.isProviderConfigured(CloudProvider.CLOUDFLARE_R2)) {
            return cloudBackupPort.downloadEncryptedSnapshot(CloudProvider.CLOUDFLARE_R2, history.getR2ObjectKey());
        }
        if ("B2_SYNCED".equals(history.getB2Status()) && history.getB2ObjectKey() != null
                && cloudBackupPort.isProviderConfigured(CloudProvider.BACKBLAZE_B2)) {
            return cloudBackupPort.downloadEncryptedSnapshot(CloudProvider.BACKBLAZE_B2, history.getB2ObjectKey());
        }
        if ("S3_SYNCED".equals(history.getS3Status()) && history.getS3ObjectKey() != null
                && cloudBackupPort.isProviderConfigured(CloudProvider.AWS_S3)) {
            return cloudBackupPort.downloadEncryptedSnapshot(CloudProvider.AWS_S3, history.getS3ObjectKey());
        }
        return null;
    }

    private byte[] decryptIfNeeded(BackupHistory history, byte[] rawBytes) {
        if ("PFBACKUP_AES256".equals(history.getSnapshotFormat())) {
            return cryptoService.decryptAndDecompress(rawBytes);
        }
        return rawBytes;
    }

    private void fanOutCloudUploadsAsync(
            Long backupId,
            UUID tenantId,
            String objectKey,
            byte[] encryptedBytes,
            boolean r2Ready,
            boolean b2Ready,
            boolean s3Ready
    ) {
        CompletableFuture.runAsync(() -> {
            String r2Result = r2Ready ? uploadSingle(CloudProvider.CLOUDFLARE_R2, "R2_SYNCED", objectKey, encryptedBytes) : "SKIPPED_NOT_CONFIGURED";
            String b2Result = b2Ready ? uploadSingle(CloudProvider.BACKBLAZE_B2, "B2_SYNCED", objectKey, encryptedBytes) : "SKIPPED_NOT_CONFIGURED";
            String s3Result = s3Ready ? uploadSingle(CloudProvider.AWS_S3, "S3_SYNCED", objectKey, encryptedBytes) : "SKIPPED_NOT_CONFIGURED";

            transactionTemplate.executeWithoutResult(status ->
                    backupHistoryRepository.findByIdAndTenantId(backupId, tenantId).ifPresent(entity -> {
                        entity.setR2Status(r2Result);
                        entity.setB2Status(b2Result);
                        entity.setS3Status(s3Result);
                        backupHistoryRepository.save(entity);
                        eventPublisher.publishEvent(new BackupCompletedEvent(tenantId, entity.getFilename(), s3Result));
                    })
            );
        }, virtualExecutor);
    }

    private String uploadSingle(CloudProvider provider, String successStatus, String objectKey, byte[] encryptedBytes) {
        try {
            cloudBackupPort.uploadEncryptedSnapshot(provider, objectKey, encryptedBytes);
            return successStatus;
        } catch (Exception ex) {
            log.warn("Cloud backup upload failed for {} key={}: {}", provider, objectKey, ex.getMessage());
            return "FAILED";
        }
    }

    private BackupDtos.CloudTargetStatusDto cloudTargetStatus(CloudProvider provider, String displayName) {
        boolean configured = cloudBackupPort.isProviderConfigured(provider);
        return new BackupDtos.CloudTargetStatusDto(
                provider.name(),
                displayName,
                configured ? "ACTIVE" : "READY_AWAITING_KEYS",
                cloudBackupPort.getConfiguredBucket(provider),
                configured
        );
    }

    private static boolean isTigrisEndpoint(@Nullable String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return false;
        }
        String normalized = endpoint.toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("storage.dev") || normalized.contains("tigris");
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
                h.getEncryptionAlgorithm(),
                h.getSnapshotFormat(),
                h.getLocalStatus(),
                h.getR2Status(),
                h.getR2ObjectKey(),
                h.getB2Status(),
                h.getB2ObjectKey(),
                h.getS3Status(),
                h.getS3ObjectKey(),
                h.getCreatedAt()
        );
    }

    private static String truncate(String val, int max) {
        return val.length() <= max ? val : val.substring(0, max);
    }
}
