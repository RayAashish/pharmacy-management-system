package com.raysi.pharmaflow.inventory.ocr;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceScanLogRepository extends JpaRepository<InvoiceScanLog, UUID> {

    Optional<InvoiceScanLog> findByIdAndTenantId(UUID id, UUID tenantId);

    List<InvoiceScanLog> findTop20ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
