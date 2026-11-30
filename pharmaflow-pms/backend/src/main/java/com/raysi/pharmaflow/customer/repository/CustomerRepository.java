package com.raysi.pharmaflow.customer.repository;

import com.raysi.pharmaflow.customer.model.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByIdAndTenantId(Long id, UUID tenantId);

    Optional<Customer> findByIdAndTenantIdAndDeletedAtIsNull(Long id, UUID tenantId);

    Optional<Customer> findByTenantIdAndClientMutationId(UUID tenantId, String clientMutationId);

    List<Customer> findByTenantIdOrderByIdAsc(UUID tenantId);

    Optional<Customer> findByTenantIdAndPhoneAndDeletedAtIsNull(UUID tenantId, String phone);

    Optional<Customer> findByTenantIdAndPhoneCountryCodeAndPhoneAndDeletedAtIsNull(
            UUID tenantId,
            String phoneCountryCode,
            String phone
    );

    default Optional<Customer> findByTenantIdAndPhone(UUID tenantId, String phone) {
        return findByTenantIdAndPhoneAndDeletedAtIsNull(tenantId, phone);
    }

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (:q = '' OR LOWER(c.name) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.phone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.chronicNotes) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY c.creditBalance DESC, c.name ASC
            """)
    List<Customer> searchCustomers(@Param("tenantId") UUID tenantId, @Param("q") String q);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NOT NULL
              AND (:q = '' OR LOWER(c.name) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.phone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.chronicNotes) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY c.deletedAt DESC, c.id DESC
            """)
    List<Customer> searchDeletedCustomers(@Param("tenantId") UUID tenantId, @Param("q") String q);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.deletedAt IS NOT NULL
              AND c.purgeAfter IS NOT NULL
              AND c.purgeAfter < :cutoff
            """)
    List<Customer> findExpiredSoftDeleted(@Param("cutoff") Instant cutoff);
}
