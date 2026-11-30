package com.raysi.pharmaflow.billing.model;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "sales_bill_items")
public class SalesBillItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bill_id", nullable = false)
    private @Nullable SalesBill bill;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "batch_id")
    private @Nullable Long batchId;

    @Column(name = "requested_batch_id")
    private @Nullable Long requestedBatchId;

    @Column(name = "item_brand_name", nullable = false, length = 160)
    private String itemBrandName = "";

    @Column(name = "item_generic_salt", nullable = false, length = 200)
    private String itemGenericSalt = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "dosage_form", nullable = false, length = 24)
    private DosageForm dosageForm = DosageForm.TABLET;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false, length = 24)
    private UnitType unitType = UnitType.STRIP;

    @Enumerated(EnumType.STRING)
    @Column(name = "drug_schedule", nullable = false, length = 32)
    private DrugSchedule drugSchedule = DrugSchedule.GENERAL;

    @Column(name = "batch_number", length = 64)
    private @Nullable String batchNumber;

    @Column(name = "expiry_date")
    private @Nullable LocalDate expiryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "sell_unit_mode", nullable = false, length = 16)
    private SellUnitMode sellUnitMode = SellUnitMode.PACK;

    @Column(name = "quantity", nullable = false)
    private int quantity = 1;

    @Column(name = "units_per_pack", nullable = false)
    private int unitsPerPack = 1;

    @Column(name = "base_units_deducted", nullable = false)
    private long baseUnitsDeducted;

    @Column(name = "returned_base_units", nullable = false)
    private long returnedBaseUnits;

    @Column(name = "unit_mrp_per_pack", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitMrpPerPack = BigDecimal.ZERO;

    @Column(name = "line_gross_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineGrossAmount = BigDecimal.ZERO;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "taxable_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxableAmount = BigDecimal.ZERO;

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "course_days")
    private @Nullable Integer courseDays;

    @Column(name = "expected_refill_date")
    private @Nullable LocalDate expectedRefillDate;

    @Column(name = "last_reminded_at")
    private @Nullable Instant lastRemindedAt;

    public SalesBillItem() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable SalesBill getBill() { return bill; }
    public void setBill(@Nullable SalesBill bill) { this.bill = bill; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public @Nullable Long getBatchId() { return batchId; }
    public void setBatchId(@Nullable Long batchId) { this.batchId = batchId; }
    public @Nullable Long getRequestedBatchId() { return requestedBatchId; }
    public void setRequestedBatchId(@Nullable Long requestedBatchId) { this.requestedBatchId = requestedBatchId; }
    public String getItemBrandName() { return itemBrandName; }
    public void setItemBrandName(String itemBrandName) { this.itemBrandName = itemBrandName; }
    public String getItemGenericSalt() { return itemGenericSalt; }
    public void setItemGenericSalt(String itemGenericSalt) { this.itemGenericSalt = itemGenericSalt; }
    public DosageForm getDosageForm() { return dosageForm; }
    public void setDosageForm(DosageForm dosageForm) { this.dosageForm = dosageForm; }
    public UnitType getUnitType() { return unitType; }
    public void setUnitType(UnitType unitType) { this.unitType = unitType; }
    public DrugSchedule getDrugSchedule() { return drugSchedule; }
    public void setDrugSchedule(DrugSchedule drugSchedule) { this.drugSchedule = drugSchedule; }
    public @Nullable String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(@Nullable String batchNumber) { this.batchNumber = batchNumber; }
    public @Nullable LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(@Nullable LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public SellUnitMode getSellUnitMode() { return sellUnitMode; }
    public void setSellUnitMode(SellUnitMode sellUnitMode) { this.sellUnitMode = sellUnitMode; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public int getUnitsPerPack() { return unitsPerPack; }
    public void setUnitsPerPack(int unitsPerPack) { this.unitsPerPack = unitsPerPack; }
    public long getBaseUnitsDeducted() { return baseUnitsDeducted; }
    public void setBaseUnitsDeducted(long baseUnitsDeducted) { this.baseUnitsDeducted = baseUnitsDeducted; }
    public long getReturnedBaseUnits() { return returnedBaseUnits; }
    public void setReturnedBaseUnits(long returnedBaseUnits) { this.returnedBaseUnits = returnedBaseUnits; }
    public BigDecimal getUnitMrpPerPack() { return unitMrpPerPack; }
    public void setUnitMrpPerPack(BigDecimal unitMrpPerPack) { this.unitMrpPerPack = unitMrpPerPack; }
    public BigDecimal getLineGrossAmount() { return lineGrossAmount; }
    public void setLineGrossAmount(BigDecimal lineGrossAmount) { this.lineGrossAmount = lineGrossAmount; }
    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal discountPercent) { this.discountPercent = discountPercent; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public BigDecimal getTaxableAmount() { return taxableAmount; }
    public void setTaxableAmount(BigDecimal taxableAmount) { this.taxableAmount = taxableAmount; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public void setLineTotal(BigDecimal lineTotal) { this.lineTotal = lineTotal; }
    public @Nullable Integer getCourseDays() { return courseDays; }
    public void setCourseDays(@Nullable Integer courseDays) { this.courseDays = courseDays; }
    public @Nullable LocalDate getExpectedRefillDate() { return expectedRefillDate; }
    public void setExpectedRefillDate(@Nullable LocalDate expectedRefillDate) { this.expectedRefillDate = expectedRefillDate; }
    public @Nullable Instant getLastRemindedAt() { return lastRemindedAt; }
    public void setLastRemindedAt(@Nullable Instant lastRemindedAt) { this.lastRemindedAt = lastRemindedAt; }
}
