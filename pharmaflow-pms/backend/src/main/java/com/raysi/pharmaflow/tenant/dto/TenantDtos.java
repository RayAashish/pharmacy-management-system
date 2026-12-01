package com.raysi.pharmaflow.tenant.dto;

import com.raysi.pharmaflow.tenant.model.CalendarMode;
import com.raysi.pharmaflow.tenant.model.PaperSize;
import com.raysi.pharmaflow.tenant.model.TerminalType;
import com.raysi.pharmaflow.tenant.model.UserRole;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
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
            Instant updatedAt,
            boolean autoRefillRemindersEnabled,
            String baseCurrency,
            boolean secondaryCurrencyEnabled,
            String secondaryCurrencyCode,
            String fxRateMode,
            BigDecimal officialPeggedRate,
            BigDecimal customFxRate,
            boolean allowCashierFxOverride
    ) {
        public StoreSettingsDto(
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
        ) {
            this(
                    tenantId, tenantSlug, storeName, legalName, tagline, logoUrl, licenseNumber,
                    taxRegistrationNo, address, phone, email, receiptFooter, receiptPaperSize,
                    calendarMode, fiscalYearCode, currencySymbol, updatedAt, false,
                    "NPR", true, "INR", "PEGGED_OFFICIAL",
                    new BigDecimal("1.6000"), new BigDecimal("1.6000"), true
            );
        }

        public StoreSettingsDto(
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
                Instant updatedAt,
                boolean autoRefillRemindersEnabled
        ) {
            this(
                    tenantId, tenantSlug, storeName, legalName, tagline, logoUrl, licenseNumber,
                    taxRegistrationNo, address, phone, email, receiptFooter, receiptPaperSize,
                    calendarMode, fiscalYearCode, currencySymbol, updatedAt, autoRefillRemindersEnabled,
                    "NPR", true, "INR", "PEGGED_OFFICIAL",
                    new BigDecimal("1.6000"), new BigDecimal("1.6000"), true
            );
        }
    }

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
            @NotBlank @Size(max = 12) String currencySymbol,
            @Nullable Boolean autoRefillRemindersEnabled,
            @Nullable String currentPassword,
            @Nullable @Size(max = 8) String baseCurrency,
            @Nullable Boolean secondaryCurrencyEnabled,
            @Nullable @Size(max = 8) String secondaryCurrencyCode,
            @Nullable @Size(max = 24) String fxRateMode,
            @Nullable @DecimalMin("0.0001") BigDecimal officialPeggedRate,
            @Nullable @DecimalMin("0.0001") BigDecimal customFxRate,
            @Nullable Boolean allowCashierFxOverride
    ) {
        public UpdateStoreSettingsRequest(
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
                String currencySymbol
        ) {
            this(
                    storeName, legalName, tagline, logoUrl, licenseNumber, taxRegistrationNo,
                    address, phone, email, receiptFooter, receiptPaperSize, calendarMode,
                    fiscalYearCode, currencySymbol, null, null,
                    null, null, null, null, null, null, null
            );
        }

        public UpdateStoreSettingsRequest(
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
                @Nullable Boolean autoRefillRemindersEnabled,
                @Nullable String currentPassword
        ) {
            this(
                    storeName, legalName, tagline, logoUrl, licenseNumber, taxRegistrationNo,
                    address, phone, email, receiptFooter, receiptPaperSize, calendarMode,
                    fiscalYearCode, currencySymbol, autoRefillRemindersEnabled, currentPassword,
                    null, null, null, null, null, null, null
            );
        }
    }

    public record UpdateExchangeRateRequest(
            @NotBlank @Size(max = 8) String baseCurrency,
            boolean secondaryCurrencyEnabled,
            @NotBlank @Size(max = 8) String secondaryCurrencyCode,
            @NotBlank @Size(max = 24) String fxRateMode,
            @NotNull @DecimalMin("0.0001") BigDecimal officialPeggedRate,
            @NotNull @DecimalMin("0.0001") BigDecimal customFxRate,
            boolean allowCashierFxOverride,
            @Nullable @Size(max = 300) String reason
    ) {}

    public record LiveFxRateResponse(
            String fromCurrency,
            String toCurrency,
            BigDecimal rate,
            BigDecimal officialPeggedRate,
            BigDecimal customFxRate,
            String activeMode,
            boolean liveFetched,
            Instant fetchedAt,
            String note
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
            @Nullable @Email @Size(max = 160) String email,
            @NotNull UserRole role,
            boolean active,
            @Nullable String password,
            @Nullable String pin,
            @Nullable String confirmPin
    ) {}

    public record ResetStaffCredentialsRequest(
            @NotBlank String adminCurrentPassword,
            @Nullable String newPassword,
            @Nullable String confirmNewPassword,
            @Nullable String newPin,
            @Nullable String confirmNewPin
    ) {}

    public record VerifyCredentialsRequest(
            @Nullable String username,
            @Nullable String tenantSlug,
            @Nullable String password,
            @Nullable String pin
    ) {}

    public record VerifyCredentialsResponse(
            boolean verified,
            String username,
            UserRole role
    ) {}

    public record SendSecurityOtpResponse(
            String maskedEmail,
            int cooldownSeconds,
            int expiresInSeconds,
            String message
    ) {}

    public record ChangeMyCredentialsRequest(
            @NotBlank String currentPassword,
            @Nullable String newPassword,
            @Nullable String confirmNewPassword,
            @Nullable String newPin,
            @Nullable String confirmNewPin,
            @Nullable String securityOtp
    ) {}

    public record ForgotPasswordSendOtpRequest(
            @NotBlank String identifier,
            @Nullable String tenantSlug
    ) {}

    public record ForgotPasswordVerifyOtpRequest(
            @NotBlank String identifier,
            @Nullable String tenantSlug,
            @NotBlank @Size(min = 6, max = 6) String otp
    ) {}

    public record ForgotPasswordVerifyOtpResponse(
            boolean verified,
            String maskedEmail,
            String recoveryToken,
            Instant expiresAt
    ) {}

    public record ForgotPasswordResetRequest(
            @NotBlank String identifier,
            @Nullable String tenantSlug,
            @NotBlank String recoveryToken,
            @NotBlank String newPassword,
            @NotBlank String confirmNewPassword,
            @Nullable String newPin,
            @Nullable String confirmNewPin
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
            Instant createdAt,
            int maxTerminals,
            int maxStaffSeats,
            @Nullable Instant trialEndsAt,
            boolean aiScannerEnabled,
            boolean multiCloudBackupEnabled,
            @Nullable String suspensionReason,
            long catalogCount,
            long salesReturnCount,
            @Nullable Instant lastActiveAt
    ) {}

    public record PlatformControlOverviewDto(
            long totalPharmacies,
            long activePharmacies,
            long suspendedPharmacies,
            long trialPharmacies,
            long paidPharmacies,
            long totalActiveTerminals,
            long invoicesLast24h,
            double backupCompliancePercent,
            List<PlatformTenantSummaryDto> tenants
    ) {}

    public record PlatformTenantDetailDto(
            PlatformTenantSummaryDto summary,
            List<TerminalDto> terminals,
            long activeStaffCount,
            long totalStaffCount,
            long catalogCount,
            long totalInvoices,
            long totalSalesReturns,
            @Nullable Instant lastActiveAt,
            List<com.raysi.pharmaflow.backup.dto.BackupDtos.BackupHistoryDto> backups,
            List<com.raysi.pharmaflow.compliance.dto.ComplianceDtos.AuditLogDto> platformAuditEvents
    ) {}

    public record UpdateTenantStatusRequest(
            @NotBlank String status,
            @Nullable @Size(max = 400) String reason
    ) {}

    public record UpdateTenantTierRequest(
            @NotBlank String subscriptionTier
    ) {}

    public record UpdateTenantControlsRequest(
            @NotBlank String subscriptionTier,
            @Nullable Instant trialEndsAt,
            int maxTerminals,
            int maxStaffSeats,
            boolean aiScannerEnabled,
            boolean multiCloudBackupEnabled
    ) {}

    public record PublicTerminalOptionDto(
            Long id,
            String code,
            String name,
            String displayName,
            TerminalType terminalType,
            PaperSize receiptPaperSize,
            boolean active
    ) {}

    public record WorkspaceBrandingDto(
            UUID tenantId,
            String tenantSlug,
            String pharmacyDisplayName,
            String storeName,
            String tagline,
            String logoUrl,
            CalendarMode calendarMode,
            String currencySymbol,
            String defaultTerminalCode,
            List<PublicTerminalOptionDto> activeTerminals
    ) {}

    public record PlatformLoginStep1Request(
            @NotBlank @Size(max = 160) String identifier,
            @NotBlank @Size(max = 200) String password
    ) {}

    public record PlatformLoginStep1Response(
            UUID challengeId,
            String maskedEmail,
            int expiresInSeconds,
            int cooldownSeconds,
            String message
    ) {}

    public record PlatformLoginStep2Request(
            @NotNull UUID challengeId,
            @NotBlank @Size(min = 6, max = 6) String otp
    ) {}
}
