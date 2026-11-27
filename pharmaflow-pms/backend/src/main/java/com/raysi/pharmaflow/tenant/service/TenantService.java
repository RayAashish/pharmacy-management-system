package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;

import java.util.List;

public interface TenantService {

    TenantDtos.PublicStoreProfileDto getPublicStoreProfile();

    TenantDtos.StoreSettingsDto getStoreSettings();

    TenantDtos.StoreSettingsDto updateStoreSettings(TenantDtos.UpdateStoreSettingsRequest request);

    List<TenantDtos.TerminalDto> listTerminals(boolean activeOnly);

    TenantDtos.TerminalDto createTerminal(TenantDtos.CreateTerminalRequest request);

    TenantDtos.TerminalDto toggleTerminal(Long id);

    void touchTerminalHeartbeat(String terminalCode);

    List<TenantDtos.UserAccountDto> listUsers();

    TenantDtos.UserAccountDto createUser(TenantDtos.CreateUserRequest request);

    TenantDtos.UserAccountDto updateUser(Long id, TenantDtos.UpdateUserRequest request);
}
