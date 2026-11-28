package com.raysi.pharmaflow.inventory.ocr;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantAiSettingsRepository extends JpaRepository<TenantAiSettings, UUID> {
}
