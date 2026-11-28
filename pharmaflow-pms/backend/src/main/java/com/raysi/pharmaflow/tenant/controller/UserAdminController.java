package com.raysi.pharmaflow.tenant.controller;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

    private final TenantService tenantService;

    public UserAdminController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping
    public List<TenantDtos.UserAccountDto> listUsers() {
        return tenantService.listUsers();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TenantDtos.UserAccountDto createUser(@Valid @RequestBody TenantDtos.CreateUserRequest request) {
        return tenantService.createUser(request);
    }

    @PutMapping("/{id}")
    public TenantDtos.UserAccountDto updateUser(
            @PathVariable Long id,
            @Valid @RequestBody TenantDtos.UpdateUserRequest request
    ) {
        return tenantService.updateUser(id, request);
    }

    @PostMapping("/{id}/reset-credentials")
    public TenantDtos.UserAccountDto resetCredentials(
            @PathVariable Long id,
            @Valid @RequestBody TenantDtos.ResetStaffCredentialsRequest request
    ) {
        return tenantService.resetStaffCredentials(id, request);
    }
}
