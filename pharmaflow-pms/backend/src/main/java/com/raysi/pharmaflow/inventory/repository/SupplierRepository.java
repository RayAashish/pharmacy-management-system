package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.Supplier;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);
    Optional<Supplier> findByIdAndTenantId(Long id, UUID tenantId);
    List<Supplier> findByTenantIdOrderByNameAsc(UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Supplier s WHERE s.id = :id AND s.tenantId = :tenantId")
    Optional<Supplier> findAndLockByIdAndTenantId(@Param("id") Long id, @Param("tenantId") UUID tenantId);
}
