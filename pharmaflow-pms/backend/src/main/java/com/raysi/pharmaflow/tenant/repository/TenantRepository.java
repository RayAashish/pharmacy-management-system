package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
    Optional<Tenant> findByTenantSlugIgnoreCase(String tenantSlug);
    boolean existsByTenantSlugIgnoreCase(String tenantSlug);
    boolean existsByEmailIgnoreCase(String email);
    List<Tenant> findByTenantSlugNotOrderByCreatedAtDesc(String excludedSlug);
}
