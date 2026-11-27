package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.TenantSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantSettingsRepository extends JpaRepository<TenantSettings, UUID> {
}
