package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.SupplierLedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupplierLedgerEntryRepository extends JpaRepository<SupplierLedgerEntry, UUID> {

    List<SupplierLedgerEntry> findByTenantIdAndSupplierIdOrderByCreatedAtDesc(UUID tenantId, Long supplierId);

    Page<SupplierLedgerEntry> findByTenantIdAndSupplierIdOrderByCreatedAtDescIdDesc(
            UUID tenantId,
            Long supplierId,
            Pageable pageable
    );
}
