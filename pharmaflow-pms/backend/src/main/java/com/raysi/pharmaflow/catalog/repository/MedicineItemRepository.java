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

public interface MedicineItemRepository extends JpaRepository<MedicineItem, Long> {

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsByBarcodeIgnoreCase(String barcode);

    Optional<MedicineItem> findByBarcodeIgnoreCase(String barcode);

    List<MedicineItem> findByIdIn(Collection<Long> ids);

    @Query("""
            SELECT m FROM MedicineItem m
            WHERE (:includeInactive = true OR m.active = true)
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
            @Param("q") String q,
            @Param("dosageForm") @Nullable DosageForm dosageForm,
            @Param("schedule") @Nullable DrugSchedule schedule,
            @Param("includeInactive") boolean includeInactive
    );
}
