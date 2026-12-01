package com.raysi.pharmaflow.platform;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/auth")
public class PlatformAuthController {

    private final PlatformAuthService platformAuthService;

    public PlatformAuthController(PlatformAuthService platformAuthService) {
        this.platformAuthService = platformAuthService;
    }

    @PostMapping("/login-step1")
    public TenantDtos.PlatformLoginStep1Response loginStep1(
            @Valid @RequestBody TenantDtos.PlatformLoginStep1Request request
    ) {
        return platformAuthService.loginStep1(request);
    }

    @PostMapping("/login-step2")
    public TenantDtos.LoginResponse loginStep2(
            @Valid @RequestBody TenantDtos.PlatformLoginStep2Request request
    ) {
        return platformAuthService.loginStep2(request);
    }
}
