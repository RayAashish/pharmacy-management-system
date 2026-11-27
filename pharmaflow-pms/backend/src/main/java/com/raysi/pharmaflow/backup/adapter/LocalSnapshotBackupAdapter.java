package com.raysi.pharmaflow.backup.adapter;

import com.raysi.pharmaflow.backup.port.CloudBackupPort;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(name = "pharmaflow.backup.provider", havingValue = "local", matchIfMissing = true)
public class LocalSnapshotBackupAdapter implements CloudBackupPort {

    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC);
    private static final Pattern PG_URL_PATTERN = Pattern.compile("^jdbc:postgresql://([^:/]+)(?::(\\d+))?/([^?]+).*$");
    private static final List<String> PG_DUMP_CANDIDATES = List.of(
            "/opt/homebrew/bin/pg_dump",
            "/usr/local/bin/pg_dump",
            "/usr/bin/pg_dump",
            "pg_dump"
    );

    private final String configuredDir;
    private final String jdbcUrl;
    private final String dbUsername;
    private final String dbPassword;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public LocalSnapshotBackupAdapter(
            @Value("${pharmaflow.backup.local-dir:auto}") String configuredDir,
            @Value("${spring.datasource.url}") String jdbcUrl,
            @Value("${spring.datasource.username}") String dbUsername,
            @Value("${spring.datasource.password:}") String dbPassword,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.configuredDir = configuredDir;
        this.jdbcUrl = jdbcUrl;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public String adapterType() {
        return "LOCAL_SNAPSHOT";
    }

    @Override
    public BackupSnapshotResult createSnapshot(String triggeredBy, String notes) {
        Path backupDir = resolveBackupDirectory();
        try {
            Files.createDirectories(backupDir);
            String timestamp = FILE_TS.format(Instant.now());
            String baseNote = notes.isBlank() ? "On-demand snapshot" : notes.trim();

            String pgDumpBin = findPgDump();
            Matcher matcher = PG_URL_PATTERN.matcher(jdbcUrl);
            if (pgDumpBin != null && matcher.matches()) {
                String host = matcher.group(1);
                String port = matcher.group(2) != null ? matcher.group(2) : "5432";
                String dbName = matcher.group(3);
                String filename = "pharmaflow-snapshot-" + timestamp + ".sql";
                Path target = backupDir.resolve(filename);

                ProcessBuilder pb = new ProcessBuilder(
                        pgDumpBin,
                        "--format=plain",
                        "--no-owner",
                        "--no-acl",
                        "-h", host,
                        "-p", port,
                        "-U", dbUsername,
                        "-f", target.toString(),
                        dbName
                );
                if (!dbPassword.isBlank()) {
                    pb.environment().put("PGPASSWORD", dbPassword);
                }
                pb.redirectErrorStream(true);
                Process process = pb.start();
                String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                boolean finished = process.waitFor(30, TimeUnit.SECONDS);
                if (finished && process.exitValue() == 0 && Files.exists(target) && Files.size(target) > 0) {
                    return finalizeFileResult(filename, target, baseNote + " (pg_dump SQL)");
                }
                Files.deleteIfExists(target);
                baseNote = baseNote + " (logical JSON fallback; pg_dump note: " + truncate(output, 80) + ")";
            }

            String jsonFilename = "pharmaflow-snapshot-" + timestamp + ".json";
            Path jsonTarget = backupDir.resolve(jsonFilename);
            byte[] payload = buildLogicalJsonSnapshot();
            Files.write(jsonTarget, payload);
            return finalizeFileResult(jsonFilename, jsonTarget, baseNote);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessRuleException("BACKUP_INTERRUPTED", "Backup snapshot interrupted");
        } catch (Exception ex) {
            throw new BusinessRuleException("BACKUP_FAILED", "Failed to create backup snapshot: " + ex.getMessage());
        }
    }

    private BackupSnapshotResult finalizeFileResult(String filename, Path target, String notes) throws Exception {
        byte[] bytes = Files.readAllBytes(target);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(bytes);
        StringBuilder hex = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return new BackupSnapshotResult(
                filename,
                target.toAbsolutePath().normalize().toString(),
                adapterType(),
                bytes.length,
                hex.toString(),
                truncate(notes, 300)
        );
    }

    private byte[] buildLogicalJsonSnapshot() {
        List<String> tables = List.of(
                "store_settings", "users", "terminals", "catalog_items",
                "suppliers", "stock_batches", "purchase_invoices", "purchase_items",
                "stock_adjustments", "sales_bills", "sales_bill_items", "bill_payments",
                "controlled_drug_entries", "audit_logs"
        );
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("exportedAt", Instant.now().toString());
        snapshot.put("format", "pharmaflow-logical-snapshot-v1");
        Map<String, Object> data = new LinkedHashMap<>();
        for (String table : tables) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM " + table);
            data.put(table, rows);
        }
        snapshot.put("tables", data);
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(snapshot);
    }

    private Path resolveBackupDirectory() {
        if ("auto".equalsIgnoreCase(configuredDir) || configuredDir.isBlank()) {
            Path parentBackups = Path.of("../backups").toAbsolutePath().normalize();
            if (Files.isDirectory(parentBackups) || Files.exists(Path.of("../frontend").toAbsolutePath().normalize())) {
                return parentBackups;
            }
            return Path.of("backups").toAbsolutePath().normalize();
        }
        return Path.of(configuredDir).toAbsolutePath().normalize();
    }

    private @org.jspecify.annotations.Nullable String findPgDump() {
        for (String candidate : PG_DUMP_CANDIDATES) {
            if (candidate.startsWith("/")) {
                if (Files.isExecutable(Path.of(candidate))) {
                    return candidate;
                }
            } else {
                try {
                    Process proc = new ProcessBuilder("which", candidate).start();
                    if (proc.waitFor(3, TimeUnit.SECONDS) && proc.exitValue() == 0) {
                        String found = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                        if (!found.isEmpty()) {
                            return found;
                        }
                    }
                } catch (IOException | InterruptedException ignored) {
                    if (ignored instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
        return null;
    }

    private static String truncate(String val, int max) {
        if (val.length() <= max) {
            return val;
        }
        return val.substring(0, max);
    }
}
