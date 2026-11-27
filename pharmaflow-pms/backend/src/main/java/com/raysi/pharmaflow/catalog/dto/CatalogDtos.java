package com.raysi.pharmaflow.catalog.dto;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.UnitType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;

public final class CatalogDtos {

    private CatalogDtos() {}

    public record MedicineItemDto(
            Long id,
            String sku,
            @Nullable String barcode,
            String brandName,
            String genericSalt,
            String manufacturer,
            DosageForm dosageForm,
            UnitType unitType,
            int unitsPerPack,
            String hsnOrCategoryCode,
            BigDecimal taxRatePercent,
            DrugSchedule drugSchedule,
            int reorderLevelBaseUnits,
            boolean active,
            Instant updatedAt
    ) {}

    public record UpsertMedicineRequest(
            @NotBlank @Size(max = 40) String sku,
            @Nullable @Size(max = 64) String barcode,
            @NotBlank @Size(max = 160) String brandName,
            @NotBlank @Size(max = 200) String genericSalt,
            @NotBlank @Size(max = 140) String manufacturer,
            @NotNull DosageForm dosageForm,
            @NotNull UnitType unitType,
            @Min(1) int unitsPerPack,
            @Size(max = 40) String hsnOrCategoryCode,
            @NotNull @DecimalMin("0.00") BigDecimal taxRatePercent,
            @NotNull DrugSchedule drugSchedule,
            @Min(0) int reorderLevelBaseUnits,
            boolean active
    ) {}
}
