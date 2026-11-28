package com.raysi.pharmaflow.tenant.dto;

import com.raysi.pharmaflow.tenant.model.CalendarMode;
import com.raysi.pharmaflow.tenant.model.PaperSize;
import com.raysi.pharmaflow.tenant.model.TerminalType;
import com.raysi.pharmaflow.tenant.model.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TenantDtos {

    private TenantDtos() {}

    public record LoginRequest(
            @NotBlank String username,
            @Nullable String password,
            @Nullable String pin,
            @Nullable String terminalCode,
            @Nullable String tenantSlug
    ) {}

    public record SendOtpRequest(
            @NotBlank @Email @Size(max = 160) String email
    ) {}

    public record SendOtpResponse(
            String email,
            int cooldownSeconds,
            int expiresInSeconds,
            String message
    ) {}

    public record VerifyOtpRequest(
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Size(min = 6, max = 6) String otp
    ) {}

    public record VerifyOtpResponse(
            boolean verified,
            String email,
            String emailVerificationToken,
            Instant expiresAt
    ) {}

    public record UsernameBloomSnapshotDto(
            int bitSize,
            int hashCount,
            String bitsetBase64,
            long seededCount
    ) {}

    public record UsernameCheckResponse(
            boolean available,
            String normalized,
            boolean validFormat,
            String reason,
            List<String> suggestions
    ) {}

    public record RegisterPharmacyRequest(
            @NotBlank @Size(max = 160) String pharmacyName,
            @NotBlank @Size(max = 120) String ownerName,
            @NotBlank @Size(min = 3, max = 40) String username,
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Size(max = 120) String emailVerificationToken,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(min = 8, max = 100) String confirmPassword,
            @NotBlank @Size(min = 4, max = 6) String quickPin,
            @NotBlank @Size(min = 4, max = 6) String confirmQuickPin,
            @NotBlank @Size(max = 100) String drugLicenseNo,
            @NotBlank @Size(max = 100) String confirmDrugLicenseNo,
            @NotBlank @Size(max = 100) String taxId,
            @NotBlank @Size(max = 100) String confirmTaxId,
            @NotBlank @Size(max = 300) String address,
            @NotBlank @Size(max = 40) String phone,
            @Nullable @Size(max = 100) String initialCounterName,
            @NotBlank @Size(max = 12) String currencySymbol,
            @NotNull CalendarMode calendarMode,
            @NotNull PaperSize receiptPaperSize
    ) {}

    public record UserAccountDto(
            Long id,
            UUID tenantId,
            String tenantSlug,
            String username,
            @Nullable String email,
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
            UUID tenantId,
            String tenantSlug,
            String storeName,
            String tagline,
            String logoUrl,
            CalendarMode calendarMode,
            String currencySymbol
    ) {}

    public record StoreSettingsDto(
            UUID tenantId,
            String tenantSlug,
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
            @Nullable @Email @Size(max = 160) String email,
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
            String terminalCode,
            String name,
            String displayName,
            TerminalType terminalType,
            @Nullable PaperSize receiptPaperSize,
            boolean active,
            Instant lastSeenAt
    ) {}

    public record CreateTerminalRequest(
            @Nullable @Size(max = 40) String code,
            @Nullable @Size(max = 100) String name,
            @Nullable @Size(max = 100) String displayName,
            @Nullable TerminalType terminalType,
            @Nullable PaperSize receiptPaperSize
    ) {}

    public record UpdateTerminalRequest(
            @Nullable @Size(max = 100) String name,
            @Nullable @Size(max = 100) String displayName,
            @NotNull TerminalType terminalType,
            @Nullable PaperSize receiptPaperSize
    ) {}

    public record UpdateTerminalStatusRequest(
            boolean active
    ) {}

    public record PlatformTenantSummaryDto(
            UUID id,
            String tenantSlug,
            String pharmacyName,
            String legalEntityName,
            String email,
            String phone,
            String subscriptionTier,
            String status,
            long terminalCount,
            long userCount,
            long invoiceCount,
            @Nullable Instant lastBackupAt,
            @Nullable String lastBackupStatus,
            Instant createdAt
    ) {}

    public record UpdateTenantStatusRequest(
            @NotBlank String status
    ) {}

    public record UpdateTenantTierRequest(
            @NotBlank String subscriptionTier
    ) {}
}
