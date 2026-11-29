package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.AuthService;
import com.raysi.pharmaflow.tenant.service.RegistrationOtpService;
import com.raysi.pharmaflow.tenant.service.UsernameAvailabilityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RegistrationOtpService registrationOtpService;
    private final UsernameAvailabilityService usernameAvailabilityService;

    public AuthController(
            AuthService authService,
            RegistrationOtpService registrationOtpService,
            UsernameAvailabilityService usernameAvailabilityService
    ) {
        this.authService = authService;
        this.registrationOtpService = registrationOtpService;
        this.usernameAvailabilityService = usernameAvailabilityService;
    }

    @PostMapping("/login")
    public TenantDtos.LoginResponse login(@Valid @RequestBody TenantDtos.LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/verify-credentials")
    public TenantDtos.VerifyCredentialsResponse verifyCredentials(
            @RequestBody TenantDtos.VerifyCredentialsRequest request
    ) {
        return authService.verifyCredentials(request);
    }

    @PostMapping("/send-security-otp")
    public TenantDtos.SendSecurityOtpResponse sendSecurityOtp() {
        return authService.sendCurrentUserSecurityOtp();
    }

    @PostMapping("/change-my-credentials")
    public TenantDtos.LoginResponse changeMyCredentials(
            @Valid @RequestBody TenantDtos.ChangeMyCredentialsRequest request
    ) {
        return authService.changeMyCredentials(request);
    }

    @PostMapping("/forgot-password/send-otp")
    public TenantDtos.SendSecurityOtpResponse forgotPasswordSendOtp(
            @Valid @RequestBody TenantDtos.ForgotPasswordSendOtpRequest request
    ) {
        return authService.sendForgotAdminOtp(request);
    }

    @PostMapping("/forgot-password/verify-otp")
    public TenantDtos.ForgotPasswordVerifyOtpResponse forgotPasswordVerifyOtp(
            @Valid @RequestBody TenantDtos.ForgotPasswordVerifyOtpRequest request
    ) {
        return authService.verifyForgotAdminOtp(request);
    }

    @PostMapping("/forgot-password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPasswordReset(@Valid @RequestBody TenantDtos.ForgotPasswordResetRequest request) {
        authService.resetForgotAdminCredentials(request);
    }

    @PostMapping("/send-registration-otp")
    public TenantDtos.SendOtpResponse sendRegistrationOtp(@Valid @RequestBody TenantDtos.SendOtpRequest request) {
        return registrationOtpService.sendRegistrationOtp(request.email());
    }

    @PostMapping("/verify-registration-otp")
    public TenantDtos.VerifyOtpResponse verifyRegistrationOtp(@Valid @RequestBody TenantDtos.VerifyOtpRequest request) {
        return registrationOtpService.verifyRegistrationOtp(request.email(), request.otp());
    }

    @GetMapping("/username-bloom-snapshot")
    public TenantDtos.UsernameBloomSnapshotDto usernameBloomSnapshot() {
        return usernameAvailabilityService.getBloomSnapshot();
    }

    @GetMapping("/check-username")
    public TenantDtos.UsernameCheckResponse checkUsername(@RequestParam String username) {
        return usernameAvailabilityService.checkUsername(username);
    }

    @PostMapping("/register-pharmacy")
    @ResponseStatus(HttpStatus.CREATED)
    public TenantDtos.LoginResponse registerPharmacy(
            @Valid @RequestBody TenantDtos.RegisterPharmacyRequest request
    ) {
        return authService.registerPharmacy(request);
    }

    @GetMapping("/me")
    public AuthenticatedUser me() {
        return SecurityUtils.currentUser();
    }

    @PostMapping("/refresh")
    public TenantDtos.LoginResponse refresh() {
        return authService.refreshCurrentSession();
    }
}
