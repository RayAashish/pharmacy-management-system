package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public interface TenantService {

    TenantDtos.PublicStoreProfileDto getPublicStoreProfile(@Nullable String tenantSlug);

    TenantDtos.WorkspaceBrandingDto getPublicWorkspaceBranding(String tenantSlug);

    List<TenantDtos.TerminalDto> listPublicTerminals(@Nullable String tenantSlug);

    TenantDtos.StoreSettingsDto getStoreSettings();

    TenantDtos.StoreSettingsDto getStoreSettingsForTenant(UUID tenantId, String tenantSlug);

    TenantDtos.StoreSettingsDto updateStoreSettings(TenantDtos.UpdateStoreSettingsRequest request);

    TenantDtos.StoreSettingsDto updateExchangeRateSettings(TenantDtos.UpdateExchangeRateRequest request);

    List<TenantDtos.TerminalDto> listTerminals(boolean activeOnly);

    TenantDtos.TerminalDto createTerminal(TenantDtos.CreateTerminalRequest request);

    TenantDtos.TerminalDto updateTerminal(Long id, TenantDtos.UpdateTerminalRequest request);

    TenantDtos.TerminalDto updateTerminalStatus(Long id, boolean active);

    TenantDtos.TerminalDto toggleTerminal(Long id);

    TenantDtos.TerminalDto resolveCurrentTerminal();

    String verifySupervisorPin(String rawPin);

    void touchTerminalHeartbeat(String terminalCode);

    List<TenantDtos.UserAccountDto> listUsers();

    TenantDtos.UserAccountDto createUser(TenantDtos.CreateUserRequest request);

    TenantDtos.UserAccountDto updateUser(Long id, TenantDtos.UpdateUserRequest request);

    TenantDtos.UserAccountDto resetStaffCredentials(Long id, TenantDtos.ResetStaffCredentialsRequest request);

    List<TenantDtos.PlatformTenantSummaryDto> listPlatformTenants();

    TenantDtos.PlatformControlOverviewDto getPlatformOverview();

    TenantDtos.PlatformTenantDetailDto getPlatformTenantDetails(UUID tenantId);

    TenantDtos.PlatformTenantSummaryDto updateTenantStatus(UUID tenantId, String status, @Nullable String reason);

    TenantDtos.PlatformTenantSummaryDto updateTenantTier(UUID tenantId, String tier);

    TenantDtos.PlatformTenantSummaryDto updateTenantControls(UUID tenantId, TenantDtos.UpdateTenantControlsRequest request);

    TenantDtos.SendSecurityOtpResponse dispatchTenantAdminRecoveryOtp(UUID tenantId);
}
