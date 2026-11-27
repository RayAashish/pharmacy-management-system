package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.QuarantineStockLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuarantineStockLogRepository extends JpaRepository<QuarantineStockLog, Long> {

    List<QuarantineStockLog> findTop100ByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<QuarantineStockLog> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);

    Optional<QuarantineStockLog> findByIdAndTenantId(Long id, UUID tenantId);
}
