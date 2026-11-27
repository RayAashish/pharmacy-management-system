package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public TenantDtos.LoginResponse login(@Valid @RequestBody TenantDtos.LoginRequest request) {
        return authService.login(request);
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
}
