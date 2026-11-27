package com.raysi.pharmaflow.billing.repository;

import com.raysi.pharmaflow.billing.model.CounterShift;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CounterShiftRepository extends JpaRepository<CounterShift, Long> {

    @Query(value = """
            INSERT INTO tenant_return_sequences (tenant_id, shift_val)
            VALUES (:tenantId, 1)
            ON CONFLICT (tenant_id)
            DO UPDATE SET shift_val = tenant_return_sequences.shift_val + 1
            RETURNING shift_val
            """, nativeQuery = true)
    Long nextShiftSequenceForTenant(@Param("tenantId") UUID tenantId);

    Optional<CounterShift> findFirstByTenantIdAndTerminalIdAndStatus(UUID tenantId, Long terminalId, String status);

    Optional<CounterShift> findByIdAndTenantId(Long id, UUID tenantId);

    List<CounterShift> findTop50ByTenantIdOrderByOpenedAtDesc(UUID tenantId);
}
