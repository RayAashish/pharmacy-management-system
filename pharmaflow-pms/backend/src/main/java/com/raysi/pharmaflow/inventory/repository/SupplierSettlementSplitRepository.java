package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.SupplierSettlementSplit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupplierSettlementSplitRepository extends JpaRepository<SupplierSettlementSplit, UUID> {

    List<SupplierSettlementSplit> findByTenantIdAndSupplierIdOrderByPaidAtDesc(UUID tenantId, Long supplierId);

    List<SupplierSettlementSplit> findByTenantIdAndSettlementGroupIdOrderByPaidAtAsc(UUID tenantId, UUID settlementGroupId);
}
