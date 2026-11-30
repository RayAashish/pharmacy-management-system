package com.raysi.pharmaflow.catalog.repository;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.MedicineItem;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MedicineItemRepository extends JpaRepository<MedicineItem, Long> {

    boolean existsByTenantIdAndSkuIgnoreCase(UUID tenantId, String sku);

    boolean existsByTenantIdAndBarcodeIgnoreCase(UUID tenantId, String barcode);

    Optional<MedicineItem> findByTenantIdAndSkuIgnoreCase(UUID tenantId, String sku);

    List<MedicineItem> findByTenantIdOrderByIdAsc(UUID tenantId);

    Optional<MedicineItem> findByIdAndTenantId(Long id, UUID tenantId);

    Optional<MedicineItem> findByTenantIdAndBarcodeIgnoreCase(UUID tenantId, String barcode);

    List<MedicineItem> findByTenantIdAndIdIn(UUID tenantId, Collection<Long> ids);

    List<MedicineItem> findByTenantIdAndGenericSaltIgnoreCaseAndActiveTrueOrderByBrandNameAsc(UUID tenantId, String genericSalt);

    List<MedicineItem> findByTenantIdAndActiveTrueOrderByBrandNameAsc(UUID tenantId);

    @Query("""
            SELECT m FROM MedicineItem m
            WHERE m.tenantId = :tenantId
              AND (:includeInactive = true OR m.active = true)
              AND (:dosageForm IS NULL OR m.dosageForm = :dosageForm)
              AND (:schedule IS NULL OR m.drugSchedule = :schedule)
              AND (:q = '' OR LOWER(m.brandName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(m.genericSalt) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(m.sku) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(COALESCE(m.barcode, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(m.manufacturer) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY m.brandName ASC
            """)
    List<MedicineItem> searchCatalog(
            @Param("tenantId") UUID tenantId,
            @Param("q") String q,
            @Param("dosageForm") @Nullable DosageForm dosageForm,
            @Param("schedule") @Nullable DrugSchedule schedule,
            @Param("includeInactive") boolean includeInactive
    );
}
