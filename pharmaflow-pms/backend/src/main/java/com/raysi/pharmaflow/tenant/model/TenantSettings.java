package com.raysi.pharmaflow.tenant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_settings")
public class TenantSettings {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId = UUID.randomUUID();

    @Column(name = "store_name", nullable = false, length = 160)
    private String storeName = "";

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName = "";

    @Column(name = "tagline", nullable = false, length = 200)
    private String tagline = "";

    @Column(name = "logo_url", nullable = false, length = 500)
    private String logoUrl = "/logo.svg";

    @Column(name = "license_number", nullable = false, length = 100)
    private String licenseNumber = "";

    @Column(name = "tax_registration_no", nullable = false, length = 100)
    private String taxRegistrationNo = "";

    @Column(name = "address", nullable = false, length = 300)
    private String address = "";

    @Column(name = "phone", nullable = false, length = 60)
    private String phone = "";

    @Column(name = "email", nullable = false, length = 120)
    private String email = "";

    @Column(name = "receipt_footer", nullable = false, length = 400)
    private String receiptFooter = "";

    @Column(name = "receipt_paper_size", nullable = false, length = 16)
    private PaperSize receiptPaperSize = PaperSize.MM_80;

    @Enumerated(EnumType.STRING)
    @Column(name = "calendar_mode", nullable = false, length = 16)
    private CalendarMode calendarMode = CalendarMode.AD_ONLY;

    @Column(name = "fiscal_year_code", nullable = false, length = 24)
    private String fiscalYearCode = "2026-27";

    @Column(name = "currency_symbol", nullable = false, length = 12)
    private String currencySymbol = "Rs";

    @Column(name = "auto_refill_reminders_enabled", nullable = false)
    private boolean autoRefillRemindersEnabled = false;

    @Column(name = "base_currency", nullable = false, length = 8)
    private String baseCurrency = "NPR";

    @Column(name = "secondary_currency_enabled", nullable = false)
    private boolean secondaryCurrencyEnabled = true;

    @Column(name = "secondary_currency_code", nullable = false, length = 8)
    private String secondaryCurrencyCode = "INR";

    @Column(name = "fx_rate_mode", nullable = false, length = 24)
    private String fxRateMode = "PEGGED_OFFICIAL";

    @Column(name = "official_pegged_rate", nullable = false, precision = 10, scale = 4)
    private BigDecimal officialPeggedRate = new BigDecimal("1.6000");

    @Column(name = "custom_fx_rate", nullable = false, precision = 10, scale = 4)
    private BigDecimal customFxRate = new BigDecimal("1.6000");

    @Column(name = "allow_cashier_fx_override", nullable = false)
    private boolean allowCashierFxOverride = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public TenantSettings() {}

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public String getLegalName() { return legalName; }
    public void setLegalName(String legalName) { this.legalName = legalName; }
    public String getTagline() { return tagline; }
    public void setTagline(String tagline) { this.tagline = tagline; }
    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }
    public String getLicenseNumber() { return licenseNumber; }
    public void setLicenseNumber(String licenseNumber) { this.licenseNumber = licenseNumber; }
    public String getTaxRegistrationNo() { return taxRegistrationNo; }
    public void setTaxRegistrationNo(String taxRegistrationNo) { this.taxRegistrationNo = taxRegistrationNo; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getReceiptFooter() { return receiptFooter; }
    public void setReceiptFooter(String receiptFooter) { this.receiptFooter = receiptFooter; }
    public PaperSize getReceiptPaperSize() { return receiptPaperSize; }
    public void setReceiptPaperSize(PaperSize receiptPaperSize) { this.receiptPaperSize = receiptPaperSize; }
    public CalendarMode getCalendarMode() { return calendarMode; }
    public void setCalendarMode(CalendarMode calendarMode) { this.calendarMode = calendarMode; }
    public String getFiscalYearCode() { return fiscalYearCode; }
    public void setFiscalYearCode(String fiscalYearCode) { this.fiscalYearCode = fiscalYearCode; }
    public String getCurrencySymbol() { return currencySymbol; }
    public void setCurrencySymbol(String currencySymbol) { this.currencySymbol = currencySymbol; }
    public boolean isAutoRefillRemindersEnabled() { return autoRefillRemindersEnabled; }
    public void setAutoRefillRemindersEnabled(boolean autoRefillRemindersEnabled) { this.autoRefillRemindersEnabled = autoRefillRemindersEnabled; }
    public String getBaseCurrency() { return baseCurrency; }
    public void setBaseCurrency(String baseCurrency) { this.baseCurrency = baseCurrency; }
    public boolean isSecondaryCurrencyEnabled() { return secondaryCurrencyEnabled; }
    public void setSecondaryCurrencyEnabled(boolean secondaryCurrencyEnabled) { this.secondaryCurrencyEnabled = secondaryCurrencyEnabled; }
    public String getSecondaryCurrencyCode() { return secondaryCurrencyCode; }
    public void setSecondaryCurrencyCode(String secondaryCurrencyCode) { this.secondaryCurrencyCode = secondaryCurrencyCode; }
    public String getFxRateMode() { return fxRateMode; }
    public void setFxRateMode(String fxRateMode) { this.fxRateMode = fxRateMode; }
    public BigDecimal getOfficialPeggedRate() { return officialPeggedRate; }
    public void setOfficialPeggedRate(BigDecimal officialPeggedRate) { this.officialPeggedRate = officialPeggedRate; }
    public BigDecimal getCustomFxRate() { return customFxRate; }
    public void setCustomFxRate(BigDecimal customFxRate) { this.customFxRate = customFxRate; }
    public boolean isAllowCashierFxOverride() { return allowCashierFxOverride; }
    public void setAllowCashierFxOverride(boolean allowCashierFxOverride) { this.allowCashierFxOverride = allowCashierFxOverride; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
