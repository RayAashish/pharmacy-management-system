package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.ExchangeRateService;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/fx")
public class FxController {

    private final ExchangeRateService exchangeRateService;
    private final TenantService tenantService;

    public FxController(ExchangeRateService exchangeRateService, TenantService tenantService) {
        this.exchangeRateService = exchangeRateService;
        this.tenantService = tenantService;
    }

    @GetMapping("/live-rate")
    public TenantDtos.LiveFxRateResponse getLiveRate(
            @RequestParam(defaultValue = "INR") String from,
            @RequestParam(defaultValue = "NPR") String to
    ) {
        return exchangeRateService.fetchLiveRate(from, to);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.StoreSettingsDto updateFxSettings(
            @Valid @RequestBody TenantDtos.UpdateExchangeRateRequest request
    ) {
        return tenantService.updateExchangeRateSettings(request);
    }
}
