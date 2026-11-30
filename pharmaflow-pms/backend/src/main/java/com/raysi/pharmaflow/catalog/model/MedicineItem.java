package com.raysi.pharmaflow.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "catalog_items")
public class MedicineItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "sku", nullable = false, unique = true, length = 40)
    private String sku = "";

    @Column(name = "barcode", unique = true, length = 64)
    private @Nullable String barcode;

    @Column(name = "brand_name", nullable = false, length = 160)
    private String brandName = "";

    @Column(name = "generic_salt", nullable = false, length = 200)
    private String genericSalt = "";

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "salt_components", nullable = false, columnDefinition = "jsonb")
    private String saltComponentsJson = "[]";

    @Column(name = "is_salt_not_applicable", nullable = false)
    private boolean saltNotApplicable = false;

    @Column(name = "default_course_days")
    private @Nullable Integer defaultCourseDays;

    @Column(name = "manufacturer", nullable = false, length = 140)
    private String manufacturer = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "dosage_form", nullable = false, length = 24)
    private DosageForm dosageForm = DosageForm.TABLET;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false, length = 24)
    private UnitType unitType = UnitType.STRIP;

    @Column(name = "units_per_pack", nullable = false)
    private int unitsPerPack = 10;

    @Column(name = "hsn_or_category_code", nullable = false, length = 40)
    private String hsnOrCategoryCode = "";

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "drug_schedule", nullable = false, length = 32)
    private DrugSchedule drugSchedule = DrugSchedule.GENERAL;

    @Column(name = "reorder_level_base_units", nullable = false)
    private int reorderLevelBaseUnits = 20;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public MedicineItem() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public @Nullable String getBarcode() { return barcode; }
    public void setBarcode(@Nullable String barcode) { this.barcode = barcode; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getGenericSalt() { return genericSalt; }
    public void setGenericSalt(String genericSalt) { this.genericSalt = genericSalt; }
    public String getSaltComponentsJson() { return saltComponentsJson; }
    public void setSaltComponentsJson(String saltComponentsJson) { this.saltComponentsJson = saltComponentsJson; }
    public boolean isSaltNotApplicable() { return saltNotApplicable; }
    public void setSaltNotApplicable(boolean saltNotApplicable) { this.saltNotApplicable = saltNotApplicable; }
    public @Nullable Integer getDefaultCourseDays() { return defaultCourseDays; }
    public void setDefaultCourseDays(@Nullable Integer defaultCourseDays) { this.defaultCourseDays = defaultCourseDays; }
    public String getManufacturer() { return manufacturer; }
    public void setManufacturer(String manufacturer) { this.manufacturer = manufacturer; }
    public DosageForm getDosageForm() { return dosageForm; }
    public void setDosageForm(DosageForm dosageForm) { this.dosageForm = dosageForm; }
    public UnitType getUnitType() { return unitType; }
    public void setUnitType(UnitType unitType) { this.unitType = unitType; }
    public int getUnitsPerPack() { return unitsPerPack; }
    public void setUnitsPerPack(int unitsPerPack) { this.unitsPerPack = unitsPerPack; }
    public String getHsnOrCategoryCode() { return hsnOrCategoryCode; }
    public void setHsnOrCategoryCode(String hsnOrCategoryCode) { this.hsnOrCategoryCode = hsnOrCategoryCode; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public DrugSchedule getDrugSchedule() { return drugSchedule; }
    public void setDrugSchedule(DrugSchedule drugSchedule) { this.drugSchedule = drugSchedule; }
    public int getReorderLevelBaseUnits() { return reorderLevelBaseUnits; }
    public void setReorderLevelBaseUnits(int reorderLevelBaseUnits) { this.reorderLevelBaseUnits = reorderLevelBaseUnits; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
