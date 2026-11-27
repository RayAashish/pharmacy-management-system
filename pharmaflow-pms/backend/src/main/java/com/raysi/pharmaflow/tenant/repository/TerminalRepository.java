package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.Terminal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TerminalRepository extends JpaRepository<Terminal, Long> {
    Optional<Terminal> findByTenantIdAndCodeIgnoreCase(UUID tenantId, String code);
    Optional<Terminal> findByIdAndTenantId(Long id, UUID tenantId);
    boolean existsByTenantIdAndCodeIgnoreCase(UUID tenantId, String code);
    List<Terminal> findByTenantIdOrderByIdAsc(UUID tenantId);
    List<Terminal> findByTenantIdAndActiveTrueOrderByIdAsc(UUID tenantId);
    long countByTenantIdAndActiveTrue(UUID tenantId);
}
