package com.raysi.pharmaflow.catalog.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.MedicineItem;
import com.raysi.pharmaflow.catalog.repository.MedicineItemRepository;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CatalogServiceImpl implements CatalogService {

    private final MedicineItemRepository medicineItemRepository;

    public CatalogServiceImpl(MedicineItemRepository medicineItemRepository) {
        this.medicineItemRepository = medicineItemRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogDtos.MedicineItemDto> searchMedicines(
            @Nullable String q,
            @Nullable DosageForm dosageForm,
            @Nullable DrugSchedule schedule,
            boolean includeInactive
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        return medicineItemRepository.searchCatalog(tenantId, query, dosageForm, schedule, includeInactive)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogDtos.MedicineItemDto getMedicine(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        return medicineItemRepository.findByIdAndTenantId(id, tenantId)
                .map(this::toDto)
                .orElseThrow(() -> new NotFoundException("Medicine item not found: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogDtos.MedicineItemDto> findByBarcode(String barcode) {
        if (barcode.isBlank()) {
            return Optional.empty();
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        return medicineItemRepository.findByTenantIdAndBarcodeIgnoreCase(tenantId, barcode.trim())
                .map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, CatalogDtos.MedicineItemDto> getMedicinesByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        return medicineItemRepository.findByTenantIdAndIdIn(tenantId, ids).stream()
                .map(this::toDto)
                .collect(Collectors.toMap(CatalogDtos.MedicineItemDto::id, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogDtos.MedicineItemDto> findActiveByGenericSalt(String genericSalt) {
        if (genericSalt.isBlank()) {
            return List.of();
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        return medicineItemRepository
                .findByTenantIdAndGenericSaltIgnoreCaseAndActiveTrueOrderByBrandNameAsc(tenantId, genericSalt.trim())
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional
    public CatalogDtos.MedicineItemDto createMedicine(CatalogDtos.UpsertMedicineRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String sku = request.sku().trim().toUpperCase();
        if (medicineItemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, sku)) {
            throw new BusinessRuleException("DUPLICATE_SKU", "Medicine SKU already exists: " + sku);
        }
        String barcode = normalizeBarcode(request.barcode());
        if (barcode != null && medicineItemRepository.existsByTenantIdAndBarcodeIgnoreCase(tenantId, barcode)) {
            throw new BusinessRuleException("DUPLICATE_BARCODE", "Barcode already assigned: " + barcode);
        }

        MedicineItem item = new MedicineItem();
        item.setTenantId(tenantId);
        applyRequest(item, sku, barcode, request);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        return toDto(medicineItemRepository.save(item));
    }

    @Override
    @Transactional
    public CatalogDtos.MedicineItemDto updateMedicine(Long id, CatalogDtos.UpsertMedicineRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        MedicineItem item = medicineItemRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Medicine item not found: " + id));

        String sku = request.sku().trim().toUpperCase();
        if (!sku.equalsIgnoreCase(item.getSku()) && medicineItemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, sku)) {
            throw new BusinessRuleException("DUPLICATE_SKU", "Medicine SKU already exists: " + sku);
        }
        String barcode = normalizeBarcode(request.barcode());
        if (barcode != null && !barcode.equalsIgnoreCase(item.getBarcode() != null ? item.getBarcode() : "")
                && medicineItemRepository.existsByTenantIdAndBarcodeIgnoreCase(tenantId, barcode)) {
            throw new BusinessRuleException("DUPLICATE_BARCODE", "Barcode already assigned: " + barcode);
        }

        applyRequest(item, sku, barcode, request);
        item.setUpdatedAt(Instant.now());
        return toDto(medicineItemRepository.save(item));
    }

    private void applyRequest(
            MedicineItem item,
            String sku,
            @Nullable String barcode,
            CatalogDtos.UpsertMedicineRequest req
    ) {
        item.setSku(sku);
        item.setBarcode(barcode);
        item.setBrandName(req.brandName().trim());
        item.setGenericSalt(req.genericSalt().trim());
        item.setManufacturer(req.manufacturer().trim());
        item.setDosageForm(req.dosageForm());
        item.setUnitType(req.unitType());
        item.setUnitsPerPack(req.unitsPerPack());
        item.setHsnOrCategoryCode(req.hsnOrCategoryCode() != null ? req.hsnOrCategoryCode().trim() : "");
        item.setTaxRatePercent(req.taxRatePercent());
        item.setDrugSchedule(req.drugSchedule());
        item.setReorderLevelBaseUnits(req.reorderLevelBaseUnits());
        item.setActive(req.active());
    }

    private @Nullable String normalizeBarcode(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private CatalogDtos.MedicineItemDto toDto(MedicineItem m) {
        return new CatalogDtos.MedicineItemDto(
                m.getId() != null ? m.getId() : 0L,
                m.getSku(),
                m.getBarcode(),
                m.getBrandName(),
                m.getGenericSalt(),
                m.getManufacturer(),
                m.getDosageForm(),
                m.getUnitType(),
                m.getUnitsPerPack(),
                m.getHsnOrCategoryCode(),
                m.getTaxRatePercent(),
                m.getDrugSchedule(),
                m.getReorderLevelBaseUnits(),
                m.isActive(),
                m.getUpdatedAt()
        );
    }
}
