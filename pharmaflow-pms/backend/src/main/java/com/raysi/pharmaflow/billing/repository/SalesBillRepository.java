package com.raysi.pharmaflow.billing.repository;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.SalesBill;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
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

    Optional<SalesBill> findByTenantIdAndClientMutationId(UUID tenantId, String clientMutationId);

    boolean existsByTenantIdAndInvoiceNumber(UUID tenantId, String invoiceNumber);

    List<SalesBill> findByTenantIdAndStatusOrderByFinalizedAtAscIdAsc(UUID tenantId, BillStatus status);

    List<SalesBill> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, BillStatus status);

    List<SalesBill> findByTenantIdAndCustomerIdAndStatusOrderByFinalizedAtDesc(
            UUID tenantId,
            Long customerId,
            BillStatus status
    );

    Page<SalesBill> findByTenantIdAndCustomerIdAndStatusOrderByFinalizedAtDescIdDesc(
            UUID tenantId,
            Long customerId,
            BillStatus status,
            Pageable pageable
    );

    long countByTenantIdAndCustomerIdAndStatus(
            UUID tenantId,
            Long customerId,
            BillStatus status
    );

    @Query(
            value = """
                    SELECT b FROM SalesBill b
                    WHERE b.tenantId = :tenantId
                      AND b.customerId = :customerId
                      AND b.status = com.raysi.pharmaflow.billing.model.BillStatus.FINALIZED
                      AND (:q = ''
                           OR LOWER(COALESCE(b.invoiceNumber, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                           OR EXISTS (
                               SELECT 1 FROM SalesBillItem it
                               WHERE it.bill = b
                                 AND (LOWER(COALESCE(it.itemBrandName, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                                      OR LOWER(COALESCE(it.itemGenericSalt, '')) LIKE LOWER(CONCAT('%', :q, '%')))
                           ))
                    ORDER BY COALESCE(b.finalizedAt, b.createdAt) DESC, b.id DESC
                    """,
            countQuery = """
                    SELECT COUNT(b) FROM SalesBill b
                    WHERE b.tenantId = :tenantId
                      AND b.customerId = :customerId
                      AND b.status = com.raysi.pharmaflow.billing.model.BillStatus.FINALIZED
                      AND (:q = ''
                           OR LOWER(COALESCE(b.invoiceNumber, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                           OR EXISTS (
                               SELECT 1 FROM SalesBillItem it
                               WHERE it.bill = b
                                 AND (LOWER(COALESCE(it.itemBrandName, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                                      OR LOWER(COALESCE(it.itemGenericSalt, '')) LIKE LOWER(CONCAT('%', :q, '%')))
                           ))
                    """
    )
    Page<SalesBill> searchCustomerFinalizedBills(
            @Param("tenantId") UUID tenantId,
            @Param("customerId") Long customerId,
            @Param("q") String q,
            Pageable pageable
    );

    @Query("""
            SELECT b FROM SalesBill b
            WHERE b.tenantId = :tenantId
              AND b.status = com.raysi.pharmaflow.billing.model.BillStatus.FINALIZED
              AND (b.terminalId = :terminalId OR LOWER(b.terminalCode) = LOWER(:terminalCode))
              AND COALESCE(b.finalizedAt, b.createdAt) >= :start
              AND COALESCE(b.finalizedAt, b.createdAt) <= :end
            ORDER BY COALESCE(b.finalizedAt, b.createdAt) ASC
            """)
    List<SalesBill> findFinalizedForTerminalBetween(
            @Param("tenantId") UUID tenantId,
            @Param("terminalId") Long terminalId,
            @Param("terminalCode") String terminalCode,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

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
