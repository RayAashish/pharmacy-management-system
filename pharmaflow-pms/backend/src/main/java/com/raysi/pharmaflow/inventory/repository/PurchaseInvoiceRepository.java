package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.PurchaseInvoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseInvoiceRepository extends JpaRepository<PurchaseInvoice, Long> {

    boolean existsByTenantIdAndSupplierIdAndInvoiceNumberIgnoreCase(UUID tenantId, Long supplierId, String invoiceNumber);

    @EntityGraph(attributePaths = "items")
    List<PurchaseInvoice> findTop50ByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    @EntityGraph(attributePaths = "items")
    Optional<PurchaseInvoice> findByIdAndTenantId(Long id, UUID tenantId);

    @EntityGraph(attributePaths = "items")
    Page<PurchaseInvoice> findByTenantIdAndSupplierIdOrderByInvoiceDateDescIdDesc(
            UUID tenantId,
            Long supplierId,
            Pageable pageable
    );

    @Query("""
            SELECT p FROM PurchaseInvoice p
            WHERE p.tenantId = :tenantId
              AND p.supplierId = :supplierId
              AND p.balancePayable > 0
            ORDER BY CASE WHEN p.dueDate IS NULL THEN 1 ELSE 0 END, p.dueDate ASC, p.invoiceDate ASC, p.id ASC
            """)
    List<PurchaseInvoice> findUnpaidBySupplierOrderByOldestDueFirst(
            @Param("tenantId") UUID tenantId,
            @Param("supplierId") Long supplierId
    );

    @Query("""
            SELECT p.supplierId AS supplierId,
                   COUNT(p.id) AS invoiceCount,
                   COALESCE(SUM(CASE WHEN p.balancePayable > 0 AND p.dueDate IS NOT NULL AND p.dueDate < :today THEN p.balancePayable ELSE 0 END), 0) AS overdueAmount
            FROM PurchaseInvoice p
            WHERE p.tenantId = :tenantId
            GROUP BY p.supplierId
            """)
    List<SupplierInvoiceAggregate> summarizeBySupplier(
            @Param("tenantId") UUID tenantId,
            @Param("today") LocalDate today
    );

    @Query("""
            SELECT COALESCE(SUM(p.balancePayable), 0)
            FROM PurchaseInvoice p
            WHERE p.tenantId = :tenantId
              AND p.balancePayable > 0
              AND p.dueDate IS NOT NULL
              AND p.dueDate <= :cutoffDate
            """)
    BigDecimal sumPayablesDueOnOrBefore(
            @Param("tenantId") UUID tenantId,
            @Param("cutoffDate") LocalDate cutoffDate
    );

    interface SupplierInvoiceAggregate {
        Long getSupplierId();
        long getInvoiceCount();
        BigDecimal getOverdueAmount();
    }
}
