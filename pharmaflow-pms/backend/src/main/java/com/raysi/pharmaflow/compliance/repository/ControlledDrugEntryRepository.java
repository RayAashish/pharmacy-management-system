package com.raysi.pharmaflow.compliance.repository;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.compliance.model.ControlledDrugEntry;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ControlledDrugEntryRepository extends JpaRepository<ControlledDrugEntry, Long> {

    List<ControlledDrugEntry> findByTenantIdAndBillId(UUID tenantId, Long billId);

    @Query("""
            SELECT c FROM ControlledDrugEntry c
            WHERE c.tenantId = :tenantId
              AND (:schedule IS NULL OR c.drugSchedule = :schedule)
              AND (:status = '' OR c.status = :status)
              AND (:q = '' OR LOWER(c.invoiceNumber) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.brandName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.genericSalt) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.patientName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.patientPhone) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.prescriberName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.prescriberRegNo) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(c.batchNumber) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY c.dispensedAt DESC
            """)
    List<ControlledDrugEntry> searchRegister(
            @Param("tenantId") UUID tenantId,
            @Param("q") String q,
            @Param("schedule") @Nullable DrugSchedule schedule,
            @Param("status") String status
    );
}
