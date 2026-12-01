package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public")
public class PublicWorkspaceBrandingController {

    private final TenantService tenantService;

    public PublicWorkspaceBrandingController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/workspace-branding/{slug}")
    public TenantDtos.WorkspaceBrandingDto workspaceBranding(@PathVariable String slug) {
        return tenantService.getPublicWorkspaceBranding(slug);
    }
}
