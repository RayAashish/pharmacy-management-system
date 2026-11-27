package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformAdminController {

    private final TenantService tenantService;

    public PlatformAdminController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/tenants")
    public List<TenantDtos.PlatformTenantSummaryDto> listTenants() {
        return tenantService.listPlatformTenants();
    }

    @PatchMapping("/tenants/{id}/status")
    public TenantDtos.PlatformTenantSummaryDto updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody TenantDtos.UpdateTenantStatusRequest request
    ) {
        return tenantService.updateTenantStatus(id, request.status());
    }

    @PatchMapping("/tenants/{id}/tier")
    public TenantDtos.PlatformTenantSummaryDto updateTier(
            @PathVariable UUID id,
            @Valid @RequestBody TenantDtos.UpdateTenantTierRequest request
    ) {
        return tenantService.updateTenantTier(id, request.subscriptionTier());
    }
}
