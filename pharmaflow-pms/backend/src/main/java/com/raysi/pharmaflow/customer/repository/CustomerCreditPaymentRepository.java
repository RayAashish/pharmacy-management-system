package com.raysi.pharmaflow.customer.repository;

import com.raysi.pharmaflow.customer.model.CustomerCreditPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerCreditPaymentRepository extends JpaRepository<CustomerCreditPayment, Long> {

    Optional<CustomerCreditPayment> findByTenantIdAndClientMutationId(UUID tenantId, String clientMutationId);

    List<CustomerCreditPayment> findByTenantIdOrderByCreatedAtAscIdAsc(UUID tenantId);

    List<CustomerCreditPayment> findByTenantIdAndCustomerIdOrderByCreatedAtDesc(UUID tenantId, Long customerId);

    @Query("""
            SELECT COALESCE(SUM(p.amount), 0)
            FROM CustomerCreditPayment p
            WHERE p.tenantId = :tenantId
              AND p.paymentMode = 'CASH'
              AND COALESCE(p.transactionType, 'REPAYMENT') = 'REPAYMENT'
              AND (p.terminalId = :terminalId OR LOWER(p.terminalCode) = LOWER(:terminalCode))
              AND p.createdAt >= :start
              AND p.createdAt <= :end
            """)
    BigDecimal sumCashRepaymentsForTerminalBetween(
            @Param("tenantId") UUID tenantId,
            @Param("terminalId") Long terminalId,
            @Param("terminalCode") String terminalCode,
            @Param("start") Instant start,
            @Param("end") Instant end
    );
}
