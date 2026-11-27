package com.raysi.pharmaflow.tenant.dto;

import com.raysi.pharmaflow.tenant.model.CalendarMode;
import com.raysi.pharmaflow.tenant.model.PaperSize;
import com.raysi.pharmaflow.tenant.model.TerminalType;
import com.raysi.pharmaflow.tenant.model.UserRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

public final class TenantDtos {

    private TenantDtos() {}

    public record LoginRequest(
            @NotBlank String username,
            @Nullable String password,
            @Nullable String pin,
            @Nullable String terminalCode
    ) {}

    public record UserAccountDto(
            Long id,
            String username,
            String fullName,
            UserRole role,
            boolean active,
            boolean hasPin,
            Instant createdAt
    ) {}

    public record LoginResponse(
            String token,
            Instant expiresAt,
            UserAccountDto user,
            String terminalCode,
            StoreSettingsDto storeSettings
    ) {}

    public record PublicStoreProfileDto(
            String storeName,
            String tagline,
            String logoUrl,
            CalendarMode calendarMode,
            String currencySymbol
    ) {}

    public record StoreSettingsDto(
            Long id,
            String storeName,
            String legalName,
            String tagline,
            String logoUrl,
            String licenseNumber,
            String taxRegistrationNo,
            String address,
            String phone,
            String email,
            String receiptFooter,
            PaperSize receiptPaperSize,
            CalendarMode calendarMode,
            String fiscalYearCode,
            String currencySymbol,
            Instant updatedAt
    ) {}

    public record UpdateStoreSettingsRequest(
            @NotBlank @Size(max = 160) String storeName,
            @NotBlank @Size(max = 200) String legalName,
            @Size(max = 200) String tagline,
            @NotBlank @Size(max = 500) String logoUrl,
            @NotBlank @Size(max = 100) String licenseNumber,
            @NotBlank @Size(max = 100) String taxRegistrationNo,
            @NotBlank @Size(max = 300) String address,
            @NotBlank @Size(max = 60) String phone,
            @Size(max = 120) String email,
            @NotBlank @Size(max = 400) String receiptFooter,
            @NotNull PaperSize receiptPaperSize,
            @NotNull CalendarMode calendarMode,
            @NotBlank @Size(max = 24) String fiscalYearCode,
            @NotBlank @Size(max = 12) String currencySymbol
    ) {}

    public record CreateUserRequest(
            @NotBlank @Size(min = 3, max = 64) String username,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(min = 4, max = 100) String password,
            @Nullable @Size(min = 4, max = 10) String pin,
            @NotNull UserRole role
    ) {}

    public record UpdateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotNull UserRole role,
            boolean active,
            @Nullable String password,
            @Nullable String pin
    ) {}

    public record TerminalDto(
            Long id,
            String code,
            String name,
            TerminalType terminalType,
            boolean active,
            Instant lastSeenAt
    ) {}

    public record CreateTerminalRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 100) String name,
            @NotNull TerminalType terminalType
    ) {}
}
