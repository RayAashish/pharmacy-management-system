package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);
    Optional<Supplier> findByIdAndTenantId(Long id, UUID tenantId);
    List<Supplier> findByTenantIdOrderByNameAsc(UUID tenantId);
}
