package com.raysi.pharmaflow.billing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "sales_return_items")
public class SalesReturnItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_return_id", nullable = false)
    private @Nullable SalesReturn salesReturn;

    @Column(name = "original_bill_item_id")
    private @Nullable Long originalBillItemId;

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "batch_id", nullable = false)
    private Long batchId = 0L;

    @Column(name = "brand_name", nullable = false, length = 160)
    private String brandName = "";

    @Column(name = "generic_salt", nullable = false, length = 200)
    private String genericSalt = "";

    @Column(name = "batch_number", nullable = false, length = 64)
    private String batchNumber = "";

    @Column(name = "expiry_date")
    private @Nullable LocalDate expiryDate;

    @Column(name = "units_per_pack", nullable = false)
    private int unitsPerPack = 1;

    @Column(name = "returned_base_units", nullable = false)
    private long returnedBaseUnits;

    @Column(name = "unit_price_at_sale", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPriceAtSale = BigDecimal.ZERO;

    @Column(name = "discount_reversed", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountReversed = BigDecimal.ZERO;

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Column(name = "tax_refund", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxRefund = BigDecimal.ZERO;

    @Column(name = "line_refund_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineRefundAmount = BigDecimal.ZERO;

    @Column(name = "stock_disposition", nullable = false, length = 30)
    private String stockDisposition = "RESELLABLE_TO_BATCH";

    public SalesReturnItem() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable SalesReturn getSalesReturn() { return salesReturn; }
    public void setSalesReturn(@Nullable SalesReturn salesReturn) { this.salesReturn = salesReturn; }
    public @Nullable Long getOriginalBillItemId() { return originalBillItemId; }
    public void setOriginalBillItemId(@Nullable Long originalBillItemId) { this.originalBillItemId = originalBillItemId; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getGenericSalt() { return genericSalt; }
    public void setGenericSalt(String genericSalt) { this.genericSalt = genericSalt; }
    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
    public @Nullable LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(@Nullable LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public int getUnitsPerPack() { return unitsPerPack; }
    public void setUnitsPerPack(int unitsPerPack) { this.unitsPerPack = unitsPerPack; }
    public long getReturnedBaseUnits() { return returnedBaseUnits; }
    public void setReturnedBaseUnits(long returnedBaseUnits) { this.returnedBaseUnits = returnedBaseUnits; }
    public BigDecimal getUnitPriceAtSale() { return unitPriceAtSale; }
    public void setUnitPriceAtSale(BigDecimal unitPriceAtSale) { this.unitPriceAtSale = unitPriceAtSale; }
    public BigDecimal getDiscountReversed() { return discountReversed; }
    public void setDiscountReversed(BigDecimal discountReversed) { this.discountReversed = discountReversed; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public BigDecimal getTaxRefund() { return taxRefund; }
    public void setTaxRefund(BigDecimal taxRefund) { this.taxRefund = taxRefund; }
    public BigDecimal getLineRefundAmount() { return lineRefundAmount; }
    public void setLineRefundAmount(BigDecimal lineRefundAmount) { this.lineRefundAmount = lineRefundAmount; }
    public String getStockDisposition() { return stockDisposition; }
    public void setStockDisposition(String stockDisposition) { this.stockDisposition = stockDisposition; }
}
