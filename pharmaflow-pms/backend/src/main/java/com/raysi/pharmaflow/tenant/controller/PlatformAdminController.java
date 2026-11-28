package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.service.BackupService;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final TenantRepository tenantRepository;
    private final BackupService backupService;

    public PlatformAdminController(
            TenantService tenantService,
            TenantRepository tenantRepository,
            BackupService backupService
    ) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.backupService = backupService;
    }

    @GetMapping("/overview")
    public TenantDtos.PlatformControlOverviewDto overview() {
        return tenantService.getPlatformOverview();
    }

    @GetMapping("/tenants")
    public List<TenantDtos.PlatformTenantSummaryDto> listTenants() {
        return tenantService.listPlatformTenants();
    }

    @GetMapping("/tenants/{id}/details")
    public TenantDtos.PlatformTenantDetailDto tenantDetails(@PathVariable UUID id) {
        return tenantService.getPlatformTenantDetails(id);
    }

    @PatchMapping("/tenants/{id}/status")
    public TenantDtos.PlatformTenantSummaryDto updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody TenantDtos.UpdateTenantStatusRequest request
    ) {
        return tenantService.updateTenantStatus(id, request.status(), request.reason());
    }

    @PatchMapping("/tenants/{id}/tier")
    public TenantDtos.PlatformTenantSummaryDto updateTier(
            @PathVariable UUID id,
            @Valid @RequestBody TenantDtos.UpdateTenantTierRequest request
    ) {
        return tenantService.updateTenantTier(id, request.subscriptionTier());
    }

    @PatchMapping("/tenants/{id}/controls")
    public TenantDtos.PlatformTenantSummaryDto updateControls(
            @PathVariable UUID id,
            @Valid @RequestBody TenantDtos.UpdateTenantControlsRequest request
    ) {
        return tenantService.updateTenantControls(id, request);
    }

    @PostMapping("/tenants/{id}/force-backup")
    public BackupDtos.BackupHistoryDto forceTenantSnapshot(@PathVariable UUID id) {
        Tenant tenant = tenantRepository.findById(id)
                .filter(t -> !TenantContext.PLATFORM_TENANT_ID.equals(t.getId()))
                .orElseThrow(() -> new NotFoundException("Tenant not found: " + id));
        return backupService.triggerBackupForTenant(
                tenant.getId(),
                tenant.getTenantSlug(),
                "PLATFORM_ADMIN",
                "Forced snapshot triggered from Enterprise Control Plane",
                null,
                true
        );
    }

    @PostMapping("/tenants/{id}/send-admin-recovery-otp")
    public TenantDtos.SendSecurityOtpResponse sendAdminRecoveryOtp(@PathVariable UUID id) {
        return tenantService.dispatchTenantAdminRecoveryOtp(id);
    }
}
