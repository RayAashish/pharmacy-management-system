package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/terminals")
public class TerminalController {

    private final TenantService tenantService;

    public TerminalController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/public")
    public List<TenantDtos.TerminalDto> publicTerminals(
            @RequestParam(required = false) @Nullable String tenantSlug
    ) {
        return tenantService.listPublicTerminals(tenantSlug);
    }

    @GetMapping
    public List<TenantDtos.TerminalDto> listTerminals(
            @RequestParam(required = false, defaultValue = "false") boolean activeOnly
    ) {
        return tenantService.listTerminals(activeOnly);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.TerminalDto createTerminal(@Valid @RequestBody TenantDtos.CreateTerminalRequest request) {
        return tenantService.createTerminal(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.TerminalDto updateTerminal(
            @PathVariable Long id,
            @Valid @RequestBody TenantDtos.UpdateTerminalRequest request
    ) {
        return tenantService.updateTerminal(id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.TerminalDto updateTerminalStatus(
            @PathVariable Long id,
            @Valid @RequestBody TenantDtos.UpdateTerminalStatusRequest request
    ) {
        return tenantService.updateTerminalStatus(id, request.active());
    }

    @PatchMapping("/{id}/toggle")
    @PreAuthorize("hasRole('ADMIN')")
    public TenantDtos.TerminalDto toggleTerminal(@PathVariable Long id) {
        return tenantService.toggleTerminal(id);
    }

    @PostMapping("/{code}/heartbeat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void heartbeat(@PathVariable String code) {
        tenantService.touchTerminalHeartbeat(code);
    }
}
