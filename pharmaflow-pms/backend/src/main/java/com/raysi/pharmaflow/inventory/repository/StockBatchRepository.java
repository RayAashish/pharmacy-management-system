package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.StockBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockBatchRepository extends JpaRepository<StockBatch, Long> {

    List<StockBatch> findByTenantIdAndItemIdOrderByExpiryDateAscIdAsc(UUID tenantId, Long itemId);

    List<StockBatch> findByTenantIdAndItemIdInOrderByExpiryDateAscIdAsc(UUID tenantId, Collection<Long> itemIds);

    List<StockBatch> findByTenantIdAndIdIn(UUID tenantId, Collection<Long> ids);

    Optional<StockBatch> findByIdAndTenantId(Long id, UUID tenantId);

    Optional<StockBatch> findByTenantIdAndItemIdAndBatchNumberIgnoreCase(UUID tenantId, Long itemId, String batchNumber);
}
