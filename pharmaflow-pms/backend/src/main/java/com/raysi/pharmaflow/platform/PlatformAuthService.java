package com.raysi.pharmaflow.platform;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.ApiException;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.model.UserAccount;
import com.raysi.pharmaflow.tenant.model.UserRole;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import com.raysi.pharmaflow.tenant.service.AuthService;
import com.raysi.pharmaflow.tenant.service.RegistrationOtpService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PlatformAuthService {

    private final UserAccountRepository userAccountRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final RegistrationOtpService registrationOtpService;
    private final AuthService authService;
    private final ApplicationEventPublisher eventPublisher;

    public PlatformAuthService(
            UserAccountRepository userAccountRepository,
            TenantRepository tenantRepository,
            PasswordEncoder passwordEncoder,
            RegistrationOtpService registrationOtpService,
            AuthService authService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.userAccountRepository = userAccountRepository;
        this.tenantRepository = tenantRepository;
        this.passwordEncoder = passwordEncoder;
        this.registrationOtpService = registrationOtpService;
        this.authService = authService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public TenantDtos.PlatformLoginStep1Response loginStep1(TenantDtos.PlatformLoginStep1Request request) {
        String identifier = request.identifier().trim();
        String password = request.password();
        if (identifier.isBlank() || password == null || password.isBlank()) {
            throw new BadCredentialsException("Super-Admin email/username and password are required.");
        }

        List<UserAccount> matches = userAccountRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(identifier, identifier);
        if (matches.isEmpty()) {
            throw new BadCredentialsException("Invalid Super-Admin credentials.");
        }

        UserAccount superAdminMatch = matches.stream()
                .filter(u -> u.getRole() == UserRole.SUPER_ADMIN)
                .filter(u -> passwordEncoder.matches(password, u.getPasswordHash()))
                .findFirst()
                .orElse(null);

        if (superAdminMatch == null) {
            boolean anySuperWithWrongPassword = matches.stream()
                    .anyMatch(u -> u.getRole() == UserRole.SUPER_ADMIN);
            boolean nonSuperMatchedPassword = matches.stream()
                    .anyMatch(u -> u.getRole() != UserRole.SUPER_ADMIN
                            && passwordEncoder.matches(password, u.getPasswordHash()));
            boolean onlyNonSuperUsers = matches.stream()
                    .noneMatch(u -> u.getRole() == UserRole.SUPER_ADMIN);

            if (nonSuperMatchedPassword || (!anySuperWithWrongPassword && onlyNonSuperUsers)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SUPER_ADMIN_ONLY",
                        "Platform Control Plane sign-in is strictly restricted to SUPER_ADMIN accounts."
                );
            }
            throw new BadCredentialsException("Invalid Super-Admin credentials.");
        }

        if (!superAdminMatch.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Super-Admin account is deactivated.");
        }

        Tenant platformTenant = tenantRepository.findById(superAdminMatch.getTenantId())
                .orElseThrow(() -> new BadCredentialsException("Platform tenant not configured."));
        if (!"ACTIVE".equalsIgnoreCase(platformTenant.getStatus())) {
            throw new BusinessRuleException("TENANT_SUSPENDED", "Platform tenant is not active.");
        }

        String recipientEmail = resolveSuperAdminEmail(superAdminMatch, platformTenant);
        RegistrationOtpService.PlatformChallengeIssued issued =
                registrationOtpService.sendPlatform2faChallenge(superAdminMatch.getId(), recipientEmail);

        return new TenantDtos.PlatformLoginStep1Response(
                issued.challengeId(),
                issued.maskedEmail(),
                issued.expiresInSeconds(),
                issued.cooldownSeconds(),
                issued.message()
        );
    }

    public TenantDtos.LoginResponse loginStep2(TenantDtos.PlatformLoginStep2Request request) {
        Long userId = registrationOtpService.verifyPlatform2faChallenge(request.challengeId(), request.otp());
        if (userId == null) {
            throw new BadCredentialsException("Invalid 2FA challenge user reference.");
        }

        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BadCredentialsException("Super-Admin account not found."));
        if (user.getRole() != UserRole.SUPER_ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "SUPER_ADMIN_ONLY",
                    "Platform Control Plane access is restricted to SUPER_ADMIN."
            );
        }
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Super-Admin account is deactivated.");
        }

        Tenant platformTenant = tenantRepository.findById(user.getTenantId())
                .orElseThrow(() -> new BadCredentialsException("Platform tenant not found."));

        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.PLATFORM_TENANT_ID,
                AuditLogEvent.AuditActionType.PLATFORM_2FA_LOGIN,
                "UserAccount",
                String.valueOf(user.getId()),
                user.getUsername(),
                "Platform-Console",
                "Verified Super-Admin 2FA Gmail OTP login (" + user.getUsername() + ")",
                null,
                Map.of("challengeId", request.challengeId().toString())
        ));

        return authService.issuePlatformLoginResponse(user, platformTenant);
    }

    private static String resolveSuperAdminEmail(UserAccount user, Tenant platformTenant) {
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail().trim().toLowerCase(Locale.ROOT);
        }
        return platformTenant.getEmail().trim().toLowerCase(Locale.ROOT);
    }
}
