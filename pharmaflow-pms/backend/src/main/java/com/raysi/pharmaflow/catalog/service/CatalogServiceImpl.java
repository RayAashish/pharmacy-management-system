package com.raysi.pharmaflow.catalog.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.MedicineItem;
import com.raysi.pharmaflow.catalog.repository.MedicineItemRepository;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.service.UniversalRevisionService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class CatalogServiceImpl implements CatalogService {

    private static final Pattern DOSE_SUFFIX = Pattern.compile(
            "^(.+?)\\s+(\\d+(?:\\.\\d+)?\\s*(?:mg|mcg|g|gm|ml|iu|%|w/v|w/w))$",
            Pattern.CASE_INSENSITIVE
    );

    private final MedicineItemRepository medicineItemRepository;
    private final UniversalRevisionService revisionService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public CatalogServiceImpl(
            MedicineItemRepository medicineItemRepository,
            UniversalRevisionService revisionService,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper
    ) {
        this.medicineItemRepository = medicineItemRepository;
        this.revisionService = revisionService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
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
        if (genericSalt.isBlank() || "N/A".equalsIgnoreCase(genericSalt.trim())) {
            return List.of();
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        return medicineItemRepository
                .findByTenantIdAndGenericSaltIgnoreCaseAndActiveTrueOrderByBrandNameAsc(tenantId, genericSalt.trim())
                .stream()
                .filter(m -> !m.isSaltNotApplicable())
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogDtos.MedicineItemDto> findEquivalentMedicines(Long itemId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        MedicineItem source = medicineItemRepository.findByIdAndTenantId(itemId, tenantId)
                .orElseThrow(() -> new NotFoundException("Medicine item not found: " + itemId));

        if (source.isSaltNotApplicable() || "N/A".equalsIgnoreCase(source.getGenericSalt().trim())) {
            return List.of();
        }

        CatalogDtos.MedicineItemDto sourceDto = toDto(source);
        Set<String> targetSignature = canonicalSaltSignature(sourceDto);
        if (targetSignature.isEmpty()) {
            return List.of();
        }

        return medicineItemRepository.findByTenantIdAndActiveTrueOrderByBrandNameAsc(tenantId).stream()
                .filter(m -> !Objects.equals(m.getId(), itemId) && !m.isSaltNotApplicable())
                .map(this::toDto)
                .filter(candidate -> canonicalSaltSignature(candidate).equals(targetSignature))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogDtos.SaltComponentDto> listDistinctSalts() {
        UUID tenantId = SecurityUtils.currentTenantId();
        Map<String, CatalogDtos.SaltComponentDto> unique = new LinkedHashMap<>();
        for (MedicineItem item : medicineItemRepository.findByTenantIdAndActiveTrueOrderByBrandNameAsc(tenantId)) {
            if (item.isSaltNotApplicable()) {
                continue;
            }
            for (CatalogDtos.SaltComponentDto sc : deserializeSaltComponents(item.getSaltComponentsJson(), item.getGenericSalt())) {
                String key = (sc.saltName().trim() + "|" + (sc.strength() != null ? sc.strength().trim() : ""))
                        .toLowerCase(Locale.ROOT);
                unique.putIfAbsent(key, sc);
            }
        }
        return unique.values().stream()
                .sorted(Comparator.comparing((CatalogDtos.SaltComponentDto s) -> s.saltName().toLowerCase(Locale.ROOT))
                        .thenComparing(s -> s.strength() != null ? s.strength().toLowerCase(Locale.ROOT) : ""))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public String suggestSku(@Nullable String brandName) {
        return generateUniqueSku(SecurityUtils.currentTenantId(), brandName);
    }

    @Override
    @Transactional(readOnly = true)
    public String generateUniqueSku(UUID tenantId, @Nullable String brandName) {
        String cleaned = brandName != null
                ? brandName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")
                : "";
        String prefix = cleaned.isEmpty()
                ? "MED"
                : cleaned.substring(0, Math.min(4, cleaned.length()));
        for (int i = 1; i < 1000; i++) {
            String candidate = "PF-" + prefix + "-" + String.format("%03d", i);
            if (!medicineItemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, candidate)) {
                return candidate;
            }
        }
        return "PF-" + prefix + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
    }

    @Override
    @Transactional
    public CatalogDtos.MedicineItemDto createMedicine(CatalogDtos.UpsertMedicineRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String sku = (request.sku() != null && !request.sku().isBlank())
                ? request.sku().trim().toUpperCase(Locale.ROOT)
                : generateUniqueSku(tenantId, request.brandName());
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
        MedicineItem saved = medicineItemRepository.saveAndFlush(item);
        CatalogDtos.MedicineItemDto dto = toDto(saved);
        Map<String, Object> snap = medicineSnapshot(saved);
        revisionService.recordRevision(
                tenantId,
                "MEDICINE",
                String.valueOf(Objects.requireNonNull(saved.getId())),
                saved.getBrandName(),
                "CREATED",
                Map.of(),
                snap,
                MEDICINE_FIELD_SPECS,
                "Registered catalog medicine " + saved.getBrandName()
        );
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.MEDICINE_CREATED,
                "MedicineItem",
                String.valueOf(saved.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Created medicine catalog item " + saved.getBrandName() + " (" + saved.getSku() + ")",
                null,
                snap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CATALOG_CREATED"));
        return dto;
    }

    @Override
    @Transactional
    public CatalogDtos.MedicineItemDto updateMedicine(Long id, CatalogDtos.UpsertMedicineRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        MedicineItem item = medicineItemRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Medicine item not found: " + id));

        String sku = (request.sku() != null && !request.sku().isBlank())
                ? request.sku().trim().toUpperCase(Locale.ROOT)
                : item.getSku();
        if (!sku.equalsIgnoreCase(item.getSku()) && medicineItemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, sku)) {
            throw new BusinessRuleException("DUPLICATE_SKU", "Medicine SKU already exists: " + sku);
        }
        String barcode = normalizeBarcode(request.barcode());
        if (barcode != null && !barcode.equalsIgnoreCase(item.getBarcode() != null ? item.getBarcode() : "")
                && medicineItemRepository.existsByTenantIdAndBarcodeIgnoreCase(tenantId, barcode)) {
            throw new BusinessRuleException("DUPLICATE_BARCODE", "Barcode already assigned: " + barcode);
        }

        Map<String, Object> beforeSnap = medicineSnapshot(item);
        applyRequest(item, sku, barcode, request);
        item.setUpdatedAt(Instant.now());
        MedicineItem saved = medicineItemRepository.saveAndFlush(item);
        Map<String, Object> afterSnap = medicineSnapshot(saved);

        revisionService.recordRevision(
                tenantId,
                "MEDICINE",
                String.valueOf(id),
                saved.getBrandName(),
                "UPDATED",
                beforeSnap,
                afterSnap,
                MEDICINE_FIELD_SPECS,
                null
        );
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.MEDICINE_UPDATED,
                "MedicineItem",
                String.valueOf(id),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated medicine catalog item " + saved.getBrandName(),
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "CATALOG_UPDATED"));
        return toDto(saved);
    }

    private static final List<UniversalRevisionService.FieldSpec> MEDICINE_FIELD_SPECS = List.of(
            UniversalRevisionService.FieldSpec.of("brandName", "Brand Name"),
            UniversalRevisionService.FieldSpec.of("genericSalt", "Generic Salt(s)"),
            UniversalRevisionService.FieldSpec.of("manufacturer", "Manufacturer"),
            UniversalRevisionService.FieldSpec.of("sku", "SKU"),
            UniversalRevisionService.FieldSpec.of("barcode", "Barcode"),
            UniversalRevisionService.FieldSpec.of("dosageForm", "Dosage Form"),
            UniversalRevisionService.FieldSpec.of("unitType", "Pack Type"),
            UniversalRevisionService.FieldSpec.of("unitsPerPack", "Units / Pack"),
            UniversalRevisionService.FieldSpec.of("hsnOrCategoryCode", "HSN / Category"),
            UniversalRevisionService.FieldSpec.of("taxRatePercent", "Tax %"),
            UniversalRevisionService.FieldSpec.of("drugSchedule", "Drug Schedule"),
            UniversalRevisionService.FieldSpec.of("reorderLevelBaseUnits", "Reorder Level"),
            UniversalRevisionService.FieldSpec.of("defaultCourseDays", "Default Course Days"),
            UniversalRevisionService.FieldSpec.of("active", "Active Status")
    );

    private static Map<String, Object> medicineSnapshot(MedicineItem m) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("brandName", m.getBrandName());
        snap.put("genericSalt", m.getGenericSalt());
        snap.put("manufacturer", m.getManufacturer());
        snap.put("sku", m.getSku());
        snap.put("barcode", m.getBarcode());
        snap.put("dosageForm", m.getDosageForm().name());
        snap.put("unitType", m.getUnitType().name());
        snap.put("unitsPerPack", m.getUnitsPerPack());
        snap.put("hsnOrCategoryCode", m.getHsnOrCategoryCode());
        snap.put("taxRatePercent", m.getTaxRatePercent());
        snap.put("drugSchedule", m.getDrugSchedule().name());
        snap.put("reorderLevelBaseUnits", m.getReorderLevelBaseUnits());
        snap.put("defaultCourseDays", m.getDefaultCourseDays());
        snap.put("active", m.isActive());
        return snap;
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
        resolveAndApplySalts(item, req);
        item.setManufacturer(req.manufacturer().trim());
        item.setDosageForm(req.dosageForm());
        item.setUnitType(req.unitType());
        item.setUnitsPerPack(req.unitsPerPack());
        item.setHsnOrCategoryCode(req.hsnOrCategoryCode() != null ? req.hsnOrCategoryCode().trim() : "");
        item.setTaxRatePercent(req.taxRatePercent());
        item.setDrugSchedule(req.drugSchedule());
        item.setReorderLevelBaseUnits(req.reorderLevelBaseUnits());
        item.setActive(req.active());
        item.setDefaultCourseDays(req.defaultCourseDays());
    }

    private void resolveAndApplySalts(MedicineItem item, CatalogDtos.UpsertMedicineRequest req) {
        String rawGeneric = req.genericSalt() != null ? req.genericSalt().trim() : "";
        boolean explicitNa = Boolean.TRUE.equals(req.isSaltNotApplicable());
        boolean textNa = "N/A".equalsIgnoreCase(rawGeneric) || "NA".equalsIgnoreCase(rawGeneric);

        List<CatalogDtos.SaltComponentDto> cleanComponents = new ArrayList<>();
        if (req.saltComponents() != null) {
            for (CatalogDtos.SaltComponentDto sc : req.saltComponents()) {
                if (sc.saltName() != null && !sc.saltName().isBlank()) {
                    cleanComponents.add(new CatalogDtos.SaltComponentDto(
                            sc.saltName().trim(),
                            sc.strength() != null ? sc.strength().trim() : ""
                    ));
                }
            }
        }

        if (explicitNa || (cleanComponents.isEmpty() && textNa)) {
            item.setSaltNotApplicable(true);
            item.setSaltComponentsJson("[]");
            item.setGenericSalt("N/A");
            return;
        }

        if (cleanComponents.isEmpty() && !rawGeneric.isEmpty()) {
            cleanComponents.addAll(parseSaltString(rawGeneric));
        }

        if (cleanComponents.isEmpty()) {
            throw new BusinessRuleException(
                    "SALT_REQUIRED",
                    "Specify at least one active generic salt or mark the item as Not Applicable (N/A)."
            );
        }

        String canonical = cleanComponents.stream()
                .map(c -> (c.strength() != null && !c.strength().isBlank())
                        ? c.saltName() + " " + c.strength()
                        : c.saltName())
                .collect(Collectors.joining(" + "));
        if (canonical.length() > 200) {
            canonical = canonical.substring(0, 200);
        }

        item.setSaltNotApplicable(false);
        item.setGenericSalt(canonical);
        item.setSaltComponentsJson(serializeSaltComponents(cleanComponents));
    }

    private static List<CatalogDtos.SaltComponentDto> parseSaltString(String raw) {
        List<CatalogDtos.SaltComponentDto> list = new ArrayList<>();
        for (String token : raw.split("\\+")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher m = DOSE_SUFFIX.matcher(trimmed);
            if (m.matches()) {
                list.add(new CatalogDtos.SaltComponentDto(m.group(1).trim(), m.group(2).trim()));
            } else {
                list.add(new CatalogDtos.SaltComponentDto(trimmed, ""));
            }
        }
        return list;
    }

    public static Set<String> canonicalSaltSignature(CatalogDtos.MedicineItemDto dto) {
        if (dto.isSaltNotApplicable() || "N/A".equalsIgnoreCase(dto.genericSalt().trim())) {
            return Set.of();
        }
        List<CatalogDtos.SaltComponentDto> comps = !dto.saltComponents().isEmpty()
                ? dto.saltComponents()
                : parseSaltString(dto.genericSalt());
        Set<String> sig = new TreeSet<>();
        for (CatalogDtos.SaltComponentDto sc : comps) {
            String combined = ((sc.saltName() != null ? sc.saltName() : "")
                    + " " + (sc.strength() != null ? sc.strength() : ""))
                    .trim()
                    .replaceAll("\\s+", " ")
                    .toLowerCase(Locale.ROOT);
            if (!combined.isEmpty() && !"n/a".equals(combined)) {
                sig.add(combined);
            }
        }
        return sig;
    }

    private String serializeSaltComponents(List<CatalogDtos.SaltComponentDto> components) {
        try {
            return objectMapper.writeValueAsString(components);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<CatalogDtos.SaltComponentDto> deserializeSaltComponents(@Nullable String json, String fallbackGenericSalt) {
        if (json != null && !json.isBlank() && !"[]".equals(json.trim())) {
            try {
                return objectMapper.readValue(json, new TypeReference<List<CatalogDtos.SaltComponentDto>>() {});
            } catch (Exception ignored) {
                // Fall back to canonical genericSalt parsing
            }
        }
        if (fallbackGenericSalt.isBlank() || "N/A".equalsIgnoreCase(fallbackGenericSalt.trim())) {
            return List.of();
        }
        return parseSaltString(fallbackGenericSalt);
    }

    private @Nullable String normalizeBarcode(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private CatalogDtos.MedicineItemDto toDto(MedicineItem m) {
        List<CatalogDtos.SaltComponentDto> comps = m.isSaltNotApplicable()
                ? List.of()
                : deserializeSaltComponents(m.getSaltComponentsJson(), m.getGenericSalt());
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
                m.getUpdatedAt(),
                comps,
                m.isSaltNotApplicable(),
                m.getDefaultCourseDays()
        );
    }
}
