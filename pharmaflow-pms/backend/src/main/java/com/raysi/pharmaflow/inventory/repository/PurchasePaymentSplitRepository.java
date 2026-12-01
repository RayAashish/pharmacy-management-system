package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.PurchasePaymentSplit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PurchasePaymentSplitRepository extends JpaRepository<PurchasePaymentSplit, UUID> {

    List<PurchasePaymentSplit> findByTenantIdAndPurchaseIdOrderByPaidAtAscIdAsc(UUID tenantId, Long purchaseId);

    List<PurchasePaymentSplit> findByTenantIdAndPurchaseIdInOrderByPaidAtAscIdAsc(UUID tenantId, Collection<Long> purchaseIds);
}
