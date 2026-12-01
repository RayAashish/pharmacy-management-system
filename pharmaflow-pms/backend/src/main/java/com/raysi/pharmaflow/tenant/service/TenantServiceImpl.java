package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.service.BackupService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.model.AuditLog;
import com.raysi.pharmaflow.compliance.repository.AuditLogRepository;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.CalendarMode;
import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp;
import com.raysi.pharmaflow.tenant.model.PaperSize;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.model.TenantSettings;
import com.raysi.pharmaflow.tenant.model.Terminal;
import com.raysi.pharmaflow.tenant.model.TerminalType;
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
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class TenantServiceImpl implements TenantService {

    private static final Set<String> VALID_TIERS = Set.of("TRIAL", "STANDARD", "PRO", "ENTERPRISE");

    private final TenantRepository tenantRepository;
    private final TenantSettingsRepository tenantSettingsRepository;
    private final TerminalRepository terminalRepository;
    private final UserAccountRepository userAccountRepository;
    private final BackupService backupService;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final UsernameAvailabilityService usernameAvailabilityService;
    private final RegistrationOtpService registrationOtpService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;

    public TenantServiceImpl(
            TenantRepository tenantRepository,
            TenantSettingsRepository tenantSettingsRepository,
            TerminalRepository terminalRepository,
            UserAccountRepository userAccountRepository,
            BackupService backupService,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            UsernameAvailabilityService usernameAvailabilityService,
            RegistrationOtpService registrationOtpService,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            JdbcTemplate jdbcTemplate
    ) {
        this.tenantRepository = tenantRepository;
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.terminalRepository = terminalRepository;
        this.userAccountRepository = userAccountRepository;
        this.backupService = backupService;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.usernameAvailabilityService = usernameAvailabilityService;
        this.registrationOtpService = registrationOtpService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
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
    public TenantDtos.WorkspaceBrandingDto getPublicWorkspaceBranding(String tenantSlug) {
        String slug = tenantSlug != null ? tenantSlug.trim().toLowerCase() : "";
        if (slug.isBlank()
                || TenantContext.PLATFORM_TENANT_SLUG.equalsIgnoreCase(slug)
                || "platform".equalsIgnoreCase(slug)) {
            throw new NotFoundException("Pharmacy workspace not found.");
        }
        Tenant tenant = tenantRepository.findByTenantSlugIgnoreCase(slug)
                .filter(t -> !TenantContext.PLATFORM_TENANT_ID.equals(t.getId()))
                .orElseThrow(() -> new NotFoundException("Pharmacy workspace not found: " + slug));

        TenantSettings settings = loadSettings(tenant.getId());
        List<TenantDtos.PublicTerminalOptionDto> activeTerminals = terminalRepository
                .findByTenantIdAndActiveTrueOrderByIdAsc(tenant.getId())
                .stream()
                .map(t -> new TenantDtos.PublicTerminalOptionDto(
                        Objects.requireNonNull(t.getId()),
                        t.getCode(),
                        t.getName(),
                        t.getName(),
                        t.getTerminalType(),
                        t.getReceiptPaperSize(),
                        t.isActive()
                ))
                .toList();
        String defaultCode = activeTerminals.isEmpty() ? "Counter-1" : activeTerminals.getFirst().code();
        String displayName = !settings.getStoreName().isBlank() ? settings.getStoreName() : tenant.getPharmacyName();

        return new TenantDtos.WorkspaceBrandingDto(
                tenant.getId(),
                tenant.getTenantSlug(),
                displayName,
                settings.getStoreName(),
                settings.getTagline(),
                settings.getLogoUrl(),
                settings.getCalendarMode(),
                settings.getCurrencySymbol(),
                defaultCode,
                activeTerminals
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
        String actorUsername = SecurityUtils.currentUsername();
        UserAccount adminUser = userAccountRepository.findByTenantIdAndUsernameIgnoreCase(tenantId, actorUsername)
                .orElseThrow(() -> new BusinessRuleException("UNAUTHORIZED", "Active admin account not found."));
        String suppliedPassword = req.currentPassword() != null ? req.currentPassword() : "";
        if (suppliedPassword.isBlank() || !passwordEncoder.matches(suppliedPassword, adminUser.getPasswordHash())) {
            throw new BusinessRuleException(
                    "INVALID_ADMIN_PASSWORD",
                    "Current Admin password verification failed. Store profile changes were not saved."
            );
        }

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
        if (req.autoRefillRemindersEnabled() != null) {
            settings.setAutoRefillRemindersEnabled(req.autoRefillRemindersEnabled());
        }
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
                AuditLogEvent.AuditActionType.STORE_PROFILE_UPDATED,
                "TenantSettings",
                tenantId.toString(),
                actorUsername,
                SecurityUtils.currentTerminalCode(),
                "Verified Admin password and updated store & receipt profile for " + saved.getStoreName(),
                before,
                after
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));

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
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        long currentTerminals = terminalRepository.findByTenantIdOrderByIdAsc(tenantId).size();
        if (currentTerminals >= tenant.getMaxTerminals()) {
            throw new BusinessRuleException(
                    "TERMINAL_QUOTA_EXCEEDED",
                    "Maximum counter limit (" + tenant.getMaxTerminals() + ") reached for your "
                            + tenant.getSubscriptionTier() + " plan. Contact Platform Support to raise quota."
            );
        }

        String rawDisplay = firstNonBlank(request.displayName(), request.name());
        if (rawDisplay == null) {
            throw new BusinessRuleException("INVALID_TERMINAL_NAME", "Counter display name is required");
        }
        String displayName = rawDisplay.trim();
        String code = request.code() != null && !request.code().isBlank()
                ? request.code().trim()
                : generateUniqueTerminalCode(tenantId, displayName);
        if (terminalRepository.existsByTenantIdAndCodeIgnoreCase(tenantId, code)) {
            throw new BusinessRuleException("DUPLICATE_TERMINAL", "Terminal code already exists: " + code);
        }
        TerminalType type = request.terminalType() != null ? request.terminalType() : TerminalType.HYBRID;
        Terminal saved = terminalRepository.save(
                new Terminal(tenantId, code, displayName, type, request.receiptPaperSize())
        );
        TenantDtos.TerminalDto dto = toTerminalDto(saved);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.TERMINAL_UPDATED,
                "Terminal",
                String.valueOf(saved.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Created counter terminal '" + dto.displayName() + "' (" + dto.code() + ")",
                null,
                dto
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));
        return dto;
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto updateTerminal(Long id, TenantDtos.UpdateTerminalRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Terminal terminal = terminalRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + id));
        String rawDisplay = firstNonBlank(request.displayName(), request.name());
        if (rawDisplay == null) {
            throw new BusinessRuleException("INVALID_TERMINAL_NAME", "Counter display name is required");
        }
        TenantDtos.TerminalDto before = toTerminalDto(terminal);
        terminal.setName(rawDisplay.trim());
        terminal.setTerminalType(request.terminalType());
        terminal.setReceiptPaperSize(request.receiptPaperSize());
        TenantDtos.TerminalDto after = toTerminalDto(terminalRepository.save(terminal));

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.TERMINAL_UPDATED,
                "Terminal",
                String.valueOf(terminal.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated counter '" + before.displayName() + "' -> '" + after.displayName() + "' (" + after.terminalType() + ")",
                before,
                after
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));
        return after;
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto updateTerminalStatus(Long id, boolean active) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Terminal terminal = terminalRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + id));
        if (!active && terminal.isActive()) {
            long activeCount = terminalRepository.countByTenantIdAndActiveTrue(tenantId);
            if (activeCount <= 1) {
                throw new BusinessRuleException("PROTECTED_TERMINAL", "At least one active counter terminal must remain enabled.");
            }
        }
        TenantDtos.TerminalDto before = toTerminalDto(terminal);
        terminal.setActive(active);
        TenantDtos.TerminalDto after = toTerminalDto(terminalRepository.save(terminal));
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.TERMINAL_UPDATED,
                "Terminal",
                String.valueOf(terminal.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                (active ? "Activated" : "Deactivated") + " counter '" + after.displayName() + "'",
                before,
                after
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SETTINGS_UPDATED"));
        return after;
    }

    @Override
    @Transactional
    public TenantDtos.TerminalDto toggleTerminal(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Terminal terminal = terminalRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + id));
        return updateTerminalStatus(id, !terminal.isActive());
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.TerminalDto resolveCurrentTerminal() {
        UUID tenantId = SecurityUtils.currentTenantId();
        Long headerTermId = TenantContext.currentTerminalId();
        if (headerTermId != null) {
            var byId = terminalRepository.findByIdAndTenantId(headerTermId, tenantId);
            if (byId.isPresent()) {
                return toTerminalDto(byId.get());
            }
        }
        String code = SecurityUtils.currentTerminalCode();
        var byCode = terminalRepository.findByTenantIdAndCodeIgnoreCase(tenantId, code);
        if (byCode.isPresent()) {
            return toTerminalDto(byCode.get());
        }
        Terminal fallback = terminalRepository.findByTenantIdAndActiveTrueOrderByIdAsc(tenantId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new NotFoundException("No active counter terminal configured for this pharmacy."));
        return toTerminalDto(fallback);
    }

    @Override
    @Transactional(readOnly = true)
    public String verifySupervisorPin(String rawPin) {
        if (rawPin == null || rawPin.isBlank()) {
            throw new BusinessRuleException("SUPERVISOR_PIN_REQUIRED", "Supervisor PIN is required for controlled drug returns.");
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        String trimmedPin = rawPin.trim();
        List<UserAccount> supervisors = userAccountRepository.findByTenantIdOrderByIdAsc(tenantId).stream()
                .filter(u -> u.isActive()
                        && (u.getRole() == UserRole.ADMIN || u.getRole() == UserRole.PHARMACIST)
                        && u.getPinHash() != null
                        && !u.getPinHash().isBlank())
                .toList();
        for (UserAccount sup : supervisors) {
            if (passwordEncoder.matches(trimmedPin, sup.getPinHash())) {
                return sup.getUsername();
            }
        }
        throw new BusinessRuleException("INVALID_SUPERVISOR_PIN", "Supervisor PIN verification failed (requires active Admin or Pharmacist PIN).");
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
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        if (userAccountRepository.countByTenantId(tenantId) >= tenant.getMaxStaffSeats()) {
            throw new BusinessRuleException(
                    "STAFF_QUOTA_EXCEEDED",
                    "Maximum staff seats (" + tenant.getMaxStaffSeats() + ") reached for your "
                            + tenant.getSubscriptionTier() + " plan."
            );
        }
        if (request.role() == UserRole.SUPER_ADMIN) {
            throw new BusinessRuleException("INVALID_ROLE", "Cannot assign SUPER_ADMIN inside a pharmacy tenant");
        }
        String username = request.username().trim().toLowerCase();
        if (userAccountRepository.existsByTenantIdAndUsernameIgnoreCase(tenantId, username)) {
            throw new BusinessRuleException("DUPLICATE_USER", "Username already exists in this pharmacy: " + username);
        }
        String passwordHash = passwordEncoder.encode(request.password());
        String pinHash = request.pin() != null && !request.pin().isBlank()
                ? passwordEncoder.encode(validateOptionalPin(request.pin()))
                : null;
        String email = request.email() != null && !request.email().isBlank() ? request.email().trim().toLowerCase() : null;
        UserAccount created = userAccountRepository.save(
                new UserAccount(tenantId, username, email, request.fullName().trim(), passwordHash, pinHash, request.role())
        );
        usernameAvailabilityService.registerUsername(username);
        TenantDtos.UserAccountDto dto = toUserDto(created, tenantSlug);
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.STAFF_CREATED,
                "UserAccount",
                String.valueOf(dto.id()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Created staff account @" + dto.username() + " (" + dto.role() + ")",
                null,
                dto
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "STAFF_UPDATED"));
        return dto;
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
        boolean losingAdminRights = user.getRole() == UserRole.ADMIN
                && (!request.active() || request.role() != UserRole.ADMIN);
        if (losingAdminRights) {
            long otherAdmins = userAccountRepository.findByTenantIdOrderByIdAsc(tenantId).stream()
                    .filter(u -> u.isActive() && u.getRole() == UserRole.ADMIN && !u.getId().equals(user.getId()))
                    .count();
            if (otherAdmins == 0) {
                throw new BusinessRuleException("PROTECTED_ADMIN", "At least one active Admin must remain enabled");
            }
        }
        TenantDtos.UserAccountDto before = toUserDto(user, tenantSlug);
        user.setFullName(request.fullName().trim());
        if (request.email() != null) {
            user.setEmail(request.email().isBlank() ? null : request.email().trim().toLowerCase());
        }
        user.setRole(request.role());
        user.setActive(request.active());

        boolean credentialsTouched = false;
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
            credentialsTouched = true;
        }
        if (request.pin() != null && !request.pin().isBlank()) {
            String nextPin = request.confirmPin() != null
                    ? AuthService.validatePinAndConfirm(request.pin(), request.confirmPin())
                    : validateOptionalPin(request.pin());
            user.setPinHash(passwordEncoder.encode(nextPin));
            credentialsTouched = true;
        }
        if (credentialsTouched || !request.active()) {
            user.setTokenVersion(user.getTokenVersion() + 1);
            user.setPasswordChangedAt(Instant.now());
        }
        user.setUpdatedAt(Instant.now());
        TenantDtos.UserAccountDto after = toUserDto(userAccountRepository.save(user), tenantSlug);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.STAFF_UPDATED,
                "UserAccount",
                String.valueOf(after.id()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated staff account @" + after.username() + " (role=" + after.role() + ", active=" + after.active() + ")",
                before,
                after
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "STAFF_UPDATED"));
        return after;
    }

    @Override
    @Transactional
    public TenantDtos.UserAccountDto resetStaffCredentials(Long id, TenantDtos.ResetStaffCredentialsRequest request) {
        AuthenticatedUser actor = SecurityUtils.currentUser();
        UUID tenantId = actor.tenantId();
        String tenantSlug = actor.tenantSlug();

        UserAccount currentAdmin = userAccountRepository.findByIdAndTenantId(actor.id(), tenantId)
                .orElseThrow(() -> new NotFoundException("Active admin user not found"));
        if (!passwordEncoder.matches(request.adminCurrentPassword(), currentAdmin.getPasswordHash())) {
            throw new BusinessRuleException("INVALID_ADMIN_PASSWORD", "Admin current password verification failed.");
        }

        UserAccount target = userAccountRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Staff account not found: " + id));

        boolean hasNewPass = request.newPassword() != null && !request.newPassword().isBlank();
        boolean hasNewPin = request.newPin() != null && !request.newPin().isBlank();
        if (!hasNewPass && !hasNewPin) {
            throw new BusinessRuleException("CREDENTIAL_REQUIRED", "Provide a new password or new Quick PIN to reset.");
        }

        if (hasNewPass) {
            String validPass = AuthService.validateStrongPasswordAndConfirm(
                    request.newPassword(),
                    request.confirmNewPassword() != null ? request.confirmNewPassword() : ""
            );
            target.setPasswordHash(passwordEncoder.encode(validPass));
        }
        if (hasNewPin) {
            String validPin = AuthService.validatePinAndConfirm(
                    request.newPin(),
                    request.confirmNewPin() != null ? request.confirmNewPin() : ""
            );
            target.setPinHash(passwordEncoder.encode(validPin));
        }

        Instant now = Instant.now();
        target.setTokenVersion(target.getTokenVersion() + 1);
        target.setPasswordChangedAt(now);
        target.setUpdatedAt(now);
        UserAccount saved = userAccountRepository.saveAndFlush(target);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.STAFF_PASSWORD_RESET_BY_ADMIN,
                "UserAccount",
                String.valueOf(saved.getId()),
                actor.username(),
                actor.terminalCode(),
                "Admin @" + actor.username() + " reset credentials for @" + saved.getUsername() + " (sessions invalidated)",
                null,
                Map.of("targetUserId", Objects.requireNonNull(saved.getId()), "tokenVersion", saved.getTokenVersion())
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "STAFF_UPDATED"));

        if (saved.getRole() == UserRole.ADMIN) {
            tenantRepository.findById(tenantId).ifPresent(t -> {
                String notifyEmail = saved.getEmail() != null && !saved.getEmail().isBlank() ? saved.getEmail() : t.getEmail();
                registrationOtpService.sendSecurityAlertEmail(
                        notifyEmail,
                        saved.getUsername(),
                        t.getPharmacyName(),
                        "Admin credentials reset by @" + actor.username()
                );
            });
        }

        return toUserDto(saved, tenantSlug);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDtos.PlatformTenantSummaryDto> listPlatformTenants() {
        List<Tenant> tenants = tenantRepository.findByTenantSlugNotOrderByCreatedAtDesc(TenantContext.PLATFORM_TENANT_SLUG);

        Map<UUID, Long> invoiceCounts = queryTenantCounts(
                "SELECT tenant_id, COUNT(*) AS cnt FROM sales_bills WHERE status <> 'HELD' GROUP BY tenant_id"
        );
        Map<UUID, Long> catalogCounts = queryTenantCounts(
                "SELECT tenant_id, COUNT(*) AS cnt FROM catalog_items WHERE active = TRUE GROUP BY tenant_id"
        );
        Map<UUID, Long> returnCounts = queryTenantCounts(
                "SELECT tenant_id, COUNT(*) AS cnt FROM sales_returns GROUP BY tenant_id"
        );

        Map<UUID, Instant> lastSeenByTenant = new HashMap<>();
        jdbcTemplate.query(
                "SELECT tenant_id, MAX(last_seen_at) AS seen_at FROM terminals GROUP BY tenant_id",
                rs -> {
                    Timestamp ts = rs.getTimestamp("seen_at");
                    if (ts != null) {
                        lastSeenByTenant.put((UUID) rs.getObject("tenant_id"), ts.toInstant());
                    }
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
                    t.getCreatedAt(),
                    t.getMaxTerminals(),
                    t.getMaxStaffSeats(),
                    t.getTrialEndsAt(),
                    t.isAiScannerEnabled(),
                    t.isMultiCloudBackupEnabled(),
                    t.getSuspensionReason(),
                    catalogCounts.getOrDefault(t.getId(), 0L),
                    returnCounts.getOrDefault(t.getId(), 0L),
                    lastSeenByTenant.getOrDefault(t.getId(), t.getCreatedAt())
            );
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.PlatformControlOverviewDto getPlatformOverview() {
        List<TenantDtos.PlatformTenantSummaryDto> tenants = listPlatformTenants();
        long total = tenants.size();
        long active = tenants.stream().filter(t -> "ACTIVE".equals(t.status())).count();
        long suspended = total - active;
        long trials = tenants.stream().filter(t -> "TRIAL".equalsIgnoreCase(t.subscriptionTier())).count();
        long paid = total - trials;
        long totalTerminals = tenants.stream().mapToLong(TenantDtos.PlatformTenantSummaryDto::terminalCount).sum();

        Instant yesterday = Instant.now().minus(24, ChronoUnit.HOURS);
        Long bills24h = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sales_bills WHERE status <> 'HELD' AND created_at >= ?",
                Long.class,
                Timestamp.from(yesterday)
        );
        long compliantCount = tenants.stream()
                .filter(t -> t.lastBackupAt() != null && t.lastBackupAt().isAfter(yesterday)
                        && "COMPLETED".equalsIgnoreCase(t.lastBackupStatus()))
                .count();
        double compliancePct = total == 0 ? 100.0 : Math.round((compliantCount * 1000.0) / total) / 10.0;

        return new TenantDtos.PlatformControlOverviewDto(
                total,
                active,
                suspended,
                trials,
                paid,
                totalTerminals,
                bills24h != null ? bills24h : 0L,
                compliancePct,
                tenants
        );
    }

    @Override
    @Transactional(readOnly = true)
    public TenantDtos.PlatformTenantDetailDto getPlatformTenantDetails(UUID tenantId) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot inspect platform root tenant");
        }
        TenantDtos.PlatformTenantSummaryDto summary = listPlatformTenants().stream()
                .filter(t -> t.id().equals(tenantId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));

        List<TenantDtos.TerminalDto> terminals = terminalRepository.findByTenantIdOrderByIdAsc(tenantId).stream()
                .map(this::toTerminalDto)
                .toList();
        long activeStaff = userAccountRepository.countByTenantIdAndActiveTrue(tenantId);
        long totalStaff = userAccountRepository.countByTenantId(tenantId);

        List<BackupDtos.BackupHistoryDto> backups = backupService.listTenantBackupHistory(tenantId, 10);

        List<ComplianceDtos.AuditLogDto> platformEvents = auditLogRepository
                .findTop25ByTenantIdAndEntityIdOrderByCreatedAtDesc(TenantContext.PLATFORM_TENANT_ID, tenantId.toString())
                .stream()
                .map(this::toPlatformAuditDto)
                .toList();

        return new TenantDtos.PlatformTenantDetailDto(
                summary,
                terminals,
                activeStaff,
                totalStaff,
                summary.catalogCount(),
                summary.invoiceCount(),
                summary.salesReturnCount(),
                summary.lastActiveAt(),
                backups,
                platformEvents
        );
    }

    @Override
    @Transactional
    public TenantDtos.PlatformTenantSummaryDto updateTenantStatus(UUID tenantId, String status, @Nullable String reason) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot modify platform root tenant");
        }
        String normalized = status.trim().toUpperCase();
        if (!"ACTIVE".equals(normalized) && !"SUSPENDED".equals(normalized)) {
            throw new BusinessRuleException("INVALID_STATUS", "Status must be ACTIVE or SUSPENDED");
        }
        String cleanReason = reason != null ? reason.trim() : "";
        if ("SUSPENDED".equals(normalized) && cleanReason.isBlank()) {
            throw new BusinessRuleException("SUSPENSION_REASON_REQUIRED", "A mandatory reason is required when suspending a pharmacy.");
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        String prevStatus = tenant.getStatus();
        tenant.setStatus(normalized);
        tenant.setSuspensionReason("SUSPENDED".equals(normalized) ? cleanReason : null);
        tenantRepository.saveAndFlush(tenant);

        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.PLATFORM_TENANT_ID,
                "SUSPENDED".equals(normalized)
                        ? AuditLogEvent.AuditActionType.TENANT_SUSPENDED
                        : AuditLogEvent.AuditActionType.TENANT_ACTIVATED,
                "Tenant",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                "Platform-Console",
                ("SUSPENDED".equals(normalized) ? "Suspended @" : "Activated @") + tenant.getTenantSlug()
                        + (cleanReason.isBlank() ? "" : " — Reason: " + cleanReason),
                Map.of("status", prevStatus),
                Map.of("status", normalized, "reason", cleanReason)
        ));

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
        String previous = tenant.getSubscriptionTier();
        tenant.setSubscriptionTier(normalized);
        tenantRepository.saveAndFlush(tenant);

        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.PLATFORM_TENANT_ID,
                AuditLogEvent.AuditActionType.TIER_CHANGED,
                "Tenant",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                "Platform-Console",
                "Changed tier for @" + tenant.getTenantSlug() + ": " + previous + " -> " + normalized,
                Map.of("tier", previous),
                Map.of("tier", normalized)
        ));

        return listPlatformTenants().stream()
                .filter(t -> t.id().equals(tenantId))
                .findFirst()
                .orElseThrow();
    }

    @Override
    @Transactional
    public TenantDtos.PlatformTenantSummaryDto updateTenantControls(UUID tenantId, TenantDtos.UpdateTenantControlsRequest req) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot modify platform root tenant");
        }
        String normalizedTier = req.subscriptionTier().trim().toUpperCase();
        if (!VALID_TIERS.contains(normalizedTier)) {
            throw new BusinessRuleException("INVALID_TIER", "Tier must be TRIAL, STANDARD, PRO, or ENTERPRISE");
        }
        if (req.maxTerminals() < 1 || req.maxStaffSeats() < 1) {
            throw new BusinessRuleException("INVALID_QUOTA", "Max terminals and staff seats must be at least 1.");
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        Map<String, Object> before = Map.of(
                "tier", tenant.getSubscriptionTier(),
                "maxTerminals", tenant.getMaxTerminals(),
                "maxStaffSeats", tenant.getMaxStaffSeats(),
                "aiScannerEnabled", tenant.isAiScannerEnabled(),
                "multiCloudBackupEnabled", tenant.isMultiCloudBackupEnabled()
        );
        tenant.setSubscriptionTier(normalizedTier);
        tenant.setTrialEndsAt(req.trialEndsAt());
        tenant.setMaxTerminals(req.maxTerminals());
        tenant.setMaxStaffSeats(req.maxStaffSeats());
        tenant.setAiScannerEnabled(req.aiScannerEnabled());
        tenant.setMultiCloudBackupEnabled(req.multiCloudBackupEnabled());
        tenantRepository.saveAndFlush(tenant);

        Map<String, Object> after = Map.of(
                "tier", tenant.getSubscriptionTier(),
                "maxTerminals", tenant.getMaxTerminals(),
                "maxStaffSeats", tenant.getMaxStaffSeats(),
                "aiScannerEnabled", tenant.isAiScannerEnabled(),
                "multiCloudBackupEnabled", tenant.isMultiCloudBackupEnabled()
        );

        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.PLATFORM_TENANT_ID,
                AuditLogEvent.AuditActionType.QUOTA_UPDATED,
                "Tenant",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                "Platform-Console",
                "Updated quotas & feature flags for @" + tenant.getTenantSlug()
                        + " (tier=" + normalizedTier + ", counters=" + req.maxTerminals() + ", staff=" + req.maxStaffSeats() + ")",
                before,
                after
        ));

        return listPlatformTenants().stream()
                .filter(t -> t.id().equals(tenantId))
                .findFirst()
                .orElseThrow();
    }

    @Override
    @Transactional
    public TenantDtos.SendSecurityOtpResponse dispatchTenantAdminRecoveryOtp(UUID tenantId) {
        if (TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            throw new BusinessRuleException("PROTECTED_TENANT", "Cannot recover root platform via tenant endpoint");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + tenantId));
        UserAccount admin = userAccountRepository.findFirstByTenantIdAndRoleAndActiveTrueOrderByIdAsc(tenantId, UserRole.ADMIN)
                .orElseThrow(() -> new BusinessRuleException("NO_ACTIVE_ADMIN", "No active Admin user found for @" + tenant.getTenantSlug()));
        String email = admin.getEmail() != null && !admin.getEmail().isBlank() ? admin.getEmail() : tenant.getEmail();

        TenantDtos.SendOtpResponse sent = registrationOtpService.sendSecurityOtp(
                email,
                EmailVerificationOtp.OtpPurpose.ADMIN_RECOVERY,
                admin.getId(),
                "Platform-Dispatched Admin Recovery OTP",
                "reset your Pharmacy Admin credentials for " + tenant.getPharmacyName()
        );

        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.PLATFORM_TENANT_ID,
                AuditLogEvent.AuditActionType.PLATFORM_OTP_DISPATCHED,
                "Tenant",
                tenantId.toString(),
                SecurityUtils.currentUsername(),
                "Platform-Console",
                "Dispatched Admin recovery OTP email to " + RegistrationOtpService.maskEmail(sent.email()) + " for @" + tenant.getTenantSlug(),
                null,
                Map.of("targetAdmin", admin.getUsername())
        ));

        return new TenantDtos.SendSecurityOtpResponse(
                RegistrationOtpService.maskEmail(sent.email()),
                sent.cooldownSeconds(),
                sent.expiresInSeconds(),
                sent.message()
        );
    }

    private Map<UUID, Long> queryTenantCounts(String sql) {
        Map<UUID, Long> map = new HashMap<>();
        jdbcTemplate.query(sql, rs -> {
            map.put((UUID) rs.getObject("tenant_id"), rs.getLong("cnt"));
        });
        return map;
    }

    private ComplianceDtos.AuditLogDto toPlatformAuditDto(AuditLog a) {
        return new ComplianceDtos.AuditLogDto(
                Objects.requireNonNull(a.getId()),
                a.getActionType(),
                a.getEntityType(),
                a.getEntityId(),
                a.getActorUsername(),
                a.getTerminalCode(),
                a.getSummary(),
                deserializeJson(a.getBeforeState()),
                deserializeJson(a.getAfterState()),
                a.getCreatedAt()
        );
    }

    private @Nullable Object deserializeJson(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return objectMapper.readValue(raw, Object.class);
        } catch (Exception ex) {
            return raw;
        }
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
                s.getUpdatedAt(),
                s.isAutoRefillRemindersEnabled()
        );
    }

    private TenantDtos.TerminalDto toTerminalDto(Terminal t) {
        return new TenantDtos.TerminalDto(
                t.getId() != null ? t.getId() : 0L,
                t.getCode(),
                t.getCode(),
                t.getName(),
                t.getName(),
                t.getTerminalType(),
                t.getReceiptPaperSize(),
                t.isActive(),
                t.getLastSeenAt()
        );
    }

    private static String validateOptionalPin(String rawPin) {
        String clean = rawPin.trim();
        if (!clean.matches("^\\d{4,6}$")) {
            throw new BusinessRuleException("INVALID_PIN", "Quick POS PIN must be 4 to 6 numeric digits.");
        }
        return clean;
    }

    private @Nullable String firstNonBlank(@Nullable String primary, @Nullable String secondary) {
        if (primary != null && !primary.isBlank()) return primary;
        if (secondary != null && !secondary.isBlank()) return secondary;
        return null;
    }

    private String generateUniqueTerminalCode(UUID tenantId, String displayName) {
        String slug = displayName.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            slug = "counter";
        }
        if (slug.length() > 30) {
            slug = slug.substring(0, 30).replaceAll("-+$", "");
        }
        String candidate = slug;
        int suffix = 2;
        while (terminalRepository.existsByTenantIdAndCodeIgnoreCase(tenantId, candidate)) {
            candidate = slug + "-" + suffix++;
        }
        return candidate;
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
