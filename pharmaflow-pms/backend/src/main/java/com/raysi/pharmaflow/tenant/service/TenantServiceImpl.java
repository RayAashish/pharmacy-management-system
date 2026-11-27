package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.CalendarMode;
import com.raysi.pharmaflow.tenant.model.PaperSize;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.model.TenantSettings;
import com.raysi.pharmaflow.tenant.model.Terminal;
import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.model.UserRole;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import com.raysi.pharmaflow.tenant.repository.TenantSettingsRepository;
import com.raysi.pharmaflow.tenant.repository.TerminalRepository;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class TenantServiceImpl implements TenantService {

    private static final Set<String> VALID_TIERS = Set.of("TRIAL", "STANDARD", "PRO", "ENTERPRISE");

    private final TenantRepository tenantRepository;
    private final TenantSettingsRepository tenantSettingsRepository;
    private final TerminalRepository terminalRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final JdbcTemplate jdbcTemplate;

    public TenantServiceImpl(
            TenantRepository tenantRepository,
            TenantSettingsRepository tenantSettingsRepository,
            TerminalRepository terminalRepository,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            JdbcTemplate jdbcTemplate
    ) {
        this.tenantRepository = tenantRepository;
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.terminalRepository = terminalRepository;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.PublicStoreProfileDto getPublicStoreProfile(@Nullable String tenantSlug) {
        String slug = tenantSlug != null && !tenantSlug.isBlank()
                ? tenantSlug.trim().toLowerCase()
                : TenantContext.DEFAULT_TENANT_SLUG;
        Tenant tenant = tenantRepository.findByTenantSlugIgnoreCase(slug)
                .orElseGet(() -> tenantRepository.findById(TenantContext.DEFAULT_TENANT_ID)
                        .orElseThrow(() -> new NotFoundException("Default tenant not initialized")));
        TenantSettings settings = loadSettings(tenant.getId());
        return new TenantDtos.PublicStoreProfileDto(
                tenant.getId(),
                tenant.getTenantSlug(),
                settings.getStoreName(),
                settings.getTagline(),
                settings.getLogoUrl(),
                settings.getCalendarMode(),
                settings.getCurrencySymbol()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.TerminalDto> listPublicTerminals(@Nullable String tenantSlug) {
        String slug = tenantSlug != null && !tenantSlug.isBlank()
                ? tenantSlug.trim().toLowerCase()
                : TenantContext.DEFAULT_TENANT_SLUG;
        Tenant tenant = tenantRepository.findByTenantSlugIgnoreCase(slug)
                .orElseGet(() -> tenantRepository.findById(TenantContext.DEFAULT_TENANT_ID)
                        .orElseThrow(() -> new NotFoundException("Default tenant not initialized")));
        return terminalRepository.findByTenantIdAndActiveTrueOrderByIdAsc(tenant.getId())
                .stream()
                .map(this::toTerminalDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.StoreSettingsDto getStoreSettings() {
        return getStoreSettingsForTenant(SecurityUtils.currentTenantId(), SecurityUtils.currentTenantSlug());
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.StoreSettingsDto getStoreSettingsForTenant(UUID tenantId, String tenantSlug) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            return new TenantDtos.StoreSettingsDto(
                    TenantContext.PLATFORM_TENANT_ID,
                    TenantContext.PLATFORM_TENANT_SLUG,
                    "PharmaFlow SaaS Control Plane",
                    "PharmaFlow Cloud Control Plane",
                    "Multi-Tenant Pharmacy Operations & Cloud Backup Console",
                    "/logo.svg",
                    "PLATFORM-ROOT",
                    "PLATFORM-ROOT",
                    "Cloud Control Plane",
                    "+0000000000",
                    "superadmin@pharmaflow.io",
                    "PharmaFlow SaaS Platform",
                    PaperSize.A4,
                    CalendarMode.AD_ONLY,
                    "2026-27",
                    "$",
                    Instant.now()
            );
        }
        TenantSettings settings = loadSettings(tenantId);
        return toDto(settings, tenantSlug);
    }

    @Override
    @Transactional
    public TenantDtos.StoreSettingsDto updateStoreSettings(TenantDtos.UpdateStoreSettingsRequest req) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        TenantSettings settings = loadSettings(tenantId);
        TenantDtos.StoreSettingsDto before = toDto(settings, tenantSlug);

        settings.setStoreName(req.storeName().trim());
        settings.setLegalName(req.legalName().trim());
        settings.setTagline(req.tagline() != null ? req.tagline().trim() : "");
        settings.setLogoUrl(req.logoUrl().trim());
        settings.setLicenseNumber(req.licenseNumber().trim());
        settings.setTaxRegistrationNo(req.taxRegistrationNo().trim());
        settings.setAddress(req.address().trim());
        settings.setPhone(req.phone().trim());
        settings.setEmail(req.email() != null ? req.email().trim() : "");
        settings.setReceiptFooter(req.receiptFooter().trim());
        settings.setReceiptPaperSize(req.receiptPaperSize());
        settings.setCalendarMode(req.calendarMode());
        settings.setFiscalYearCode(req.fiscalYearCode().trim());
        settings.setCurrencySymbol(req.currencySymbol().trim());
        settings.setUpdatedAt(Instant.now());

        TenantSettings saved = tenantSettingsRepository.save(settings);

        tenantRepository.findById(tenantId).ifPresent(t -> {
            t.setPharmacyName(saved.getStoreName());
            t.setLegalEntityName(saved.getLegalName());
            t.setDrugLicenseNo(saved.getLicenseNumber());
            t.setTaxId(saved.getTaxRegistrationNo());
            t.setAddress(saved.getAddress());
            t.setPhone(saved.getPhone());
            tenantRepository.save(t);
        });

        TenantDtos.StoreSettingsDto after = toDto(saved, tenantSlug);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SETTINGS_UPDATED,
                "TenantSettings",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated white-label store settings for " + saved.getStoreName(),
                before,
                after
        ));

        return after;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.TerminalDto> listTerminals(boolean activeOnly) {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<Terminal> terminals = activeOnly
                ? terminalRepository.findByTenantIdAndActiveTrueOrderByIdAsc(tenantId)
                : terminalRepository.findByTenantIdOrderByIdAsc(tenantId);
        return terminals.stream().map(this::toTerminalDto).toList();
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto createTerminal(TenantDtos.CreateTerminalRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String code = request.code().trim();
        if (terminalRepository.existsByTenantIdAndCodeIgnoreCase(tenantId, code)) {
            throw new BusinessRuleException("DUPLICATE_TERMINAL", "Terminal code already exists: " + code);
        }
        Terminal saved = terminalRepository.save(new Terminal(tenantId, code, request.name().trim(), request.terminalType()));
        return toTerminalDto(saved);
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto toggleTerminal(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Terminal terminal = terminalRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + id));
        terminal.setActive(!terminal.isActive());
        return toTerminalDto(terminalRepository.save(terminal));
    }

    @Override
    @Transactional
    public void touchTerminalHeartbeat(String terminalCode) {
        UUID tenantId = SecurityUtils.currentTenantId();
        terminalRepository.findByTenantIdAndCodeIgnoreCase(tenantId, terminalCode.trim()).ifPresent(terminal -> {
            terminal.setLastSeenAt(Instant.now());
            terminalRepository.save(terminal);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.UserAccountDto> listUsers() {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        return userAccountRepository.findByTenantIdOrderByIdAsc(tenantId).stream()
                .map(u -> toUserDto(u, tenantSlug))
                .toList();
    }

    @Override
    @Transactional
    public TenantDtos.UserAccountDto createUser(TenantDtos.CreateUserRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        if (request.role() == UserRole.SUPER_ADMIN) {
            throw new BusinessRuleException("INVALID_ROLE", "Cannot assign SUPER_ADMIN inside a pharmacy tenant");
        }
        String username = request.username().trim().toLowerCase();
        if (userAccountRepository.existsByTenantIdAndUsernameIgnoreCase(tenantId, username)) {
            throw new BusinessRuleException("DUPLICATE_USER", "Username already exists in this pharmacy: " + username);
        }
        String passwordHash = passwordEncoder.encode(request.password());
        String pinHash = request.pin() != null && !request.pin().isBlank()
                ? passwordEncoder.encode(request.pin().trim())
                : null;
        String email = request.email() != null && !request.email().isBlank() ? request.email().trim().toLowerCase() : null;
        UserAccount created = userAccountRepository.save(
                new UserAccount(tenantId, username, email, request.fullName().trim(), passwordHash, pinHash, request.role())
        );
        return toUserDto(created, tenantSlug);
    }

    @Override
    @Transactional
    public TenantDtos.UserAccountDto updateUser(Long id, TenantDtos.UpdateUserRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String tenantSlug = SecurityUtils.currentTenantSlug();
        if (request.role() == UserRole.SUPER_ADMIN) {
            throw new BusinessRuleException("INVALID_ROLE", "Cannot assign SUPER_ADMIN inside a pharmacy tenant");
        }
        UserAccount user = userAccountRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
        if (("admin".equalsIgnoreCase(user.getUsername()) || user.getRole() == UserRole.ADMIN) && !request.active()) {
            long activeAdmins = userAccountRepository.findByTenantIdOrderByIdAsc(tenantId).stream()
                    .filter(u -> u.isActive() && u.getRole() == UserRole.ADMIN && !u.getId().equals(user.getId()))
                    .count();
            if (activeAdmins == 0) {
                throw new BusinessRuleException("PROTECTED_ADMIN", "At least one active Admin must remain enabled");
            }
        }
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setActive(request.active());
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        if (request.pin() != null && !request.pin().isBlank()) {
            user.setPinHash(passwordEncoder.encode(request.pin().trim()));
        }
        user.setUpdatedAt(Instant.now());
        return toUserDto(userAccountRepository.save(user), tenantSlug);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.PlatformTenantSummaryDto> listPlatformTenants() {
        List<Tenant> tenants = tenantRepository.findByTenantSlugNotOrderByCreatedAtDesc(TenantContext.PLATFORM_TENANT_SLUG);

        Map<UUID, Long> invoiceCounts = new HashMap<>();
        jdbcTemplate.query(
                "SELECT tenant_id, COUNT(*) AS cnt FROM sales_bills WHERE status <> 'HELD' GROUP BY tenant_id",
                rs -> {
                    invoiceCounts.put((UUID) rs.getObject("tenant_id"), rs.getLong("cnt"));
                }
        );

        record BackupMeta(Instant at, String status) {}
        Map<UUID, BackupMeta> lastBackups = new HashMap<>();
        jdbcTemplate.query(
                "SELECT DISTINCT ON (tenant_id) tenant_id, created_at, status FROM backup_history ORDER BY tenant_id, created_at DESC",
                rs -> {
                    Timestamp ts = rs.getTimestamp("created_at");
                    lastBackups.put(
                            (UUID) rs.getObject("tenant_id"),
                            new BackupMeta(ts != null ? ts.toInstant() : Instant.now(), rs.getString("status"))
                    );
                }
        );

        return tenants.stream().map(t -> {
            BackupMeta bk = lastBackups.get(t.getId());
            return new TenantDtos.PlatformTenantSummaryDto(
                    t.getId(),
                    t.getTenantSlug(),
                    t.getPharmacyName(),
                    t.getLegalEntityName(),
                    t.getEmail(),
                    t.getPhone(),
                    t.getSubscriptionTier(),
                    t.getStatus(),
                    terminalRepository.countByTenantIdAndActiveTrue(t.getId()),
                    userAccountRepository.countByTenantId(t.getId()),
                    invoiceCounts.getOrDefault(t.getId(), 0L),
                    bk != null ? bk.at() : null,
                    bk != null ? bk.status() : null,
                    t.getCreatedAt()
            );
        }).toList();
    }

    @Override
    @Transactional
    public TenantDtos.PlatformTenantSummaryDto updateTenantStatus(UUID tenantId, String status) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot modify platform root tenant");
        }
        String normalized = status.trim().toUpperCase();
        if (!"ACTIVE".equals(normalized) && !"SUSPENDED".equals(normalized)) {
            throw new BusinessRuleException("INVALID_STATUS", "Status must be ACTIVE or SUSPENDED");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        tenant.setStatus(normalized);
        tenantRepository.save(tenant);
        return listPlatformTenants().stream()
                .filter(t -> t.id().equals(tenantId))
                .findFirst()
                .orElseThrow();
    }

    @Override
    @Transactional
    public TenantDtos.PlatformTenantSummaryDto updateTenantTier(UUID tenantId, String tier) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot modify platform root tenant");
        }
        String normalized = tier.trim().toUpperCase();
        if (!VALID_TIERS.contains(normalized)) {
            throw new BusinessRuleException("INVALID_TIER", "Tier must be TRIAL, STANDARD, PRO, or ENTERPRISE");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        tenant.setSubscriptionTier(normalized);
        tenantRepository.save(tenant);
        return listPlatformTenants().stream()
                .filter(t -> t.id().equals(tenantId))
                .findFirst()
                .orElseThrow();
    }

    private TenantSettings loadSettings(UUID tenantId) {
        return tenantSettingsRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant settings not initialized for " + tenantId));
    }

    private TenantDtos.StoreSettingsDto toDto(TenantSettings s, String tenantSlug) {
        return new TenantDtos.StoreSettingsDto(
                s.getTenantId(),
                tenantSlug,
                s.getStoreName(),
                s.getLegalName(),
                s.getTagline(),
                s.getLogoUrl(),
                s.getLicenseNumber(),
                s.getTaxRegistrationNo(),
                s.getAddress(),
                s.getPhone(),
                s.getEmail(),
                s.getReceiptFooter(),
                s.getReceiptPaperSize(),
                s.getCalendarMode(),
                s.getFiscalYearCode(),
                s.getCurrencySymbol(),
                s.getUpdatedAt()
        );
    }

    private TenantDtos.TerminalDto toTerminalDto(Terminal t) {
        return new TenantDtos.TerminalDto(
                t.getId() != null ? t.getId() : 0L,
                t.getCode(),
                t.getName(),
                t.getTerminalType(),
                t.isActive(),
                t.getLastSeenAt()
        );
    }

    private TenantDtos.UserAccountDto toUserDto(UserAccount u, String tenantSlug) {
        return new TenantDtos.UserAccountDto(
                u.getId() != null ? u.getId() : 0L,
                u.getTenantId(),
                tenantSlug,
                u.getUsername(),
                u.getEmail(),
                u.getFullName(),
                u.getRole(),
                u.isActive(),
                u.getPinHash() != null && !u.getPinHash().isBlank(),
                u.getCreatedAt()
        );
    }
}
