package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.event.TenantRegisteredEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp.OtpPurpose;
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
import com.raysi.pharmaflow.tenant.security.JwtService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private final TenantRepository tenantRepository;
    private final TenantSettingsRepository tenantSettingsRepository;
    private final UserAccountRepository userAccountRepository;
    private final TerminalRepository terminalRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TenantService tenantService;
    private final RegistrationOtpService registrationOtpService;
    private final UsernameAvailabilityService usernameAvailabilityService;
    private final ApplicationEventPublisher eventPublisher;
    private final JdbcTemplate jdbcTemplate;

    public AuthService(
            TenantRepository tenantRepository,
            TenantSettingsRepository tenantSettingsRepository,
            UserAccountRepository userAccountRepository,
            TerminalRepository terminalRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TenantService tenantService,
            RegistrationOtpService registrationOtpService,
            UsernameAvailabilityService usernameAvailabilityService,
            ApplicationEventPublisher eventPublisher,
            JdbcTemplate jdbcTemplate
    ) {
        this.tenantRepository = tenantRepository;
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.userAccountRepository = userAccountRepository;
        this.terminalRepository = terminalRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tenantService = tenantService;
        this.registrationOtpService = registrationOtpService;
        this.usernameAvailabilityService = usernameAvailabilityService;
        this.eventPublisher = eventPublisher;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public TenantDtos.LoginResponse login(TenantDtos.LoginRequest request) {
        String identifier = request.username().trim();
        Tenant resolvedTenant;
        UserAccount user;

        if (request.tenantSlug() != null && !request.tenantSlug().isBlank()) {
            String slug = request.tenantSlug().trim().toLowerCase(Locale.ROOT);
            if ("platform".equals(slug)) {
                slug = TenantContext.PLATFORM_TENANT_SLUG;
            }
            String resolvedSlug = slug;
            resolvedTenant = tenantRepository.findByTenantSlugIgnoreCase(resolvedSlug)
                    .orElseThrow(() -> new BadCredentialsException("Unknown pharmacy workspace: " + resolvedSlug));
            user = userAccountRepository.findByTenantIdAndUsernameIgnoreCase(resolvedTenant.getId(), identifier)
                    .or(() -> userAccountRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(identifier, identifier)
                            .stream()
                            .filter(u -> u.getTenantId().equals(resolvedTenant.getId()))
                            .findFirst())
                    .orElseThrow(() -> new BadCredentialsException("Invalid username or credentials"));
        } else {
            List<UserAccount> matches = userAccountRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(identifier, identifier);
            if (matches.isEmpty()) {
                throw new BadCredentialsException("Invalid username or credentials");
            }
            if (matches.size() > 1) {
                throw new BusinessRuleException(
                        "TENANT_SLUG_REQUIRED",
                        "Multiple pharmacies have an account named '" + identifier + "'. Please select or enter your pharmacy workspace slug."
                );
            }
            user = matches.getFirst();
            resolvedTenant = tenantRepository.findById(user.getTenantId())
                    .orElseThrow(() -> new BadCredentialsException("Tenant workspace not found"));
        }

        if (!"ACTIVE".equalsIgnoreCase(resolvedTenant.getStatus())) {
            String reasonSuffix = resolvedTenant.getSuspensionReason() != null && !resolvedTenant.getSuspensionReason().isBlank()
                    ? " Reason: " + resolvedTenant.getSuspensionReason()
                    : "";
            throw new BusinessRuleException("TENANT_SUSPENDED", "This pharmacy subscription is suspended." + reasonSuffix);
        }

        if (!user.isActive()) {
            throw new BusinessRuleException("ACCOUNT_DISABLED", "User account is deactivated");
        }

        if (!matchesPasswordOrPin(user, request.password(), request.pin())) {
            throw new BadCredentialsException("Invalid username, password, or PIN");
        }

        String terminalCode;
        if (user.getRole() == UserRole.SUPER_ADMIN) {
            terminalCode = "Platform-Console";
        } else {
            String requestedCode = request.terminalCode() != null && !request.terminalCode().isBlank()
                    ? request.terminalCode().trim()
                    : "Counter-1";
            Terminal terminal = terminalRepository.findByTenantIdAndCodeIgnoreCase(resolvedTenant.getId(), requestedCode)
                    .filter(Terminal::isActive)
                    .or(() -> terminalRepository.findByTenantIdAndActiveTrueOrderByIdAsc(resolvedTenant.getId()).stream().findFirst())
                    .orElseThrow(() -> new BusinessRuleException("INVALID_TERMINAL", "Active terminal not found: " + requestedCode));
            terminal.setLastSeenAt(Instant.now());
            terminalRepository.save(terminal);
            terminalCode = terminal.getCode();
        }

        return issueLoginResponse(user, resolvedTenant, terminalCode);
    }

    @Transactional
    public TenantDtos.LoginResponse refreshCurrentSession() {
        AuthenticatedUser principal = SecurityUtils.currentUser();
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new BadCredentialsException("Tenant workspace not found"));
        if (!"ACTIVE".equalsIgnoreCase(tenant.getStatus())) {
            throw new BusinessRuleException("TENANT_SUSPENDED", "This pharmacy subscription is suspended.");
        }
        UserAccount user = userAccountRepository.findByIdAndTenantId(principal.id(), tenant.getId())
                .orElseThrow(() -> new BadCredentialsException("User session no longer active"));
        if (!user.isActive()) {
            throw new BusinessRuleException("ACCOUNT_DISABLED", "User account is deactivated");
        }

        String terminalCode;
        if (user.getRole() == UserRole.SUPER_ADMIN) {
            terminalCode = "Platform-Console";
        } else {
            String requestedCode = principal.terminalCode() != null && !principal.terminalCode().isBlank()
                    ? principal.terminalCode().trim()
                    : "Counter-1";
            Terminal terminal = terminalRepository.findByTenantIdAndCodeIgnoreCase(tenant.getId(), requestedCode)
                    .filter(Terminal::isActive)
                    .or(() -> terminalRepository.findByTenantIdAndActiveTrueOrderByIdAsc(tenant.getId()).stream().findFirst())
                    .orElseThrow(() -> new BusinessRuleException("INVALID_TERMINAL", "Active terminal not found: " + requestedCode));
            terminal.setLastSeenAt(Instant.now());
            terminalRepository.save(terminal);
            terminalCode = terminal.getCode();
        }
        return issueLoginResponse(user, tenant, terminalCode);
    }

    @Transactional
    public TenantDtos.LoginResponse registerPharmacy(TenantDtos.RegisterPharmacyRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (tenantRepository.existsByEmailIgnoreCase(email) || userAccountRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessRuleException("DUPLICATE_TENANT_EMAIL", "A pharmacy is already registered with email: " + email);
        }

        String username = UsernameAvailabilityService.normalize(request.username());
        TenantDtos.UsernameCheckResponse usernameCheck = usernameAvailabilityService.checkUsername(username);
        if (!usernameCheck.validFormat()) {
            throw new BusinessRuleException("INVALID_USERNAME", usernameCheck.reason());
        }
        if (!usernameCheck.available()) {
            throw new BusinessRuleException("USERNAME_TAKEN", "Username @" + username + " is already taken.");
        }

        String password = validateStrongPasswordAndConfirm(request.password(), request.confirmPassword());
        String pin = validatePinAndConfirm(request.quickPin(), request.confirmQuickPin());

        String drugLicense = request.drugLicenseNo().trim();
        if (!drugLicense.equalsIgnoreCase(request.confirmDrugLicenseNo().trim())) {
            throw new BusinessRuleException(
                    "LICENSE_MISMATCH",
                    "Drug License Number and Confirmation do not match."
            );
        }

        String taxId = request.taxId().trim();
        if (!taxId.equalsIgnoreCase(request.confirmTaxId().trim())) {
            throw new BusinessRuleException(
                    "TAX_ID_MISMATCH",
                    "Tax / VAT / PAN ID and Confirmation do not match."
            );
        }

        registrationOtpService.consumeVerifiedEmailToken(email, request.emailVerificationToken());

        String slug = generateUniqueSlug(request.pharmacyName());
        UUID tenantId = UUID.randomUUID();
        Instant now = Instant.now();

        Tenant tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setTenantSlug(slug);
        tenant.setPharmacyName(request.pharmacyName().trim());
        tenant.setLegalEntityName(request.pharmacyName().trim());
        tenant.setDrugLicenseNo(drugLicense);
        tenant.setTaxId(taxId);
        tenant.setAddress(request.address().trim());
        tenant.setPhone(request.phone().trim());
        tenant.setEmail(email);
        tenant.setSubscriptionTier("TRIAL");
        tenant.setStatus("ACTIVE");
        tenant.setTrialEndsAt(now.plus(30, ChronoUnit.DAYS));
        tenant.setMaxTerminals(5);
        tenant.setMaxStaffSeats(10);
        tenant.setAiScannerEnabled(true);
        tenant.setMultiCloudBackupEnabled(true);
        tenant.setCreatedAt(now);
        tenantRepository.saveAndFlush(tenant);

        TenantSettings settings = new TenantSettings();
        settings.setTenantId(tenantId);
        settings.setStoreName(request.pharmacyName().trim());
        settings.setLegalName(request.pharmacyName().trim());
        settings.setTagline("Clinical Pharmacy & Inventory Care");
        settings.setLogoUrl("/logo.svg");
        settings.setLicenseNumber(drugLicense);
        settings.setTaxRegistrationNo(taxId);
        settings.setAddress(request.address().trim());
        settings.setPhone(request.phone().trim());
        settings.setEmail(email);
        settings.setReceiptFooter("Verify batch and expiry before use. Thank you for choosing " + request.pharmacyName().trim() + ".");
        settings.setReceiptPaperSize(request.receiptPaperSize());
        settings.setCalendarMode(request.calendarMode());
        settings.setFiscalYearCode("2026-27");
        settings.setCurrencySymbol(request.currencySymbol().trim());
        settings.setUpdatedAt(now);
        tenantSettingsRepository.save(settings);

        jdbcTemplate.update("INSERT INTO tenant_invoice_sequences (tenant_id, last_val) VALUES (?, 0)", tenantId);
        jdbcTemplate.update(
                "INSERT INTO tenant_return_sequences (tenant_id, sales_return_val, purchase_return_val, shift_val) VALUES (?, 0, 0, 0) ON CONFLICT (tenant_id) DO NOTHING",
                tenantId
        );
        jdbcTemplate.update(
                "INSERT INTO tenant_ai_settings (tenant_id, ai_scanner_enabled, preferred_vision_model, monthly_scan_count, updated_at) VALUES (?, TRUE, 'gemini-3.5-flash', 0, NOW()) ON CONFLICT (tenant_id) DO NOTHING",
                tenantId
        );

        String counterDisplay = request.initialCounterName() != null && !request.initialCounterName().isBlank()
                ? request.initialCounterName().trim()
                : "Main Counter";
        Terminal defaultTerminal = terminalRepository.save(
                new Terminal(tenantId, "Counter-1", counterDisplay, TerminalType.HYBRID, request.receiptPaperSize())
        );

        UserAccount owner = userAccountRepository.save(new UserAccount(
                tenantId,
                username,
                email,
                request.ownerName().trim(),
                passwordEncoder.encode(password),
                passwordEncoder.encode(pin),
                UserRole.ADMIN
        ));
        usernameAvailabilityService.registerUsername(username);
        eventPublisher.publishEvent(new TenantRegisteredEvent(tenantId, slug, owner.getUsername()));

        return issueLoginResponse(owner, tenant, defaultTerminal.getCode());
    }

    @Transactional(readOnly = true)
    public TenantDtos.VerifyCredentialsResponse verifyCredentials(TenantDtos.VerifyCredentialsRequest req) {
        if ((req.password() == null || req.password().isBlank())
                && (req.pin() == null || req.pin().isBlank())) {
            throw new BusinessRuleException("CREDENTIALS_REQUIRED", "Enter your password or Quick PIN to unlock.");
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser current && current.id() > 0) {
            UserAccount user = userAccountRepository.findByIdAndTenantId(current.id(), current.tenantId())
                    .orElseThrow(() -> new NotFoundException("Active user not found"));
            if (!user.isActive() || !matchesPasswordOrPin(user, req.password(), req.pin())) {
                throw new BusinessRuleException("INVALID_CREDENTIALS", "Incorrect password or Quick PIN.");
            }
            return new TenantDtos.VerifyCredentialsResponse(true, user.getUsername(), user.getRole());
        }

        // Unauthenticated Desktop Lock (Login screen Mode / LAN): requires ADMIN or SUPER_ADMIN credentials
        String slugFilter = req.tenantSlug() != null && !req.tenantSlug().isBlank()
                ? req.tenantSlug().trim().toLowerCase(Locale.ROOT)
                : null;
        if ("platform".equals(slugFilter)) {
            slugFilter = TenantContext.PLATFORM_TENANT_SLUG;
        }
        Optional<Tenant> targetTenant = slugFilter != null
                ? tenantRepository.findByTenantSlugIgnoreCase(slugFilter)
                : Optional.empty();

        String rawUsername = req.username() != null ? req.username().trim() : "";
        List<UserAccount> candidates;
        if (!rawUsername.isEmpty()) {
            candidates = userAccountRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(rawUsername, rawUsername).stream()
                    .filter(u -> u.isActive() && (u.getRole() == UserRole.ADMIN || u.getRole() == UserRole.SUPER_ADMIN))
                    .filter(u -> targetTenant.isEmpty() || u.getTenantId().equals(targetTenant.get().getId()))
                    .toList();
        } else if (targetTenant.isPresent()) {
            candidates = userAccountRepository.findByTenantIdOrderByIdAsc(targetTenant.get().getId()).stream()
                    .filter(u -> u.isActive() && (u.getRole() == UserRole.ADMIN || u.getRole() == UserRole.SUPER_ADMIN))
                    .toList();
        } else {
            candidates = userAccountRepository.findByRoleAndActiveTrue(UserRole.ADMIN);
        }

        for (UserAccount candidate : candidates) {
            if (matchesPasswordOrPin(candidate, req.password(), req.pin())) {
                return new TenantDtos.VerifyCredentialsResponse(true, candidate.getUsername(), candidate.getRole());
            }
        }
        throw new BusinessRuleException("INVALID_CREDENTIALS", "Valid Admin password or Quick PIN is required.");
    }

    @Transactional
    public TenantDtos.SendSecurityOtpResponse sendCurrentUserSecurityOtp() {
        AuthenticatedUser principal = SecurityUtils.currentUser();
        UserAccount user = userAccountRepository.findByIdAndTenantId(principal.id(), principal.tenantId())
                .orElseThrow(() -> new NotFoundException("User account not found"));
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new NotFoundException("Tenant workspace not found"));
        String email = resolveUserNotificationEmail(user, tenant);
        TenantDtos.SendOtpResponse sent = registrationOtpService.sendSecurityOtp(
                email,
                OtpPurpose.ADMIN_SECURITY_CHANGE,
                user.getId(),
                "Admin Credential Change OTP",
                "verify changing your Admin password or Quick PIN"
        );
        return new TenantDtos.SendSecurityOtpResponse(
                RegistrationOtpService.maskEmail(sent.email()),
                sent.cooldownSeconds(),
                sent.expiresInSeconds(),
                sent.message()
        );
    }

    @Transactional
    public TenantDtos.LoginResponse changeMyCredentials(TenantDtos.ChangeMyCredentialsRequest req) {
        AuthenticatedUser principal = SecurityUtils.currentUser();
        UserAccount user = userAccountRepository.findByIdAndTenantId(principal.id(), principal.tenantId())
                .orElseThrow(() -> new NotFoundException("User account not found"));
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new NotFoundException("Tenant workspace not found"));

        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }

        boolean wantsPassword = req.newPassword() != null && !req.newPassword().isBlank();
        boolean wantsPin = req.newPin() != null && !req.newPin().isBlank();
        if (!wantsPassword && !wantsPin) {
            throw new BusinessRuleException("NO_CREDENTIAL_CHANGE", "Enter a new password or new Quick PIN to update.");
        }

        String recipientEmail = resolveUserNotificationEmail(user, tenant);
        if (user.getRole() == UserRole.ADMIN || user.getRole() == UserRole.SUPER_ADMIN) {
            if (req.securityOtp() == null || req.securityOtp().isBlank()) {
                throw new BusinessRuleException("ADMIN_OTP_REQUIRED", "Admins must enter the 6-digit email OTP before changing credentials.");
            }
            registrationOtpService.verifyAndConsumeDirectOtp(recipientEmail, req.securityOtp(), OtpPurpose.ADMIN_SECURITY_CHANGE);
        }

        if (wantsPassword) {
            String nextPass = validateStrongPasswordAndConfirm(
                    req.newPassword(),
                    req.confirmNewPassword() != null ? req.confirmNewPassword() : ""
            );
            user.setPasswordHash(passwordEncoder.encode(nextPass));
        }
        if (wantsPin) {
            String nextPin = validatePinAndConfirm(
                    req.newPin(),
                    req.confirmNewPin() != null ? req.confirmNewPin() : ""
            );
            user.setPinHash(passwordEncoder.encode(nextPin));
        }

        Instant now = Instant.now();
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setPasswordChangedAt(now);
        user.setUpdatedAt(now);
        userAccountRepository.saveAndFlush(user);

        String changeDesc = (wantsPassword && wantsPin)
                ? "Password & Quick PIN changed by user"
                : wantsPassword ? "Password changed by user" : "Quick PIN changed by user";

        eventPublisher.publishEvent(new AuditLogEvent(
                tenant.getId(),
                AuditLogEvent.AuditActionType.PASSWORD_CHANGED,
                "UserAccount",
                String.valueOf(user.getId()),
                user.getUsername(),
                principal.terminalCode(),
                changeDesc + " for @" + user.getUsername() + " (session version rotated)",
                null,
                Map.of("userId", Objects.requireNonNull(user.getId()), "tokenVersion", user.getTokenVersion())
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenant.getId(), "STAFF_UPDATED"));

        if (user.getRole() == UserRole.ADMIN || user.getRole() == UserRole.SUPER_ADMIN) {
            registrationOtpService.sendSecurityAlertEmail(recipientEmail, user.getUsername(), tenant.getPharmacyName(), changeDesc);
        }

        return issueLoginResponse(user, tenant, principal.terminalCode());
    }

    @Transactional
    public TenantDtos.SendSecurityOtpResponse sendForgotAdminOtp(TenantDtos.ForgotPasswordSendOtpRequest req) {
        RecoveryTarget target = resolveAdminRecoveryTarget(req.identifier(), req.tenantSlug());
        TenantDtos.SendOtpResponse sent = registrationOtpService.sendSecurityOtp(
                target.email(),
                OtpPurpose.ADMIN_RECOVERY,
                target.admin().getId(),
                "Admin Credential Recovery OTP",
                "reset your Pharmacy Admin password and Quick PIN"
        );
        return new TenantDtos.SendSecurityOtpResponse(
                RegistrationOtpService.maskEmail(sent.email()),
                sent.cooldownSeconds(),
                sent.expiresInSeconds(),
                sent.message()
        );
    }

    public TenantDtos.ForgotPasswordVerifyOtpResponse verifyForgotAdminOtp(TenantDtos.ForgotPasswordVerifyOtpRequest req) {
        RecoveryTarget target = resolveAdminRecoveryTarget(req.identifier(), req.tenantSlug());
        TenantDtos.VerifyOtpResponse verified = registrationOtpService.verifyOtpForPurpose(
                target.email(),
                req.otp(),
                OtpPurpose.ADMIN_RECOVERY
        );
        return new TenantDtos.ForgotPasswordVerifyOtpResponse(
                true,
                RegistrationOtpService.maskEmail(verified.email()),
                verified.emailVerificationToken(),
                verified.expiresAt()
        );
    }

    @Transactional
    public void resetForgotAdminCredentials(TenantDtos.ForgotPasswordResetRequest req) {
        RecoveryTarget target = resolveAdminRecoveryTarget(req.identifier(), req.tenantSlug());
        String newPassword = validateStrongPasswordAndConfirm(req.newPassword(), req.confirmNewPassword());
        @Nullable String newPin = null;
        if (req.newPin() != null && !req.newPin().isBlank()) {
            newPin = validatePinAndConfirm(
                    req.newPin(),
                    req.confirmNewPin() != null ? req.confirmNewPin() : ""
            );
        }

        registrationOtpService.consumeTokenForPurpose(target.email(), req.recoveryToken(), OtpPurpose.ADMIN_RECOVERY);

        UserAccount admin = target.admin();
        Instant now = Instant.now();
        admin.setPasswordHash(passwordEncoder.encode(newPassword));
        if (newPin != null) {
            admin.setPinHash(passwordEncoder.encode(newPin));
        }
        admin.setTokenVersion(admin.getTokenVersion() + 1);
        admin.setPasswordChangedAt(now);
        admin.setUpdatedAt(now);
        userAccountRepository.saveAndFlush(admin);

        eventPublisher.publishEvent(new AuditLogEvent(
                target.tenant().getId(),
                AuditLogEvent.AuditActionType.ADMIN_CREDENTIAL_RECOVERY,
                "UserAccount",
                String.valueOf(admin.getId()),
                admin.getUsername(),
                "Recovery-Flow",
                "Recovered Admin credentials via verified email OTP (all previous sessions invalidated)",
                null,
                Map.of("userId", Objects.requireNonNull(admin.getId()), "tokenVersion", admin.getTokenVersion())
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(target.tenant().getId(), "STAFF_UPDATED"));

        registrationOtpService.sendSecurityAlertEmail(
                target.email(),
                admin.getUsername(),
                target.tenant().getPharmacyName(),
                "Admin password/PIN reset via Email OTP recovery flow"
        );
    }

    public static String validateStrongPasswordAndConfirm(String rawPassword, String rawConfirm) {
        if (rawPassword == null
                || rawPassword.length() < 8
                || !rawPassword.chars().anyMatch(Character::isLetter)
                || !rawPassword.chars().anyMatch(Character::isDigit)) {
            throw new BusinessRuleException(
                    "WEAK_PASSWORD",
                    "Password must be at least 8 characters long and include both letters and numbers."
            );
        }
        if (!rawPassword.equals(rawConfirm)) {
            throw new BusinessRuleException("PASSWORD_MISMATCH", "Password and Confirm Password do not match.");
        }
        return rawPassword;
    }

    public static String validatePinAndConfirm(String rawPin, String rawConfirm) {
        String pin = rawPin == null ? "" : rawPin.trim();
        if (!pin.matches("^\\d{4,6}$")) {
            throw new BusinessRuleException("INVALID_PIN", "Quick POS PIN must be 4 to 6 numeric digits.");
        }
        if (!pin.equals(rawConfirm == null ? "" : rawConfirm.trim())) {
            throw new BusinessRuleException("PIN_MISMATCH", "Quick POS PIN and Confirm PIN do not match.");
        }
        return pin;
    }

    public TenantDtos.LoginResponse issuePlatformLoginResponse(UserAccount user, Tenant tenant) {
        return issueLoginResponse(user, tenant, "Platform-Console");
    }

    private TenantDtos.LoginResponse issueLoginResponse(UserAccount user, Tenant tenant, String terminalCode) {
        Long userId = user.getId() != null ? user.getId() : 0L;
        AuthenticatedUser principal = new AuthenticatedUser(
                userId,
                tenant.getId(),
                tenant.getTenantSlug(),
                user.getUsername(),
                user.getFullName(),
                user.getRole().name(),
                terminalCode
        );
        JwtService.IssuedToken issued = jwtService.issueToken(principal, user.getTokenVersion());
        TenantDtos.UserAccountDto userDto = new TenantDtos.UserAccountDto(
                userId,
                tenant.getId(),
                tenant.getTenantSlug(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.isActive(),
                user.getPinHash() != null && !user.getPinHash().isBlank(),
                user.getCreatedAt()
        );
        return new TenantDtos.LoginResponse(
                issued.token(),
                issued.expiresAt(),
                userDto,
                terminalCode,
                tenantService.getStoreSettingsForTenant(tenant.getId(), tenant.getTenantSlug())
        );
    }

    private boolean matchesPasswordOrPin(UserAccount user, @Nullable String password, @Nullable String pin) {
        if (password != null && !password.isBlank()) {
            return passwordEncoder.matches(password, user.getPasswordHash());
        }
        if (pin != null && !pin.isBlank() && user.getPinHash() != null) {
            return passwordEncoder.matches(pin.trim(), user.getPinHash());
        }
        return false;
    }

    private RecoveryTarget resolveAdminRecoveryTarget(String rawIdentifier, @Nullable String rawTenantSlug) {
        String id = rawIdentifier.trim();
        Optional<Tenant> scopedTenant = rawTenantSlug != null && !rawTenantSlug.isBlank()
                ? Optional.of(tenantRepository.findByTenantSlugIgnoreCase(rawTenantSlug.trim().toLowerCase(Locale.ROOT))
                        .orElseThrow(() -> new BusinessRuleException("TENANT_NOT_FOUND", "Unknown workspace slug: " + rawTenantSlug)))
                : Optional.empty();

        Set<UserAccount> matchedAdmins = new LinkedHashSet<>();

        userAccountRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(id, id).stream()
                .filter(u -> u.isActive() && (u.getRole() == UserRole.ADMIN || u.getRole() == UserRole.SUPER_ADMIN))
                .filter(u -> scopedTenant.isEmpty() || u.getTenantId().equals(scopedTenant.get().getId()))
                .forEach(matchedAdmins::add);

        if (matchedAdmins.isEmpty()) {
            if (scopedTenant.isPresent()) {
                Tenant t = scopedTenant.get();
                if (t.getEmail().equalsIgnoreCase(id)) {
                    userAccountRepository.findFirstByTenantIdAndRoleAndActiveTrueOrderByIdAsc(t.getId(), UserRole.ADMIN)
                            .ifPresent(matchedAdmins::add);
                }
            } else {
                tenantRepository.findAll().stream()
                        .filter(t -> t.getEmail().equalsIgnoreCase(id))
                        .findFirst()
                        .flatMap(t -> userAccountRepository.findFirstByTenantIdAndRoleAndActiveTrueOrderByIdAsc(t.getId(), UserRole.ADMIN))
                        .ifPresent(matchedAdmins::add);
            }
        }

        if (matchedAdmins.isEmpty()) {
            throw new BusinessRuleException("ADMIN_ACCOUNT_NOT_FOUND", "No active Admin account found for '" + id + "'.");
        }
        if (matchedAdmins.size() > 1) {
            throw new BusinessRuleException(
                    "TENANT_SLUG_REQUIRED",
                    "Multiple pharmacies match '" + id + "'. Enter your Workspace Slug to recover your Admin credentials."
            );
        }

        UserAccount admin = matchedAdmins.iterator().next();
        Tenant tenant = tenantRepository.findById(admin.getTenantId())
                .orElseThrow(() -> new NotFoundException("Tenant workspace not found"));
        String email = resolveUserNotificationEmail(admin, tenant);
        return new RecoveryTarget(tenant, admin, email);
    }

    private static String resolveUserNotificationEmail(UserAccount user, Tenant tenant) {
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase(Locale.ROOT);
        }
        return tenant.getEmail().trim().toLowerCase(Locale.ROOT);
    }

    private String generateUniqueSlug(String pharmacyName) {
        String base = pharmacyName.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isBlank()) {
            base = "pharmacy";
        }
        if (base.length() > 64) {
            base = base.substring(0, 64).replaceAll("-+$", "");
        }
        String candidate = base;
        int suffix = 2;
        while (tenantRepository.existsByTenantSlugIgnoreCase(candidate)
                || TenantContext.PLATFORM_TENANT_SLUG.equalsIgnoreCase(candidate)) {
            candidate = base + "-" + suffix++;
        }
        return candidate;
    }

    private record RecoveryTarget(Tenant tenant, UserAccount admin, String email) {}
}
