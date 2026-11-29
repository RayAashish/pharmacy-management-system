package com.raysi.pharmaflow.inventory.repository;

import com.raysi.pharmaflow.inventory.model.StockBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * Step A of deterministic FEFO locking: acquires PostgreSQL FOR UPDATE row locks in strict
     * ascending item_id -> expiry_date -> id order to eliminate cross-counter deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM StockBatch b
            WHERE b.tenantId = :tenantId
              AND b.itemId IN :itemIds
            ORDER BY b.itemId ASC, b.expiryDate ASC, b.id ASC
            """)
    List<StockBatch> findAndLockByTenantIdAndItemIdsOrderByFefo(
            @Param("tenantId") UUID tenantId,
            @Param("itemIds") Collection<Long> itemIds
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM StockBatch b
            WHERE b.id = :id
              AND b.tenantId = :tenantId
            """)
    Optional<StockBatch> findAndLockByIdAndTenantId(
            @Param("id") Long id,
            @Param("tenantId") UUID tenantId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM StockBatch b
            WHERE b.tenantId = :tenantId
              AND b.id IN :ids
            ORDER BY b.id ASC
            """)
    List<StockBatch> findAndLockByTenantIdAndIdInOrderByIdAsc(
            @Param("tenantId") UUID tenantId,
            @Param("ids") Collection<Long> ids
    );

    /**
     * Step B: atomic guarded SQL stock decrement so negative stock is impossible even without JPA dirty-checking.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE stock_batches
            SET base_units_available = base_units_available - :quantity,
                version = version + 1,
                updated_at = NOW()
            WHERE id = :batchId
              AND tenant_id = :tenantId
              AND base_units_available >= :quantity
            """, nativeQuery = true)
    int decrementAvailableStockAtomic(
            @Param("tenantId") UUID tenantId,
            @Param("batchId") Long batchId,
            @Param("quantity") long quantity
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE stock_batches
            SET base_units_available = base_units_available + :quantity,
                version = version + 1,
                updated_at = NOW()
            WHERE id = :batchId
              AND tenant_id = :tenantId
            """, nativeQuery = true)
    int incrementAvailableStockAtomic(
            @Param("tenantId") UUID tenantId,
            @Param("batchId") Long batchId,
            @Param("quantity") long quantity
    );
}
