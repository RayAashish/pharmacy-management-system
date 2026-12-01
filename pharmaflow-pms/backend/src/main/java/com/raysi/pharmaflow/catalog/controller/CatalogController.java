package com.raysi.pharmaflow.catalog.controller;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/catalog")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping
    public List<CatalogDtos.MedicineItemDto> search(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable DosageForm dosageForm,
            @RequestParam(required = false) @Nullable DrugSchedule schedule,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return catalogService.searchMedicines(q, dosageForm, schedule, includeInactive);
    }

    @GetMapping("/salts")
    public List<CatalogDtos.SaltComponentDto> listDistinctSalts() {
        return catalogService.listDistinctSalts();
    }

    @GetMapping("/suggest-sku")
    public Map<String, String> suggestSku(@RequestParam(required = false) @Nullable String brandName) {
        return Map.of("sku", catalogService.suggestSku(brandName));
    }

    @GetMapping("/{id}")
    public CatalogDtos.MedicineItemDto get(@PathVariable Long id) {
        return catalogService.getMedicine(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public CatalogDtos.MedicineItemDto create(@Valid @RequestBody CatalogDtos.UpsertMedicineRequest request) {
        return catalogService.createMedicine(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public CatalogDtos.MedicineItemDto update(
            @PathVariable Long id,
            @Valid @RequestBody CatalogDtos.UpsertMedicineRequest request
    ) {
        return catalogService.updateMedicine(id, request);
    }
}
