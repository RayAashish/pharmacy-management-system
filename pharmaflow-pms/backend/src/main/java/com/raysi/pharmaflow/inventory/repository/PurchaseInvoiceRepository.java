package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.PurchaseInvoice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PurchaseInvoiceRepository extends JpaRepository<PurchaseInvoice, Long> {

    boolean existsByTenantIdAndSupplierIdAndInvoiceNumberIgnoreCase(UUID tenantId, Long supplierId, String invoiceNumber);

    @EntityGraph(attributePaths = "items")
    List<PurchaseInvoice> findTop50ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
