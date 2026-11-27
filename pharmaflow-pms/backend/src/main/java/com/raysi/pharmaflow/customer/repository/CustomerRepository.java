package com.raysi.pharmaflow.customer.repository;

import com.raysi.pharmaflow.customer.model.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByIdAndTenantId(Long id, UUID tenantId);

    Optional<Customer> findByTenantIdAndPhone(UUID tenantId, String phone);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND (:q = '' OR LOWER(c.name) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.phone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.chronicNotes) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY c.creditBalance DESC, c.name ASC
            """)
    List<Customer> searchCustomers(@Param("tenantId") UUID tenantId, @Param("q") String q);
}
