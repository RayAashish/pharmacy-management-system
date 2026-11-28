package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantLogoService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/tenant/logo")
public class TenantLogoController {

    private final TenantLogoService logoService;

    public TenantLogoController(TenantLogoService logoService) {
        this.logoService = logoService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.StoreSettingsDto uploadLogo(@RequestParam("file") MultipartFile file) {
        return logoService.uploadLogo(file);
    }

    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.StoreSettingsDto resetLogo() {
        return logoService.resetLogo();
    }

    @GetMapping("/{tenantSlug}")
    public ResponseEntity<byte[]> fetchLogo(@PathVariable String tenantSlug) {
        TenantLogoService.LogoPayload payload = logoService.loadLogo(tenantSlug);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(payload.bytes());
    }
}
