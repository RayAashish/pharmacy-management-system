package com.raysi.pharmaflow.insights.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class InsightsDtos {

    private InsightsDtos() {}

    public record PaymentBreakdownRowDto(
            String paymentMode,
            String label,
            BigDecimal grossSalesAmount,
            BigDecimal refundAmount,
            BigDecimal netAmount,
            long transactionCount,
            BigDecimal sharePercent
    ) {}

    public record DailyProfitTrendPointDto(
            LocalDate date,
            BigDecimal revenue,
            BigDecimal cogs,
            BigDecimal netProfit,
            long invoiceCount
    ) {}

    public record PeakHourBucketDto(
            int hour,
            long invoiceCount,
            BigDecimal revenue
    ) {}

    public record MarginOpportunityDto(
            Long lowMarginItemId,
            String lowMarginBrand,
            BigDecimal lowMarginPercent,
            Long highMarginItemId,
            String highMarginBrand,
            BigDecimal highMarginPercent,
            BigDecimal marginGainPercent,
            String sharedGenericSalt,
            long highMarginAvailableUnits
    ) {}

    public record ExpiryRiskBucketDto(
            String bucketCode,
            String label,
            long batchCount,
            long unitsCount,
            BigDecimal capitalLocked
    ) {}

    public record ExpiryRiskBatchDto(
            Long batchId,
            Long itemId,
            String brandName,
            String batchNumber,
            LocalDate expiryDate,
            long daysToExpiry,
            long baseUnitsAvailable,
            BigDecimal unitPurchaseRate,
            BigDecimal capitalLocked,
            @Nullable Long lastSupplierId,
            @Nullable String lastSupplierName
    ) {}

    public record DeadStockItemDto(
            Long itemId,
            String brandName,
            String genericSalt,
            long baseUnitsAvailable,
            BigDecimal capitalLocked,
            @Nullable LocalDate lastSoldDate,
            long daysSinceLastSale
    ) {}

    public record SmartReorderItemDto(
            Long itemId,
            String brandName,
            long currentAvailableUnits,
            int reorderLevelUnits,
            BigDecimal avgDailyUnitsSold30d,
            long recommendedOrderUnits,
            BigDecimal estimatedDailyRevenueAtRisk
    ) {}

    public record SupplierRateHikeDto(
            Long purchaseItemId,
            Long invoiceId,
            String invoiceNumber,
            LocalDate invoiceDate,
            Long supplierId,
            String supplierName,
            Long itemId,
            String brandName,
            BigDecimal previousRatePerPack,
            BigDecimal newRatePerPack,
            BigDecimal hikePercent
    ) {}

    public record StaffLeakageRowDto(
            String username,
            long finalizedCount,
            BigDecimal grossSalesTotal,
            BigDecimal manualDiscountTotal,
            long voidedCount,
            BigDecimal voidedAmountTotal,
            long cashReturnCount,
            BigDecimal cashRefundTotal
    ) {}

    public record InsightsOverviewDto(
            LocalDate fromDate,
            LocalDate toDate,
            String preset,
            BigDecimal grossRevenue,
            BigDecimal netRevenueExTax,
            BigDecimal totalCogs,
            BigDecimal grossProfit,
            BigDecimal overallMarginPercent,
            BigDecimal cashSalesNet,
            BigDecimal cardSalesNet,
            BigDecimal qrDigitalSalesNet,
            BigDecimal creditIssued,
            BigDecimal khataCashCollected,
            BigDecimal khataDigitalCollected,
            BigDecimal totalRefunds,
            BigDecimal cashRefunds,
            BigDecimal digitalRefunds,
            BigDecimal netCashInHand,
            BigDecimal bankDigitalSettlement,
            List<PaymentBreakdownRowDto> paymentBreakdown,
            List<DailyProfitTrendPointDto> dailyTrend,
            List<PeakHourBucketDto> peakHours,
            List<MarginOpportunityDto> highMarginOpportunities,
            List<ExpiryRiskBucketDto> expiryBuckets,
            BigDecimal totalCapitalAtExpiryRisk,
            List<ExpiryRiskBatchDto> topExpiringBatches,
            List<DeadStockItemDto> deadStockItems,
            List<SmartReorderItemDto> smartReorderItems,
            List<SupplierRateHikeDto> rateHikeAlerts,
            List<StaffLeakageRowDto> staffLeakage,
            int refillsDueCount,
            BigDecimal totalDistributorPayables,
            BigDecimal payablesDueNext7Days,
            BigDecimal totalCustomerReceivables,
            BigDecimal purchaseCashOutflow,
            BigDecimal purchaseBankOutflow,
            BigDecimal purchaseTotalPaidOutflow,
            BigDecimal netOperatingCashInHand,
            BigDecimal nprCashInDrawer,
            BigDecimal inrCashInDrawer
    ) {
        public InsightsOverviewDto(
                LocalDate fromDate,
                LocalDate toDate,
                String rangePreset,
                BigDecimal grossRevenue,
                BigDecimal netRevenueExTax,
                BigDecimal totalCogs,
                BigDecimal grossProfit,
                BigDecimal overallMarginPercent,
                BigDecimal cashSalesNet,
                BigDecimal cardSalesNet,
                BigDecimal qrDigitalSalesNet,
                BigDecimal creditIssued,
                BigDecimal khataCashCollected,
                BigDecimal khataDigitalCollected,
                BigDecimal totalRefunds,
                BigDecimal cashRefunds,
                BigDecimal digitalRefunds,
                BigDecimal netCashInHand,
                BigDecimal bankDigitalSettlement,
                List<PaymentBreakdownRowDto> paymentBreakdown,
                List<DailyProfitTrendPointDto> dailyTrend,
                List<PeakHourBucketDto> peakHours,
                List<MarginOpportunityDto> highMarginOpportunities,
                List<ExpiryRiskBucketDto> expiryBuckets,
                BigDecimal totalCapitalAtExpiryRisk,
                List<ExpiryRiskBatchDto> topExpiringBatches,
                List<DeadStockItemDto> deadStockItems,
                List<SmartReorderItemDto> smartReorderItems,
                List<SupplierRateHikeDto> rateHikeAlerts,
                List<StaffLeakageRowDto> staffLeakage,
                int refillsDueCount
        ) {
            this(fromDate, toDate, rangePreset, grossRevenue, netRevenueExTax, totalCogs, grossProfit,
                    overallMarginPercent, cashSalesNet, cardSalesNet, qrDigitalSalesNet, creditIssued,
                    khataCashCollected, khataDigitalCollected, totalRefunds, cashRefunds, digitalRefunds,
                    netCashInHand, bankDigitalSettlement, paymentBreakdown, dailyTrend, peakHours,
                    highMarginOpportunities, expiryBuckets, totalCapitalAtExpiryRisk, topExpiringBatches,
                    deadStockItems, smartReorderItems, rateHikeAlerts, staffLeakage, refillsDueCount,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, netCashInHand,
                    netCashInHand, BigDecimal.ZERO);
        }

        public InsightsOverviewDto(
                LocalDate fromDate,
                LocalDate toDate,
                String preset,
                BigDecimal grossRevenue,
                BigDecimal netRevenueExTax,
                BigDecimal totalCogs,
                BigDecimal grossProfit,
                BigDecimal overallMarginPercent,
                BigDecimal cashSalesNet,
                BigDecimal cardSalesNet,
                BigDecimal qrDigitalSalesNet,
                BigDecimal creditIssued,
                BigDecimal khataCashCollected,
                BigDecimal khataDigitalCollected,
                BigDecimal totalRefunds,
                BigDecimal cashRefunds,
                BigDecimal digitalRefunds,
                BigDecimal netCashInHand,
                BigDecimal bankDigitalSettlement,
                List<PaymentBreakdownRowDto> paymentBreakdown,
                List<DailyProfitTrendPointDto> dailyTrend,
                List<PeakHourBucketDto> peakHours,
                List<MarginOpportunityDto> highMarginOpportunities,
                List<ExpiryRiskBucketDto> expiryBuckets,
                BigDecimal totalCapitalAtExpiryRisk,
                List<ExpiryRiskBatchDto> topExpiringBatches,
                List<DeadStockItemDto> deadStockItems,
                List<SmartReorderItemDto> smartReorderItems,
                List<SupplierRateHikeDto> rateHikeAlerts,
                List<StaffLeakageRowDto> staffLeakage,
                int refillsDueCount,
                BigDecimal totalDistributorPayables,
                BigDecimal payablesDueNext7Days,
                BigDecimal totalCustomerReceivables
        ) {
            this(fromDate, toDate, preset, grossRevenue, netRevenueExTax, totalCogs, grossProfit,
                    overallMarginPercent, cashSalesNet, cardSalesNet, qrDigitalSalesNet, creditIssued,
                    khataCashCollected, khataDigitalCollected, totalRefunds, cashRefunds, digitalRefunds,
                    netCashInHand, bankDigitalSettlement, paymentBreakdown, dailyTrend, peakHours,
                    highMarginOpportunities, expiryBuckets, totalCapitalAtExpiryRisk, topExpiringBatches,
                    deadStockItems, smartReorderItems, rateHikeAlerts, staffLeakage, refillsDueCount,
                    totalDistributorPayables, payablesDueNext7Days, totalCustomerReceivables,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, netCashInHand,
                    netCashInHand, BigDecimal.ZERO);
        }
    }
}
