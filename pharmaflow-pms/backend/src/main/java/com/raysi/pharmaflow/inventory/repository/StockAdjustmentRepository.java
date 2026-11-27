package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.StockAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StockAdjustmentRepository extends JpaRepository<StockAdjustment, Long> {
    List<StockAdjustment> findTop100ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
