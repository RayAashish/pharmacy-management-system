package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.model.TenantSettings;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import com.raysi.pharmaflow.tenant.repository.TenantSettingsRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class TenantLogoService {

    private static final long MAX_LOGO_BYTES = 2L * 1024 * 1024;
    private static final List<String> EXTENSIONS = List.of("png", "jpg", "jpeg", "svg", "webp");

    private final TenantRepository tenantRepository;
    private final TenantSettingsRepository tenantSettingsRepository;
    private final TenantService tenantService;
    private final ApplicationEventPublisher eventPublisher;
    private final String configuredUploadDir;
    private final String configuredBackupDir;

    public TenantLogoService(
            TenantRepository tenantRepository,
            TenantSettingsRepository tenantSettingsRepository,
            TenantService tenantService,
            ApplicationEventPublisher eventPublisher,
            @Value("${pharmaflow.upload.dir:auto}") String configuredUploadDir,
            @Value("${pharmaflow.backup.local-dir:auto}") String configuredBackupDir
    ) {
        this.tenantRepository = tenantRepository;
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.tenantService = tenantService;
        this.eventPublisher = eventPublisher;
        this.configuredUploadDir = configuredUploadDir;
        this.configuredBackupDir = configuredBackupDir;
    }

    @Transactional
    public TenantDtos.StoreSettingsDto uploadLogo(MultipartFile file) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        if (file.isEmpty()) {
            throw new BusinessRuleException("EMPTY_LOGO_FILE", "Please select a PNG, JPEG, SVG, or WEBP logo image.");
        }
        if (file.getSize() > MAX_LOGO_BYTES) {
            throw new BusinessRuleException("LOGO_TOO_LARGE", "Store logo exceeds 2 MB maximum upload size.");
        }

        String ext = resolveExtension(file);
        if (ext == null) {
            throw new BusinessRuleException("UNSUPPORTED_LOGO_FORMAT", "Logo must be a valid PNG, JPG, SVG, or WEBP file.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessRuleException("LOGO_READ_FAILED", "Failed to read uploaded logo: " + ex.getMessage());
        }
        if (!matchesImageSignature(ext, bytes)) {
            throw new BusinessRuleException("INVALID_LOGO_CONTENT", "Uploaded file content does not match an image or SVG graphic.");
        }

        Path tenantDir = resolveUploadRoot().resolve(sanitizeSlug(tenantSlug));
        try {
            Files.createDirectories(tenantDir);
            for (String candidateExt : EXTENSIONS) {
                Files.deleteIfExists(tenantDir.resolve("logo." + candidateExt));
            }
            Files.write(tenantDir.resolve("logo." + ext), bytes);
        } catch (IOException ex) {
            throw new BusinessRuleException("LOGO_STORAGE_FAILED", "Unable to store logo image: " + ex.getMessage());
        }

        TenantSettings settings = tenantSettingsRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant settings not found for " + tenantId));
        String versionUrl = "/api/v1/tenant/logo/" + sanitizeSlug(tenantSlug) + "?v=" + Instant.now().toEpochMilli();
        settings.setLogoUrl(versionUrl);
        settings.setUpdatedAt(Instant.now());
        tenantSettingsRepository.saveAndFlush(settings);

        TenantDtos.StoreSettingsDto updated = tenantService.getStoreSettingsForTenant(tenantId, tenantSlug);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SETTINGS_UPDATED,
                "TenantLogo",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Uploaded custom store logo (" + ext.toUpperCase(Locale.ROOT) + ", " + bytes.length + " bytes)",
                null,
                Map.of("logoUrl", versionUrl)
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));
        return updated;
    }

    @Transactional
    public TenantDtos.StoreSettingsDto resetLogo() {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        Path tenantDir = resolveUploadRoot().resolve(sanitizeSlug(tenantSlug));
        for (String ext : EXTENSIONS) {
            try {
                Files.deleteIfExists(tenantDir.resolve("logo." + ext));
            } catch (IOException ignored) {
            }
        }
        TenantSettings settings = tenantSettingsRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant settings not found for " + tenantId));
        settings.setLogoUrl("/logo.svg");
        settings.setUpdatedAt(Instant.now());
        tenantSettingsRepository.saveAndFlush(settings);

        TenantDtos.StoreSettingsDto updated = tenantService.getStoreSettingsForTenant(tenantId, tenantSlug);
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));
        return updated;
    }

    public LogoPayload loadLogo(String rawTenantSlug) {
        String slug = sanitizeSlug(rawTenantSlug);
        Tenant tenant = tenantRepository.findByTenantSlugIgnoreCase(slug).orElse(null);
        Path tenantDir = resolveUploadRoot().resolve(slug);
        for (String ext : EXTENSIONS) {
            Path p = tenantDir.resolve("logo." + ext);
            if (Files.isRegularFile(p)) {
                try {
                    return new LogoPayload(Files.readAllBytes(p), mediaTypeForExt(ext));
                } catch (IOException ex) {
                    break;
                }
            }
        }
        if (tenant == null) {
            throw new NotFoundException("Tenant logo not found for " + slug);
        }
        throw new NotFoundException("Custom uploaded logo not found for " + slug);
    }

    private Path resolveUploadRoot() {
        if (configuredUploadDir != null && !configuredUploadDir.isBlank() && !"auto".equalsIgnoreCase(configuredUploadDir)) {
            return Path.of(configuredUploadDir).toAbsolutePath().normalize();
        }
        if (configuredBackupDir != null && !configuredBackupDir.isBlank() && !"auto".equalsIgnoreCase(configuredBackupDir)) {
            return Path.of(configuredBackupDir).toAbsolutePath().normalize().resolveSibling("uploads");
        }
        Path parentUploads = Path.of("../uploads").toAbsolutePath().normalize();
        if (Files.isDirectory(Path.of("../frontend").toAbsolutePath().normalize())) {
            return parentUploads;
        }
        return Path.of("uploads").toAbsolutePath().normalize();
    }

    private static String sanitizeSlug(String slug) {
        return slug.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }

    private static String resolveExtension(MultipartFile file) {
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        if (name.endsWith(".png") || contentType.contains("png")) return "png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg") || contentType.contains("jpeg")) return "jpg";
        if (name.endsWith(".svg") || contentType.contains("svg")) return "svg";
        if (name.endsWith(".webp") || contentType.contains("webp")) return "webp";
        return null;
    }

    private static boolean matchesImageSignature(String ext, byte[] bytes) {
        if (bytes.length < 4) return false;
        return switch (ext) {
            case "png" -> bytes[0] == (byte) 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47;
            case "jpg" -> bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8;
            case "webp" -> bytes.length >= 12
                    && new String(bytes, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                    && new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("WEBP");
            case "svg" -> new String(bytes, 0, Math.min(bytes.length, 512), StandardCharsets.UTF_8)
                    .toLowerCase(Locale.ROOT).contains("<svg");
            default -> false;
        };
    }

    private static String mediaTypeForExt(String ext) {
        return switch (ext) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "svg" -> "image/svg+xml";
            case "webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    public record LogoPayload(byte[] bytes, String contentType) {}
}
