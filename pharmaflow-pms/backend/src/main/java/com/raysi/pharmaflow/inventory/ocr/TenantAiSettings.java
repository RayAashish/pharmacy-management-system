package com.raysi.pharmaflow.inventory.ocr;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_ai_settings")
public class TenantAiSettings {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId = UUID.randomUUID();

    @Column(name = "ai_scanner_enabled", nullable = false)
    private boolean aiScannerEnabled = true;

    @Column(name = "gemini_api_key_encrypted", columnDefinition = "TEXT")
    private @Nullable String geminiApiKeyEncrypted;

    @Column(name = "preferred_vision_model", nullable = false, length = 80)
    private String preferredVisionModel = "gemini-2.5-flash";

    @Column(name = "monthly_scan_count", nullable = false)
    private int monthlyScanCount = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public TenantAiSettings() {}

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public boolean isAiScannerEnabled() { return aiScannerEnabled; }
    public void setAiScannerEnabled(boolean aiScannerEnabled) { this.aiScannerEnabled = aiScannerEnabled; }
    public @Nullable String getGeminiApiKeyEncrypted() { return geminiApiKeyEncrypted; }
    public void setGeminiApiKeyEncrypted(@Nullable String geminiApiKeyEncrypted) { this.geminiApiKeyEncrypted = geminiApiKeyEncrypted; }
    public String getPreferredVisionModel() { return preferredVisionModel; }
    public void setPreferredVisionModel(String preferredVisionModel) { this.preferredVisionModel = preferredVisionModel; }
    public int getMonthlyScanCount() { return monthlyScanCount; }
    public void setMonthlyScanCount(int monthlyScanCount) { this.monthlyScanCount = monthlyScanCount; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
