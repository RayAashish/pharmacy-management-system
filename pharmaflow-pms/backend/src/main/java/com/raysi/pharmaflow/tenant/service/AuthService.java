package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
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
            throw new BusinessRuleException("TENANT_SUSPENDED", "This pharmacy subscription is suspended. Contact platform support.");
        }

        if (!user.isActive()) {
            throw new BusinessRuleException("ACCOUNT_DISABLED", "User account is deactivated");
        }

        boolean authenticated = false;
        if (request.password() != null && !request.password().isBlank()) {
            authenticated = passwordEncoder.matches(request.password(), user.getPasswordHash());
        } else if (request.pin() != null && !request.pin().isBlank() && user.getPinHash() != null) {
            authenticated = passwordEncoder.matches(request.pin().trim(), user.getPinHash());
        }

        if (!authenticated) {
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

        Long userId = user.getId() != null ? user.getId() : 0L;
        AuthenticatedUser principal = new AuthenticatedUser(
                userId,
                resolvedTenant.getId(),
                resolvedTenant.getTenantSlug(),
                user.getUsername(),
                user.getFullName(),
                user.getRole().name(),
                terminalCode
        );
        JwtService.IssuedToken issued = jwtService.issueToken(principal);

        TenantDtos.UserAccountDto userDto = new TenantDtos.UserAccountDto(
                userId,
                resolvedTenant.getId(),
                resolvedTenant.getTenantSlug(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.isActive(),
                user.getPinHash() != null && !user.getPinHash().isBlank(),
                user.getCreatedAt()
        );

        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettingsForTenant(
                resolvedTenant.getId(),
                resolvedTenant.getTenantSlug()
        );

        return new TenantDtos.LoginResponse(
                issued.token(),
                issued.expiresAt(),
                userDto,
                terminalCode,
                storeSettings
        );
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

        String password = request.password();
        if (password.length() < 8
                || !password.chars().anyMatch(Character::isLetter)
                || !password.chars().anyMatch(Character::isDigit)) {
            throw new BusinessRuleException(
                    "WEAK_PASSWORD",
                    "Password must be at least 8 characters long and include both letters and numbers."
            );
        }
        if (!password.equals(request.confirmPassword())) {
            throw new BusinessRuleException("PASSWORD_MISMATCH", "Password and Confirm Password do not match.");
        }

        String pin = request.quickPin().trim();
        if (!pin.matches("^\\d{4,6}$")) {
            throw new BusinessRuleException("INVALID_PIN", "Quick POS PIN must be 4 to 6 numeric digits.");
        }
        if (!pin.equals(request.confirmQuickPin().trim())) {
            throw new BusinessRuleException("PIN_MISMATCH", "Quick POS PIN and Confirm PIN do not match.");
        }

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

        String counterDisplay = request.initialCounterName() != null && !request.initialCounterName().isBlank()
                ? request.initialCounterName().trim()
                : "Main Counter";
        Terminal defaultTerminal = terminalRepository.save(
                new Terminal(tenantId, "Counter-1", counterDisplay, TerminalType.HYBRID, request.receiptPaperSize())
        );

        String passwordHash = passwordEncoder.encode(password);
        String pinHash = passwordEncoder.encode(pin);

        UserAccount owner = userAccountRepository.save(new UserAccount(
                tenantId,
                username,
                email,
                request.ownerName().trim(),
                passwordHash,
                pinHash,
                UserRole.ADMIN
        ));
        usernameAvailabilityService.registerUsername(username);

        Long ownerId = owner.getId() != null ? owner.getId() : 0L;
        AuthenticatedUser principal = new AuthenticatedUser(
                ownerId,
                tenantId,
                slug,
                owner.getUsername(),
                owner.getFullName(),
                owner.getRole().name(),
                defaultTerminal.getCode()
        );
        JwtService.IssuedToken issued = jwtService.issueToken(principal);

        TenantDtos.UserAccountDto userDto = new TenantDtos.UserAccountDto(
                ownerId,
                tenantId,
                slug,
                owner.getUsername(),
                owner.getEmail(),
                owner.getFullName(),
                owner.getRole(),
                owner.isActive(),
                owner.getPinHash() != null && !owner.getPinHash().isBlank(),
                owner.getCreatedAt()
        );

        return new TenantDtos.LoginResponse(
                issued.token(),
                issued.expiresAt(),
                userDto,
                defaultTerminal.getCode(),
                tenantService.getStoreSettingsForTenant(tenantId, slug)
        );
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
}
