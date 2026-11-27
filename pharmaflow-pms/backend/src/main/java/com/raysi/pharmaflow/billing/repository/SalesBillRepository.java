package com.raysi.pharmaflow.billing.repository;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.SalesBill;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SalesBillRepository extends JpaRepository<SalesBill, Long> {

    @Query(value = """
            INSERT INTO tenant_invoice_sequences (tenant_id, last_val)
            VALUES (:tenantId, 1)
            ON CONFLICT (tenant_id)
            DO UPDATE SET last_val = tenant_invoice_sequences.last_val + 1
            RETURNING last_val
            """, nativeQuery = true)
    Long nextInvoiceSequenceForTenant(@Param("tenantId") UUID tenantId);

    Optional<SalesBill> findByIdAndTenantId(Long id, UUID tenantId);

    List<SalesBill> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, BillStatus status);

    @Query("""
            SELECT b FROM SalesBill b
            WHERE b.tenantId = :tenantId
              AND b.status <> com.raysi.pharmaflow.billing.model.BillStatus.HELD
              AND (:status IS NULL OR b.status = :status)
              AND (:q = '' OR LOWER(COALESCE(b.invoiceNumber, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.customerName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.customerPhone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.cashierUsername) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.terminalCode) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY COALESCE(b.finalizedAt, b.createdAt) DESC
            """)
    List<SalesBill> searchBills(
            @Param("tenantId") UUID tenantId,
            @Param("status") @Nullable BillStatus status,
            @Param("q") String q
    );
}
