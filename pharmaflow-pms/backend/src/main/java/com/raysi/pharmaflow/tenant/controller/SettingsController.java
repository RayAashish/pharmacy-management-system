package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.inventory.ocr.InvoiceOcrDtos;
import com.raysi.pharmaflow.inventory.ocr.PurchaseScannerService;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping({"/api/v1/settings", "/api/v1/tenant/settings"})
public class SettingsController {

    private final TenantService tenantService;
    private final PurchaseScannerService purchaseScannerService;

    public SettingsController(
            TenantService tenantService,
            PurchaseScannerService purchaseScannerService
    ) {
        this.tenantService = tenantService;
        this.purchaseScannerService = purchaseScannerService;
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

    @GetMapping("/ai")
    @PreAuthorize("hasRole('ADMIN')")
    public InvoiceOcrDtos.AiScannerSettingsDto getAiSettings() {
        return purchaseScannerService.getAiSettings();
    }

    @PutMapping("/ai")
    @PreAuthorize("hasRole('ADMIN')")
    public InvoiceOcrDtos.AiScannerSettingsDto updateAiSettings(
            @Valid @RequestBody InvoiceOcrDtos.UpdateAiScannerSettingsRequest request
    ) {
        return purchaseScannerService.updateAiSettings(request);
    }

    @PostMapping("/ai/test")
    @PreAuthorize("hasRole('ADMIN')")
    public InvoiceOcrDtos.AiScannerTestResponse testAiSettings(
            @RequestBody(required = false) @Nullable Map<String, String> body
    ) {
        String key = body != null ? body.get("geminiApiKey") : null;
        return purchaseScannerService.testAiSettings(key);
    }
}
