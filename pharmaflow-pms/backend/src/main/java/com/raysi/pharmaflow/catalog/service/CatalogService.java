package com.raysi.pharmaflow.catalog.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface CatalogService {

    List<CatalogDtos.MedicineItemDto> searchMedicines(
            @Nullable String q,
            @Nullable DosageForm dosageForm,
            @Nullable DrugSchedule schedule,
            boolean includeInactive
    );

    CatalogDtos.MedicineItemDto getMedicine(Long id);

    Optional<CatalogDtos.MedicineItemDto> findByBarcode(String barcode);

    Map<Long, CatalogDtos.MedicineItemDto> getMedicinesByIds(Collection<Long> ids);

    List<CatalogDtos.MedicineItemDto> findActiveByGenericSalt(String genericSalt);

    List<CatalogDtos.MedicineItemDto> findEquivalentMedicines(Long itemId);

    List<CatalogDtos.SaltComponentDto> listDistinctSalts();

    String suggestSku(@Nullable String brandName);

    String generateUniqueSku(UUID tenantId, @Nullable String brandName);

    CatalogDtos.MedicineItemDto createMedicine(CatalogDtos.UpsertMedicineRequest request);

    CatalogDtos.MedicineItemDto updateMedicine(Long id, CatalogDtos.UpsertMedicineRequest request);
}
