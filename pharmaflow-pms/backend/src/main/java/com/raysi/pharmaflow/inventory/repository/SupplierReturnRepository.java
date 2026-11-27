package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.SupplierReturn;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SupplierReturnRepository extends JpaRepository<SupplierReturn, Long> {

    @Query(value = """
            INSERT INTO tenant_return_sequences (tenant_id, purchase_return_val)
            VALUES (:tenantId, 1)
            ON CONFLICT (tenant_id)
            DO UPDATE SET purchase_return_val = tenant_return_sequences.purchase_return_val + 1
            RETURNING purchase_return_val
            """, nativeQuery = true)
    Long nextPurchaseReturnSequenceForTenant(@Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = "items")
    List<SupplierReturn> findTop50ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
