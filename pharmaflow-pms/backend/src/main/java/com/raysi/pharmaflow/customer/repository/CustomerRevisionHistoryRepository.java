package com.raysi.pharmaflow.customer.repository;

import com.raysi.pharmaflow.customer.model.CustomerRevisionHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CustomerRevisionHistoryRepository extends JpaRepository<CustomerRevisionHistory, Long> {

    List<CustomerRevisionHistory> findByTenantIdAndCustomerIdOrderByChangedAtDescIdDesc(UUID tenantId, Long customerId);
}
