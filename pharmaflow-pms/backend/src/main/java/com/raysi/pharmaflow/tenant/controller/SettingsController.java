package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {

    private final TenantService tenantService;

    public SettingsController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/public")
    public TenantDtos.PublicStoreProfileDto publicProfile(
            @RequestParam(required = false) @Nullable String tenantSlug
    ) {
        return tenantService.getPublicStoreProfile(tenantSlug);
    }

    @GetMapping
    public TenantDtos.StoreSettingsDto getSettings() {
        return tenantService.getStoreSettings();
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.StoreSettingsDto updateSettings(@Valid @RequestBody TenantDtos.UpdateStoreSettingsRequest request) {
        return tenantService.updateStoreSettings(request);
    }
}
