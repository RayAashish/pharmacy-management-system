package com.raysi.pharmaflow.insights.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogServiceImpl;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.customer.service.CustomerService;
import com.raysi.pharmaflow.insights.dto.InsightsDtos;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class InsightsServiceImpl implements InsightsService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final JdbcTemplate jdbcTemplate;
    private final InventoryService inventoryService;
    private final CustomerService customerService;

    public InsightsServiceImpl(
            JdbcTemplate jdbcTemplate,
            InventoryService inventoryService,
            CustomerService customerService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.inventoryService = inventoryService;
        this.customerService = customerService;
    }

    @Override
    @Transactional(readOnly = true)
    public InsightsDtos.InsightsOverviewDto getOverview(
            @Nullable String preset,
            @Nullable LocalDate fromDate,
            @Nullable LocalDate toDate
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);

        String normalizedPreset = preset != null ? preset.trim().toUpperCase(Locale.ROOT) : "30D";
        LocalDate resolvedTo = toDate != null ? toDate : today;
        LocalDate resolvedFrom;
        if (fromDate != null && ("CUSTOM".equals(normalizedPreset) || toDate != null)) {
            resolvedFrom = fromDate;
        } else {
            resolvedFrom = switch (normalizedPreset) {
                case "TODAY" -> today;
                case "7D" -> resolvedTo.minusDays(6);
                default -> resolvedTo.minusDays(29);
            };
        }
        if (resolvedFrom.isAfter(resolvedTo)) {
            LocalDate tmp = resolvedFrom;
            resolvedFrom = resolvedTo;
            resolvedTo = tmp;
        }

        Timestamp startTs = Timestamp.from(resolvedFrom.atStartOfDay(zone).toInstant());
        Timestamp endTs = Timestamp.from(resolvedTo.plusDays(1).atStartOfDay(zone).toInstant());

        // 1. Payment Mode Sales Breakdown (deducting cash change returned cleanly)
        Map<String, BigDecimal> grossByMode = new LinkedHashMap<>();
        Map<String, Long> txCountByMode = new LinkedHashMap<>();
        for (String mode : List.of("CASH", "CARD", "QR_DIGITAL", "CREDIT_ACCOUNT")) {
            grossByMode.put(mode, BigDecimal.ZERO);
            txCountByMode.put(mode, 0L);
        }

        jdbcTemplate.query(
                """
                WITH numbered AS (
                    SELECT bp.payment_mode,
                           bp.bill_id,
                           bp.amount,
                           sb.change_amount,
                           ROW_NUMBER() OVER (PARTITION BY bp.bill_id, bp.payment_mode ORDER BY bp.id ASC) AS rn
                    FROM bill_payments bp
                    JOIN sales_bills sb ON sb.id = bp.bill_id AND sb.tenant_id = bp.tenant_id
                    WHERE sb.tenant_id = ?
                      AND sb.status = 'FINALIZED'
                      AND COALESCE(sb.finalized_at, sb.created_at) >= ?
                      AND COALESCE(sb.finalized_at, sb.created_at) < ?
                )
                SELECT payment_mode,
                       COALESCE(SUM(
                           CASE
                               WHEN payment_mode = 'CASH' AND rn = 1 THEN GREATEST(0, amount - change_amount)
                               ELSE amount
                           END
                       ), 0) AS net_tendered,
                       COUNT(DISTINCT bill_id) AS tx_count
                FROM numbered
                GROUP BY payment_mode
                """,
                rs -> {
                    String mode = rs.getString("payment_mode");
                    grossByMode.put(mode, scale2(rs.getBigDecimal("net_tendered")));
                    txCountByMode.put(mode, rs.getLong("tx_count"));
                },
                tenantId, startTs, endTs
        );

        // 2. Sales Returns by Refund Mode
        Map<String, BigDecimal> refundsByBillMode = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT refund_mode, COALESCE(SUM(net_refund_amount), 0) AS total_refund
                FROM sales_returns
                WHERE tenant_id = ?
                  AND created_at >= ?
                  AND created_at < ?
                GROUP BY refund_mode
                """,
                rs -> {
                    refundsByBillMode.put(rs.getString("refund_mode"), scale2(rs.getBigDecimal("total_refund")));
                },
                tenantId, startTs, endTs
        );

        BigDecimal cashRefunds = refundsByBillMode.getOrDefault("CASH", ZERO);
        BigDecimal digitalRefunds = refundsByBillMode.getOrDefault("QR_DIGITAL", ZERO);
        BigDecimal creditNoteRefunds = refundsByBillMode.getOrDefault("CUSTOMER_CREDIT_NOTE", ZERO);
        BigDecimal totalRefunds = cashRefunds.add(digitalRefunds).add(creditNoteRefunds).setScale(2, RoundingMode.HALF_UP);

        // 3. Khata collections collected in period
        Map<String, BigDecimal> khataByMode = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT payment_mode, COALESCE(SUM(amount), 0) AS collected
                FROM customer_credit_payments
                WHERE tenant_id = ?
                  AND COALESCE(transaction_type, 'REPAYMENT') = 'REPAYMENT'
                  AND payment_mode IN ('CASH', 'QR_DIGITAL', 'CARD', 'BANK_TRANSFER', 'CHEQUE', 'UPI_ONLINE', 'FONEPAY_QR')
                  AND created_at >= ?
                  AND created_at < ?
                GROUP BY payment_mode
                """,
                rs -> {
                    khataByMode.put(rs.getString("payment_mode"), scale2(rs.getBigDecimal("collected")));
                },
                tenantId, startTs, endTs
        );
        BigDecimal khataCashCollected = khataByMode.getOrDefault("CASH", ZERO);
        BigDecimal khataDigitalCollected = khataByMode.getOrDefault("QR_DIGITAL", ZERO)
                .add(khataByMode.getOrDefault("CARD", ZERO))
                .add(khataByMode.getOrDefault("BANK_TRANSFER", ZERO))
                .add(khataByMode.getOrDefault("CHEQUE", ZERO))
                .add(khataByMode.getOrDefault("UPI_ONLINE", ZERO))
                .add(khataByMode.getOrDefault("FONEPAY_QR", ZERO))
                .setScale(2, RoundingMode.HALF_UP);

        // 3b. Dual-currency cash drawer tally (NPR vs INR physical notes)
        record CashBillRow(
                BigDecimal nprCash,
                BigDecimal inrCash,
                BigDecimal inrBaseEquiv,
                BigDecimal changeBase,
                String changeCurrency,
                BigDecimal changeGivenAmt
        ) {}
        Map<Long, BigDecimal[]> billCashAcc = new LinkedHashMap<>();
        Map<Long, String> billChangeCurr = new HashMap<>();
        Map<Long, BigDecimal> billChangeAmt = new HashMap<>();
        Map<Long, BigDecimal> billChangeBase = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT bp.bill_id,
                       bp.tender_currency,
                       bp.tender_amount,
                       bp.amount,
                       sb.change_amount,
                       COALESCE(sb.change_given_currency, 'NPR') AS change_given_currency,
                       COALESCE(sb.change_given_amount, sb.change_amount) AS change_given_amount
                FROM bill_payments bp
                JOIN sales_bills sb ON sb.id = bp.bill_id AND sb.tenant_id = bp.tenant_id
                WHERE sb.tenant_id = ?
                  AND sb.status = 'FINALIZED'
                  AND bp.payment_mode = 'CASH'
                  AND COALESCE(sb.finalized_at, sb.created_at) >= ?
                  AND COALESCE(sb.finalized_at, sb.created_at) < ?
                """,
                rs -> {
                    long billId = rs.getLong("bill_id");
                    BigDecimal[] acc = billCashAcc.computeIfAbsent(billId, ignored -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
                    String curr = rs.getString("tender_currency");
                    BigDecimal tenderAmt = scale2(rs.getBigDecimal("tender_amount"));
                    BigDecimal baseAmt = scale2(rs.getBigDecimal("amount"));
                    if ("INR".equalsIgnoreCase(curr)) {
                        acc[1] = acc[1].add(tenderAmt);
                        acc[2] = acc[2].add(baseAmt);
                    } else {
                        acc[0] = acc[0].add(baseAmt);
                    }
                    billChangeCurr.put(billId, rs.getString("change_given_currency"));
                    billChangeAmt.put(billId, scale2(rs.getBigDecimal("change_given_amount")));
                    billChangeBase.put(billId, scale2(rs.getBigDecimal("change_amount")));
                },
                tenantId, startTs, endTs
        );

        BigDecimal nprCashNetFromSales = BigDecimal.ZERO;
        BigDecimal inrCashNetFromSales = BigDecimal.ZERO;
        for (Map.Entry<Long, BigDecimal[]> entry : billCashAcc.entrySet()) {
            long billId = entry.getKey();
            BigDecimal[] acc = entry.getValue();
            BigDecimal billNpr = acc[0];
            BigDecimal billInr = acc[1];
            BigDecimal totalCashBaseEquiv = billNpr.add(acc[2]);
            BigDecimal chgBase = billChangeBase.getOrDefault(billId, ZERO).min(totalCashBaseEquiv);
            String chgCurr = billChangeCurr.getOrDefault(billId, "NPR");
            BigDecimal chgAmt = billChangeAmt.getOrDefault(billId, ZERO);
            if ("INR".equalsIgnoreCase(chgCurr) && chgAmt.compareTo(BigDecimal.ZERO) > 0) {
                inrCashNetFromSales = inrCashNetFromSales.add(billInr.subtract(chgAmt.min(billInr)));
                nprCashNetFromSales = nprCashNetFromSales.add(billNpr);
            } else {
                inrCashNetFromSales = inrCashNetFromSales.add(billInr);
                nprCashNetFromSales = nprCashNetFromSales.add(billNpr.subtract(chgBase));
            }
        }

        // 3c. Wholesale purchase & supplier settlement outflows (Cash vs Bank/Cheque/QR)
        Map<String, BigDecimal> purchaseOutflows = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT payment_mode, COALESCE(SUM(amount), 0) AS total_outflow
                FROM (
                    SELECT payment_mode, amount
                    FROM purchase_payment_splits
                    WHERE tenant_id = ? AND paid_at >= ? AND paid_at < ?
                    UNION ALL
                    SELECT payment_mode, amount
                    FROM supplier_settlement_splits
                    WHERE tenant_id = ? AND paid_at >= ? AND paid_at < ?
                ) all_splits
                GROUP BY payment_mode
                """,
                rs -> {
                    purchaseOutflows.put(rs.getString("payment_mode"), scale2(rs.getBigDecimal("total_outflow")));
                },
                tenantId, startTs, endTs, tenantId, startTs, endTs
        );
        BigDecimal purchaseCashOutflow = purchaseOutflows.getOrDefault("CASH", ZERO);
        BigDecimal purchaseBankOutflow = purchaseOutflows.entrySet().stream()
                .filter(e -> !"CASH".equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal purchaseTotalPaidOutflow = purchaseCashOutflow.add(purchaseBankOutflow).setScale(2, RoundingMode.HALF_UP);

        BigDecimal cashSalesGross = grossByMode.getOrDefault("CASH", ZERO);
        BigDecimal cardSalesGross = grossByMode.getOrDefault("CARD", ZERO);
        BigDecimal qrSalesGross = grossByMode.getOrDefault("QR_DIGITAL", ZERO);
        BigDecimal creditSalesGross = grossByMode.getOrDefault("CREDIT_ACCOUNT", ZERO);

        BigDecimal cashSalesNet = cashSalesGross.subtract(cashRefunds).setScale(2, RoundingMode.HALF_UP);
        BigDecimal cardSalesNet = cardSalesGross;
        BigDecimal qrSalesNet = qrSalesGross.subtract(digitalRefunds).setScale(2, RoundingMode.HALF_UP);
        BigDecimal creditIssuedNet = creditSalesGross.subtract(creditNoteRefunds).max(ZERO).setScale(2, RoundingMode.HALF_UP);

        BigDecimal grossRevenue = cashSalesGross.add(cardSalesGross).add(qrSalesGross).add(creditSalesGross)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalNetPayments = grossRevenue.subtract(totalRefunds).max(ZERO).setScale(2, RoundingMode.HALF_UP);

        BigDecimal netCashInHand = cashSalesGross.add(khataCashCollected).subtract(cashRefunds).setScale(2, RoundingMode.HALF_UP);
        BigDecimal bankDigitalSettlement = cardSalesGross.add(qrSalesGross).add(khataDigitalCollected).subtract(digitalRefunds)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal netOperatingCashInHand = netCashInHand.subtract(purchaseCashOutflow).setScale(2, RoundingMode.HALF_UP);
        BigDecimal nprCashInDrawer = nprCashNetFromSales.add(khataCashCollected).subtract(cashRefunds).setScale(2, RoundingMode.HALF_UP);
        BigDecimal inrCashInDrawer = inrCashNetFromSales.setScale(2, RoundingMode.HALF_UP);

        List<InsightsDtos.PaymentBreakdownRowDto> paymentBreakdown = List.of(
                buildPaymentRow("CASH", "Cash Counter", cashSalesGross, cashRefunds, txCountByMode.getOrDefault("CASH", 0L), grossRevenue),
                buildPaymentRow("CARD", "Card (POS Terminal)", cardSalesGross, ZERO, txCountByMode.getOrDefault("CARD", 0L), grossRevenue),
                buildPaymentRow("QR_DIGITAL", "Online / QR Digital", qrSalesGross, digitalRefunds, txCountByMode.getOrDefault("QR_DIGITAL", 0L), grossRevenue),
                buildPaymentRow("CREDIT_ACCOUNT", "Customer Credit (Khata)", creditSalesGross, creditNoteRefunds, txCountByMode.getOrDefault("CREDIT_ACCOUNT", 0L), grossRevenue)
        );

        // 4. COGS, Net Revenue Ex-Tax, Gross Profit & Daily Trend + Peak Hours
        Map<LocalDate, BigDecimal> dailyRev = new TreeMap<>();
        Map<LocalDate, BigDecimal> dailyCogs = new TreeMap<>();
        Map<LocalDate, Long> dailyBills = new TreeMap<>();
        for (LocalDate d = resolvedFrom; !d.isAfter(resolvedTo); d = d.plusDays(1)) {
            dailyRev.put(d, ZERO);
            dailyCogs.put(d, ZERO);
            dailyBills.put(d, 0L);
        }

        Map<Integer, Long> hourCount = new LinkedHashMap<>();
        Map<Integer, BigDecimal> hourRev = new LinkedHashMap<>();
        for (int h = 0; h < 24; h++) {
            hourCount.put(h, 0L);
            hourRev.put(h, ZERO);
        }

        final BigDecimal[] totalBillTaxable = {BigDecimal.ZERO};
        jdbcTemplate.query(
                """
                SELECT COALESCE(finalized_at, created_at) AS bill_ts,
                       taxable_amount,
                       grand_total
                FROM sales_bills
                WHERE tenant_id = ?
                  AND status = 'FINALIZED'
                  AND COALESCE(finalized_at, created_at) >= ?
                  AND COALESCE(finalized_at, created_at) < ?
                """,
                rs -> {
                    Instant ts = rs.getTimestamp("bill_ts").toInstant();
                    var zoned = ts.atZone(zone);
                    LocalDate day = zoned.toLocalDate();
                    int hour = zoned.getHour();
                    BigDecimal taxable = scale2(rs.getBigDecimal("taxable_amount"));
                    BigDecimal grand = scale2(rs.getBigDecimal("grand_total"));
                    totalBillTaxable[0] = totalBillTaxable[0].add(taxable);

                    dailyRev.merge(day, taxable, BigDecimal::add);
                    dailyBills.merge(day, 1L, Long::sum);
                    hourCount.merge(hour, 1L, Long::sum);
                    hourRev.merge(hour, grand, BigDecimal::add);
                },
                tenantId, startTs, endTs
        );

        // Deduct sales return pre-tax amounts from dailyRev & totalBillTaxable cleanly
        final BigDecimal[] totalReturnTaxable = {BigDecimal.ZERO};
        jdbcTemplate.query(
                """
                SELECT created_at,
                       GREATEST(0, subtotal_refund - discount_reversed) AS net_return_taxable
                FROM sales_returns
                WHERE tenant_id = ?
                  AND created_at >= ?
                  AND created_at < ?
                """,
                rs -> {
                    LocalDate day = rs.getTimestamp("created_at").toInstant().atZone(zone).toLocalDate();
                    BigDecimal amt = scale2(rs.getBigDecimal("net_return_taxable"));
                    totalReturnTaxable[0] = totalReturnTaxable[0].add(amt);
                    dailyRev.computeIfPresent(day, (k, v) -> v.subtract(amt));
                },
                tenantId, startTs, endTs
        );

        // COGS from net sold units * exact batch purchase cost per unit
        final BigDecimal[] totalCogsAcc = {BigDecimal.ZERO};
        jdbcTemplate.query(
                """
                SELECT COALESCE(sb.finalized_at, sb.created_at) AS bill_ts,
                       GREATEST(0, sbi.base_units_deducted - sbi.returned_base_units) AS net_units,
                       COALESCE(
                           CASE
                               WHEN batch.units_per_pack_snapshot > 0
                                   THEN batch.purchase_rate_per_pack / batch.units_per_pack_snapshot
                               ELSE 0
                           END,
                           0
                       ) AS unit_cost
                FROM sales_bill_items sbi
                JOIN sales_bills sb ON sb.id = sbi.bill_id AND sb.tenant_id = sbi.tenant_id
                LEFT JOIN stock_batches batch ON batch.id = sbi.batch_id AND batch.tenant_id = sbi.tenant_id
                WHERE sb.tenant_id = ?
                  AND sb.status = 'FINALIZED'
                  AND COALESCE(sb.finalized_at, sb.created_at) >= ?
                  AND COALESCE(sb.finalized_at, sb.created_at) < ?
                """,
                rs -> {
                    LocalDate day = rs.getTimestamp("bill_ts").toInstant().atZone(zone).toLocalDate();
                    long netUnits = rs.getLong("net_units");
                    BigDecimal unitCost = rs.getBigDecimal("unit_cost");
                    BigDecimal lineCogs = unitCost.multiply(BigDecimal.valueOf(netUnits)).setScale(2, RoundingMode.HALF_UP);
                    totalCogsAcc[0] = totalCogsAcc[0].add(lineCogs);
                    dailyCogs.merge(day, lineCogs, BigDecimal::add);
                },
                tenantId, startTs, endTs
        );

        BigDecimal netRevenueExTax = totalBillTaxable[0].subtract(totalReturnTaxable[0]).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCogs = totalCogsAcc[0].setScale(2, RoundingMode.HALF_UP);
        BigDecimal grossProfit = netRevenueExTax.subtract(totalCogs).setScale(2, RoundingMode.HALF_UP);
        BigDecimal overallMarginPercent = netRevenueExTax.compareTo(BigDecimal.ZERO) > 0
                ? grossProfit.multiply(HUNDRED).divide(netRevenueExTax, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

        List<InsightsDtos.DailyProfitTrendPointDto> dailyTrend = dailyRev.keySet().stream()
                .map(d -> {
                    BigDecimal r = dailyRev.getOrDefault(d, ZERO).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal c = dailyCogs.getOrDefault(d, ZERO).setScale(2, RoundingMode.HALF_UP);
                    return new InsightsDtos.DailyProfitTrendPointDto(
                            d, r, c, r.subtract(c).setScale(2, RoundingMode.HALF_UP), dailyBills.getOrDefault(d, 0L)
                    );
                })
                .toList();

        List<InsightsDtos.PeakHourBucketDto> peakHours = hourCount.keySet().stream()
                .map(h -> new InsightsDtos.PeakHourBucketDto(h, hourCount.get(h), hourRev.get(h).setScale(2, RoundingMode.HALF_UP)))
                .toList();

        // 5. High-Margin Equivalent Salt Opportunities
        List<InsightsDtos.MarginOpportunityDto> highMarginOpportunities = computeMarginOpportunities();

        // 6. Capital at Risk (30 / 60 / 90-day Expiry Buckets + Expired) & Top Expiring Batches
        Map<String, BigDecimal> bucketCapital = new LinkedHashMap<>();
        Map<String, Long> bucketBatches = new LinkedHashMap<>();
        Map<String, Long> bucketUnits = new LinkedHashMap<>();
        for (String code : List.of("EXPIRED", "D30", "D60", "D90")) {
            bucketCapital.put(code, ZERO);
            bucketBatches.put(code, 0L);
            bucketUnits.put(code, 0L);
        }

        List<InsightsDtos.ExpiryRiskBatchDto> riskyBatches = new ArrayList<>();
        jdbcTemplate.query(
                """
                SELECT sb.id AS batch_id,
                       sb.item_id,
                       ci.brand_name,
                       sb.batch_number,
                       sb.expiry_date,
                       sb.base_units_available,
                       CASE WHEN sb.units_per_pack_snapshot > 0
                            THEN sb.purchase_rate_per_pack / sb.units_per_pack_snapshot
                            ELSE 0 END AS unit_cost,
                       sup_info.supplier_id,
                       sup_info.supplier_name
                FROM stock_batches sb
                JOIN catalog_items ci ON ci.id = sb.item_id AND ci.tenant_id = sb.tenant_id
                LEFT JOIN LATERAL (
                    SELECT pi.supplier_id, s.name AS supplier_name
                    FROM purchase_items pitem
                    JOIN purchase_invoices pi ON pi.id = pitem.purchase_invoice_id AND pi.tenant_id = pitem.tenant_id
                    JOIN suppliers s ON s.id = pi.supplier_id AND s.tenant_id = pi.tenant_id
                    WHERE pitem.tenant_id = sb.tenant_id AND pitem.batch_id = sb.id
                    ORDER BY pi.invoice_date DESC, pitem.id DESC
                    LIMIT 1
                ) sup_info ON TRUE
                WHERE sb.tenant_id = ?
                  AND sb.base_units_available > 0
                  AND sb.expiry_date <= ?
                ORDER BY sb.expiry_date ASC, sb.base_units_available DESC
                """,
                rs -> {
                    LocalDate expDate = rs.getDate("expiry_date").toLocalDate();
                    long daysToExp = ChronoUnit.DAYS.between(today, expDate);
                    long units = rs.getLong("base_units_available");
                    BigDecimal unitCost = rs.getBigDecimal("unit_cost");
                    BigDecimal capitalLocked = unitCost.multiply(BigDecimal.valueOf(units)).setScale(2, RoundingMode.HALF_UP);

                    String code = daysToExp <= 0 ? "EXPIRED" : (daysToExp <= 30 ? "D30" : (daysToExp <= 60 ? "D60" : "D90"));
                    bucketCapital.merge(code, capitalLocked, BigDecimal::add);
                    bucketBatches.merge(code, 1L, Long::sum);
                    bucketUnits.merge(code, units, Long::sum);

                    long supIdRaw = rs.getLong("supplier_id");
                    Long supId = rs.wasNull() ? null : supIdRaw;
                    riskyBatches.add(new InsightsDtos.ExpiryRiskBatchDto(
                            rs.getLong("batch_id"),
                            rs.getLong("item_id"),
                            rs.getString("brand_name"),
                            rs.getString("batch_number"),
                            expDate,
                            daysToExp,
                            units,
                            unitCost.setScale(2, RoundingMode.HALF_UP),
                            capitalLocked,
                            supId,
                            rs.getString("supplier_name")
                    ));
                },
                tenantId, Date.valueOf(today.plusDays(90))
        );

        List<InsightsDtos.ExpiryRiskBucketDto> expiryBuckets = List.of(
                new InsightsDtos.ExpiryRiskBucketDto("EXPIRED", "Expired", bucketBatches.get("EXPIRED"), bucketUnits.get("EXPIRED"), scale2(bucketCapital.get("EXPIRED"))),
                new InsightsDtos.ExpiryRiskBucketDto("D30", "1–30 Days", bucketBatches.get("D30"), bucketUnits.get("D30"), scale2(bucketCapital.get("D30"))),
                new InsightsDtos.ExpiryRiskBucketDto("D60", "31–60 Days", bucketBatches.get("D60"), bucketUnits.get("D60"), scale2(bucketCapital.get("D60"))),
                new InsightsDtos.ExpiryRiskBucketDto("D90", "61–90 Days", bucketBatches.get("D90"), bucketUnits.get("D90"), scale2(bucketCapital.get("D90")))
        );
        BigDecimal totalCapitalAtExpiryRisk = bucketCapital.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        // 7. Dead Stock ("Sleeping Cash"): in-stock > 0, zero sales in 60+ days
        Timestamp sixtyDaysAgoTs = Timestamp.from(today.minusDays(60).atStartOfDay(zone).toInstant());
        List<InsightsDtos.DeadStockItemDto> deadStockItems = new ArrayList<>();
        jdbcTemplate.query(
                """
                SELECT ci.id AS item_id,
                       ci.brand_name,
                       ci.generic_salt,
                       SUM(sb.base_units_available) AS total_units,
                       SUM(sb.base_units_available * (CASE WHEN sb.units_per_pack_snapshot > 0 THEN sb.purchase_rate_per_pack / sb.units_per_pack_snapshot ELSE 0 END)) AS capital_locked,
                       (
                           SELECT MAX(COALESCE(b.finalized_at, b.created_at))
                           FROM sales_bill_items sbi
                           JOIN sales_bills b ON b.id = sbi.bill_id AND b.tenant_id = sbi.tenant_id
                           WHERE b.tenant_id = ci.tenant_id AND b.status = 'FINALIZED' AND sbi.item_id = ci.id
                       ) AS last_sold_ts
                FROM catalog_items ci
                JOIN stock_batches sb ON sb.item_id = ci.id AND sb.tenant_id = ci.tenant_id
                WHERE ci.tenant_id = ?
                  AND ci.active = TRUE
                  AND sb.base_units_available > 0
                GROUP BY ci.id, ci.tenant_id, ci.brand_name, ci.generic_salt
                HAVING NOT EXISTS (
                    SELECT 1
                    FROM sales_bill_items sbi2
                    JOIN sales_bills b2 ON b2.id = sbi2.bill_id AND b2.tenant_id = sbi2.tenant_id
                    WHERE b2.tenant_id = ci.tenant_id
                      AND b2.status = 'FINALIZED'
                      AND sbi2.item_id = ci.id
                      AND COALESCE(b2.finalized_at, b2.created_at) >= ?
                )
                ORDER BY capital_locked DESC, ci.brand_name ASC
                LIMIT 20
                """,
                rs -> {
                    Timestamp lastTs = rs.getTimestamp("last_sold_ts");
                    LocalDate lastDate = lastTs != null ? lastTs.toInstant().atZone(zone).toLocalDate() : null;
                    long daysSince = lastDate != null ? ChronoUnit.DAYS.between(lastDate, today) : 999L;
                    deadStockItems.add(new InsightsDtos.DeadStockItemDto(
                            rs.getLong("item_id"),
                            rs.getString("brand_name"),
                            rs.getString("generic_salt"),
                            rs.getLong("total_units"),
                            scale2(rs.getBigDecimal("capital_locked")),
                            lastDate,
                            daysSince
                    ));
                },
                tenantId, sixtyDaysAgoTs
        );

        // 8. Smart Reorder & Stockout Loss Estimator
        Timestamp thirtyDaysAgoTs = Timestamp.from(today.minusDays(29).atStartOfDay(zone).toInstant());
        List<InsightsDtos.SmartReorderItemDto> smartReorderItems = new ArrayList<>();
        jdbcTemplate.query(
                """
                WITH sold30 AS (
                    SELECT sbi.item_id,
                           COALESCE(SUM(GREATEST(0, sbi.base_units_deducted - sbi.returned_base_units)), 0) AS units_30d,
                           COALESCE(AVG(CASE WHEN sbi.units_per_pack > 0 THEN sbi.unit_mrp_per_pack / sbi.units_per_pack ELSE 0 END), 0) AS avg_unit_mrp
                    FROM sales_bill_items sbi
                    JOIN sales_bills b ON b.id = sbi.bill_id AND b.tenant_id = sbi.tenant_id
                    WHERE b.tenant_id = ?
                      AND b.status = 'FINALIZED'
                      AND COALESCE(b.finalized_at, b.created_at) >= ?
                    GROUP BY sbi.item_id
                )
                SELECT ci.id AS item_id,
                       ci.brand_name,
                       ci.reorder_level_base_units,
                       COALESCE(SUM(CASE WHEN sb.expiry_date > CURRENT_DATE THEN sb.base_units_available ELSE 0 END), 0) AS valid_units,
                       COALESCE(s30.units_30d, 0) AS sold_units_30d,
                       COALESCE(s30.avg_unit_mrp, COALESCE(MAX(CASE WHEN sb.units_per_pack_snapshot > 0 THEN sb.mrp_per_pack / sb.units_per_pack_snapshot ELSE 0 END), 0)) AS est_unit_mrp
                FROM catalog_items ci
                LEFT JOIN stock_batches sb ON sb.item_id = ci.id AND sb.tenant_id = ci.tenant_id
                LEFT JOIN sold30 s30 ON s30.item_id = ci.id
                WHERE ci.tenant_id = ? AND ci.active = TRUE
                GROUP BY ci.id, ci.brand_name, ci.reorder_level_base_units, s30.units_30d, s30.avg_unit_mrp
                HAVING COALESCE(SUM(CASE WHEN sb.expiry_date > CURRENT_DATE THEN sb.base_units_available ELSE 0 END), 0) <= ci.reorder_level_base_units
                ORDER BY COALESCE(s30.units_30d, 0) DESC, valid_units ASC
                LIMIT 20
                """,
                rs -> {
                    long cur = rs.getLong("valid_units");
                    int reorderLvl = rs.getInt("reorder_level_base_units");
                    long sold30 = rs.getLong("sold_units_30d");
                    BigDecimal avgDaily = BigDecimal.valueOf(sold30).divide(new BigDecimal("30"), 2, RoundingMode.HALF_UP);
                    long fourteenDayTarget = (long) Math.ceil(avgDaily.doubleValue() * 14.0);
                    long targetStock = Math.max((long) reorderLvl * 2L, fourteenDayTarget);
                    long recOrder = Math.max(0L, targetStock - cur);
                    BigDecimal unitMrp = rs.getBigDecimal("est_unit_mrp");
                    BigDecimal dailyRisk = avgDaily.multiply(unitMrp).setScale(2, RoundingMode.HALF_UP);
                    smartReorderItems.add(new InsightsDtos.SmartReorderItemDto(
                            rs.getLong("item_id"),
                            rs.getString("brand_name"),
                            cur,
                            reorderLvl,
                            avgDaily,
                            recOrder,
                            dailyRisk
                    ));
                },
                tenantId, thirtyDaysAgoTs, tenantId
        );

        // 9. Supplier Rate-Hike Alerts
        List<InsightsDtos.SupplierRateHikeDto> rateHikeAlerts = new ArrayList<>();
        jdbcTemplate.query(
                """
                WITH ranked AS (
                    SELECT pitem.id AS purchase_item_id,
                           pi.id AS invoice_id,
                           pi.invoice_number,
                           pi.invoice_date,
                           pi.supplier_id,
                           s.name AS supplier_name,
                           pitem.item_id,
                           ci.brand_name,
                           pitem.purchase_rate_per_pack AS new_rate,
                           LAG(pitem.purchase_rate_per_pack) OVER (PARTITION BY pitem.item_id ORDER BY pi.invoice_date ASC, pitem.id ASC) AS prev_rate
                    FROM purchase_items pitem
                    JOIN purchase_invoices pi ON pi.id = pitem.purchase_invoice_id AND pi.tenant_id = pitem.tenant_id
                    JOIN suppliers s ON s.id = pi.supplier_id AND s.tenant_id = pi.tenant_id
                    JOIN catalog_items ci ON ci.id = pitem.item_id AND ci.tenant_id = pitem.tenant_id
                    WHERE pitem.tenant_id = ?
                )
                SELECT *
                FROM ranked
                WHERE prev_rate IS NOT NULL
                  AND prev_rate > 0
                  AND new_rate > prev_rate
                ORDER BY invoice_date DESC, purchase_item_id DESC
                LIMIT 20
                """,
                rs -> {
                    BigDecimal prevRate = scale2(rs.getBigDecimal("prev_rate"));
                    BigDecimal newRate = scale2(rs.getBigDecimal("new_rate"));
                    BigDecimal hikePct = newRate.subtract(prevRate)
                            .multiply(HUNDRED)
                            .divide(prevRate, 1, RoundingMode.HALF_UP);
                    rateHikeAlerts.add(new InsightsDtos.SupplierRateHikeDto(
                            rs.getLong("purchase_item_id"),
                            rs.getLong("invoice_id"),
                            rs.getString("invoice_number"),
                            rs.getDate("invoice_date").toLocalDate(),
                            rs.getLong("supplier_id"),
                            rs.getString("supplier_name"),
                            rs.getLong("item_id"),
                            rs.getString("brand_name"),
                            prevRate,
                            newRate,
                            hikePct
                    ));
                },
                tenantId
        );

        // 10. Staff Leakage Radar (discounts, voids, cash refunds per operator)
        Map<String, InsightsDtos.StaffLeakageRowDto> staffMap = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT cashier_username,
                       COUNT(*) FILTER (WHERE status = 'FINALIZED') AS fin_count,
                       COALESCE(SUM(grand_total) FILTER (WHERE status = 'FINALIZED'), 0) AS fin_total,
                       COALESCE(SUM(line_discount_total + bill_discount_amount) FILTER (WHERE status = 'FINALIZED'), 0) AS disc_total,
                       COUNT(*) FILTER (WHERE status = 'VOIDED') AS void_count,
                       COALESCE(SUM(grand_total) FILTER (WHERE status = 'VOIDED'), 0) AS void_total
                FROM sales_bills
                WHERE tenant_id = ?
                  AND created_at >= ?
                  AND created_at < ?
                GROUP BY cashier_username
                ORDER BY disc_total DESC, fin_total DESC
                """,
                rs -> {
                    String uname = rs.getString("cashier_username");
                    staffMap.put(uname, new InsightsDtos.StaffLeakageRowDto(
                            uname,
                            rs.getLong("fin_count"),
                            scale2(rs.getBigDecimal("fin_total")),
                            scale2(rs.getBigDecimal("disc_total")),
                            rs.getLong("void_count"),
                            scale2(rs.getBigDecimal("void_total")),
                            0L,
                            ZERO
                    ));
                },
                tenantId, startTs, endTs
        );

        jdbcTemplate.query(
                """
                SELECT processed_by_username,
                       COUNT(*) AS ret_count,
                       COALESCE(SUM(net_refund_amount), 0) AS ret_total
                FROM sales_returns
                WHERE tenant_id = ?
                  AND refund_mode = 'CASH'
                  AND created_at >= ?
                  AND created_at < ?
                GROUP BY processed_by_username
                """,
                rs -> {
                    String uname = rs.getString("processed_by_username");
                    long cnt = rs.getLong("ret_count");
                    BigDecimal amt = scale2(rs.getBigDecimal("ret_total"));
                    InsightsDtos.StaffLeakageRowDto prev = staffMap.get(uname);
                    if (prev == null) {
                        staffMap.put(uname, new InsightsDtos.StaffLeakageRowDto(uname, 0L, ZERO, ZERO, 0L, ZERO, cnt, amt));
                    } else {
                        staffMap.put(uname, new InsightsDtos.StaffLeakageRowDto(
                                uname, prev.finalizedCount(), prev.grossSalesTotal(), prev.manualDiscountTotal(),
                                prev.voidedCount(), prev.voidedAmountTotal(), cnt, amt
                        ));
                    }
                },
                tenantId, startTs, endTs
        );

        int refillsDueCount = customerService.listRefillAlerts(3, 7).size();
        BigDecimal totalDistributorPayables = scale2(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(payable_balance), 0) FROM suppliers WHERE tenant_id = ?",
                BigDecimal.class,
                tenantId
        ));
        BigDecimal payablesDueNext7Days = scale2(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(balance_payable), 0) FROM purchase_invoices WHERE tenant_id = ? AND balance_payable > 0 AND due_date IS NOT NULL AND due_date <= ?",
                BigDecimal.class,
                tenantId,
                Date.valueOf(today.plusDays(7))
        ));
        BigDecimal totalCustomerReceivables = scale2(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(credit_balance), 0) FROM customers WHERE tenant_id = ? AND deleted_at IS NULL",
                BigDecimal.class,
                tenantId
        ));

        return new InsightsDtos.InsightsOverviewDto(
                resolvedFrom,
                resolvedTo,
                normalizedPreset,
                grossRevenue,
                netRevenueExTax,
                totalCogs,
                grossProfit,
                overallMarginPercent,
                cashSalesNet,
                cardSalesNet,
                qrSalesNet,
                creditIssuedNet,
                khataCashCollected,
                khataDigitalCollected,
                totalRefunds,
                cashRefunds,
                digitalRefunds,
                netCashInHand,
                bankDigitalSettlement,
                paymentBreakdown,
                dailyTrend,
                peakHours,
                highMarginOpportunities,
                expiryBuckets,
                totalCapitalAtExpiryRisk,
                riskyBatches.stream().limit(20).toList(),
                deadStockItems,
                smartReorderItems,
                rateHikeAlerts,
                List.copyOf(staffMap.values()),
                refillsDueCount,
                totalDistributorPayables,
                payablesDueNext7Days,
                totalCustomerReceivables,
                purchaseCashOutflow,
                purchaseBankOutflow,
                purchaseTotalPaidOutflow,
                netOperatingCashInHand,
                nprCashInDrawer,
                inrCashInDrawer
        );
    }

    private List<InsightsDtos.MarginOpportunityDto> computeMarginOpportunities() {
        List<InventoryDtos.PosSearchItemDto> stocked = inventoryService.searchPosCatalog(null).stream()
                .filter(p -> !p.item().isSaltNotApplicable()
                        && p.totalAvailableBaseUnits() > 0
                        && p.estimatedMarginPercent() != null)
                .toList();

        Map<Set<String>, List<InventoryDtos.PosSearchItemDto>> bySalt = new HashMap<>();
        for (InventoryDtos.PosSearchItemDto pos : stocked) {
            Set<String> sig = CatalogServiceImpl.canonicalSaltSignature(pos.item());
            if (!sig.isEmpty()) {
                bySalt.computeIfAbsent(sig, ignored -> new ArrayList<>()).add(pos);
            }
        }

        List<InsightsDtos.MarginOpportunityDto> opportunities = new ArrayList<>();
        for (List<InventoryDtos.PosSearchItemDto> group : bySalt.values()) {
            if (group.size() < 2) {
                continue;
            }
            group.sort(Comparator.comparing(
                    (InventoryDtos.PosSearchItemDto p) -> p.estimatedMarginPercent() != null ? p.estimatedMarginPercent() : BigDecimal.ZERO
            ));
            InventoryDtos.PosSearchItemDto lowest = group.getFirst();
            InventoryDtos.PosSearchItemDto highest = group.getLast();
            BigDecimal lowM = lowest.estimatedMarginPercent();
            BigDecimal highM = highest.estimatedMarginPercent();
            if (lowM == null || highM == null) {
                continue;
            }
            BigDecimal gain = highM.subtract(lowM).setScale(1, RoundingMode.HALF_UP);
            if (gain.compareTo(new BigDecimal("1.0")) >= 0) {
                CatalogDtos.MedicineItemDto lowItem = lowest.item();
                CatalogDtos.MedicineItemDto highItem = highest.item();
                opportunities.add(new InsightsDtos.MarginOpportunityDto(
                        lowItem.id(),
                        lowItem.brandName(),
                        lowM,
                        highItem.id(),
                        highItem.brandName(),
                        highM,
                        gain,
                        highItem.genericSalt(),
                        highest.totalAvailableBaseUnits()
                ));
            }
        }
        opportunities.sort(Comparator.comparing(InsightsDtos.MarginOpportunityDto::marginGainPercent).reversed());
        return opportunities.stream().limit(15).toList();
    }

    private static InsightsDtos.PaymentBreakdownRowDto buildPaymentRow(
            String mode,
            String label,
            BigDecimal gross,
            BigDecimal refund,
            long txCount,
            BigDecimal denominatorGross
    ) {
        BigDecimal net = gross.subtract(refund).setScale(2, RoundingMode.HALF_UP);
        BigDecimal share = denominatorGross.compareTo(BigDecimal.ZERO) > 0
                ? gross.multiply(HUNDRED).divide(denominatorGross, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        return new InsightsDtos.PaymentBreakdownRowDto(mode, label, gross, refund, net, txCount, share);
    }

    private static BigDecimal scale2(@Nullable BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }
}
