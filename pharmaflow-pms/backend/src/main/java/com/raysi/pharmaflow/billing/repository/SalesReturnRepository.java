package com.raysi.pharmaflow.billing.repository;

import com.raysi.pharmaflow.billing.model.SalesReturn;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SalesReturnRepository extends JpaRepository<SalesReturn, Long> {

    @Query(value = """
            INSERT INTO tenant_return_sequences (tenant_id, sales_return_val)
            VALUES (:tenantId, 1)
            ON CONFLICT (tenant_id)
            DO UPDATE SET sales_return_val = tenant_return_sequences.sales_return_val + 1
            RETURNING sales_return_val
            """, nativeQuery = true)
    Long nextSalesReturnSequenceForTenant(@Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = "items")
    Optional<SalesReturn> findByIdAndTenantId(Long id, UUID tenantId);

    @EntityGraph(attributePaths = "items")
    List<SalesReturn> findByTenantIdAndOriginalBillIdOrderByCreatedAtDesc(UUID tenantId, Long originalBillId);

    @EntityGraph(attributePaths = "items")
    @Query("""
            SELECT r FROM SalesReturn r
            WHERE r.tenantId = :tenantId
              AND (:q = '' OR LOWER(r.returnNumber) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(COALESCE(r.originalInvoiceNumber, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(r.customerName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(r.customerPhone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(r.terminalDisplayName) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY r.createdAt DESC
            """)
    List<SalesReturn> searchReturns(@Param("tenantId") UUID tenantId, @Param("q") String q);

    @Query("""
            SELECT COALESCE(SUM(r.netRefundAmount), 0)
            FROM SalesReturn r
            WHERE r.tenantId = :tenantId
              AND r.refundMode = 'CASH'
              AND (r.terminalId = :terminalId OR LOWER(r.terminalCode) = LOWER(:terminalCode))
              AND r.createdAt >= :start
              AND r.createdAt <= :end
            """)
    BigDecimal sumCashRefundsForTerminalBetween(
            @Param("tenantId") UUID tenantId,
            @Param("terminalId") Long terminalId,
            @Param("terminalCode") String terminalCode,
            @Param("start") Instant start,
            @Param("end") Instant end
    );
}
