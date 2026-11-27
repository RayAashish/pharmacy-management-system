package com.raysi.pharmaflow.billing.repository;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.SalesBill;

import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SalesBillRepository extends JpaRepository<SalesBill, Long> {

    @Query(value = "SELECT nextval('sales_invoice_seq')", nativeQuery = true)
    Long nextInvoiceSequence();

    List<SalesBill> findByStatusOrderByCreatedAtDesc(BillStatus status);

    @Query("""
            SELECT b FROM SalesBill b
            WHERE b.status <> com.raysi.pharmaflow.billing.model.BillStatus.HELD
              AND (:status IS NULL OR b.status = :status)
              AND (:q = '' OR LOWER(COALESCE(b.invoiceNumber, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.customerName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.customerPhone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.cashierUsername) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.terminalCode) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY COALESCE(b.finalizedAt, b.createdAt) DESC
            """)
    List<SalesBill> searchBills(
            @Param("status") @Nullable BillStatus status,
            @Param("q") String q
    );
}
