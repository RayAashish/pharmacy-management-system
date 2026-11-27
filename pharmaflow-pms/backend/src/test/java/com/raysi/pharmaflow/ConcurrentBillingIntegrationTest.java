package com.raysi.pharmaflow;

import com.raysi.pharmaflow.backup.dto.BackupDtos;
import com.raysi.pharmaflow.backup.service.BackupService;
import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.billing.service.BillingService;
import com.raysi.pharmaflow.billing.model.PaymentMode;
import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.ConcurrencyConflictException;
import com.raysi.pharmaflow.common.exception.InsufficientStockException;
import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.service.ComplianceService;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ConcurrentBillingIntegrationTest {

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private BillingService billingService;

    @Autowired
    private ComplianceService complianceService;

    @Autowired
    private BackupService backupService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long supplierId;

    @BeforeEach
    void setupSecurity() {
        var user = new AuthenticatedUser(1L, "admin", "Dr. Elena Vance", "ADMIN", "Counter-1");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.authorities())
        );
        supplierId = inventoryService.listSuppliers().getFirst().id();
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void concurrentBillingSameBatchPreventsNegativeInventoryAndEnforcesOptimisticLocking() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        CatalogDtos.MedicineItemDto item = catalogService.createMedicine(new CatalogDtos.UpsertMedicineRequest(
                "TST-" + suffix,
                "999" + suffix,
                "ConcurrentTest Tablet " + suffix,
                "Test Salt 500mg",
                "TestLabs",
                DosageForm.TABLET,
                UnitType.STRIP,
                10,
                "HSN-3004",
                new BigDecimal("0.00"),
                DrugSchedule.GENERAL,
                10,
                true
        ));

        // Seed exactly 30 tablets (3 strips of 10) into a single batch.
        inventoryService.recordPurchase(new InventoryDtos.CreatePurchaseInvoiceRequest(
                supplierId,
                "PO-CONC-" + suffix,
                LocalDate.now(),
                "Concurrency test stock",
                List.of(new InventoryDtos.CreatePurchaseLineRequest(
                        item.id(),
                        "BATCH-" + suffix,
                        LocalDate.now().plusDays(180),
                        3,
                        0,
                        new BigDecimal("80.00"),
                        new BigDecimal("100.00")
                ))
        ));

        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                var threadUser = new AuthenticatedUser(3L, "cashier", "Cashier " + idx, "CASHIER", "Counter-" + ((idx % 2) + 1));
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(threadUser, null, threadUser.authorities())
                );
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    BillingDtos.SalesBillDto bill = billingService.finalizeBill(new BillingDtos.FinalizeBillRequest(
                            null,
                            "Customer " + idx,
                            "",
                            BigDecimal.ZERO,
                            "Thread " + idx,
                            null,
                            List.of(new BillingDtos.BillLineRequest(item.id(), null, SellUnitMode.PACK, 1, BigDecimal.ZERO)),
                            List.of(new BillingDtos.PaymentSplitRequest(PaymentMode.CASH, new BigDecimal("100.00"), ""))
                    ));
                    assertThat(bill.status()).isEqualTo(BillStatus.FINALIZED);
                    succeeded.incrementAndGet();
                } catch (InsufficientStockException | ConcurrencyConflictException expected) {
                    rejected.incrementAndGet();
                } finally {
                    SecurityContextHolder.clearContext();
                }
                return null;
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // Exactly 3 threads can obtain 10 tablets each from 30 available; 2 must be rejected cleanly.
        assertThat(succeeded.get()).isEqualTo(3);
        assertThat(rejected.get()).isEqualTo(2);

        List<InventoryDtos.InventoryItemSummaryDto> inv = inventoryService.listInventory("TST-" + suffix, null, null);
        assertThat(inv).hasSize(1);
        assertThat(inv.getFirst().totalAvailableBaseUnits()).isZero();
        InventoryDtos.StockBatchDto batch = inv.getFirst().batches().getFirst();
        assertThat(batch.baseUnitsAvailable()).isZero();
        assertThat(batch.version()).isGreaterThanOrEqualTo(3L);
    }

    @Test
    void concurrentMultiBatchFefoSpilloverMaintainsExactInventory() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        CatalogDtos.MedicineItemDto item = catalogService.createMedicine(new CatalogDtos.UpsertMedicineRequest(
                "FEFO-" + suffix,
                null,
                "FEFO Multibatch " + suffix,
                "Amoxicillin 500mg",
                "TestLabs",
                DosageForm.CAPSULE,
                UnitType.STRIP,
                10,
                "HSN-3004",
                new BigDecimal("0.00"),
                DrugSchedule.GENERAL,
                10,
                true
        ));

        // Batch A: 10 caps expiring in 15 days (near-expiry FEFO priority)
        // Batch B: 30 caps expiring in 240 days
        inventoryService.recordPurchase(new InventoryDtos.CreatePurchaseInvoiceRequest(
                supplierId,
                "PO-FEFO-" + suffix,
                LocalDate.now(),
                "Multi-batch FEFO test",
                List.of(
                        new InventoryDtos.CreatePurchaseLineRequest(
                                item.id(), "EARLY-" + suffix, LocalDate.now().plusDays(15),
                                1, 0, new BigDecimal("70.00"), new BigDecimal("100.00")
                        ),
                        new InventoryDtos.CreatePurchaseLineRequest(
                                item.id(), "LATER-" + suffix, LocalDate.now().plusDays(240),
                                3, 0, new BigDecimal("75.00"), new BigDecimal("100.00")
                        )
                )
        ));

        // 5 threads simultaneously buy 4 loose capsules each = 20 capsules total out of 40 available.
        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                var threadUser = new AuthenticatedUser(2L, "pharmacist", "Pharmacist", "PHARMACIST", "Counter-1");
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(threadUser, null, threadUser.authorities())
                );
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    BillingDtos.SalesBillDto bill = billingService.finalizeBill(new BillingDtos.FinalizeBillRequest(
                            null,
                            "Patient " + idx,
                            "",
                            BigDecimal.ZERO,
                            "FEFO loose capsules",
                            null,
                            List.of(new BillingDtos.BillLineRequest(item.id(), null, SellUnitMode.BASE_UNIT, 4, BigDecimal.ZERO)),
                            List.of(new BillingDtos.PaymentSplitRequest(PaymentMode.CASH, new BigDecimal("40.00"), ""))
                    ));
                    assertThat(bill.grandTotal()).isEqualByComparingTo("40.00");
                    succeeded.incrementAndGet();
                } finally {
                    SecurityContextHolder.clearContext();
                }
                return null;
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(succeeded.get()).isEqualTo(5);

        InventoryDtos.InventoryItemSummaryDto summary = inventoryService.listInventory("FEFO-" + suffix, null, null).getFirst();
        assertThat(summary.totalAvailableBaseUnits()).isEqualTo(20L);
        // Earliest batch MUST be fully exhausted (0) before LATER batch is touched (20 left out of 30)
        InventoryDtos.StockBatchDto early = summary.batches().stream()
                .filter(b -> b.batchNumber().equals("EARLY-" + suffix))
                .findFirst().orElseThrow();
        InventoryDtos.StockBatchDto later = summary.batches().stream()
                .filter(b -> b.batchNumber().equals("LATER-" + suffix))
                .findFirst().orElseThrow();
        assertThat(early.baseUnitsAvailable()).isZero();
        assertThat(later.baseUnitsAvailable()).isEqualTo(20L);
    }

    @Test
    void expiredBatchIsBlockedAndControlledDrugRequiresPatientDetailsAndVoidRestoresStock() {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        CatalogDtos.MedicineItemDto item = catalogService.createMedicine(new CatalogDtos.UpsertMedicineRequest(
                "EXP-" + suffix,
                null,
                "Controlled Expiry Test " + suffix,
                "Clonazepam 0.5mg",
                "Helix",
                DosageForm.TABLET,
                UnitType.STRIP,
                10,
                "HSN-3004",
                new BigDecimal("13.00"),
                DrugSchedule.CONTROLLED_PSYCHOTROPIC,
                10,
                true
        ));

        // Insert an expired batch (expiry_date = CURRENT_DATE) directly to simulate aged stock on shelf
        Long expiredBatchId = jdbcTemplate.queryForObject(
                """
                INSERT INTO stock_batches (item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
                    base_units_available, initial_base_units, units_per_pack_snapshot, version)
                VALUES (?, ?, CURRENT_DATE, 50.00, 35.00, 20, 20, 10, 0) RETURNING id
                """,
                Long.class,
                item.id(),
                "EXP-" + suffix
        );

        // Add a valid non-expired batch too
        inventoryService.recordPurchase(new InventoryDtos.CreatePurchaseInvoiceRequest(
                supplierId,
                "PO-CTRL-" + suffix,
                LocalDate.now(),
                "Valid controlled stock",
                List.of(new InventoryDtos.CreatePurchaseLineRequest(
                        item.id(), "VAL-" + suffix, LocalDate.now().plusDays(200),
                        2, 0, new BigDecimal("35.00"), new BigDecimal("50.00")
                ))
        ));

        var patientDetails = new ComplianceDtos.ControlledPatientDetails(
                "Jane Doe", 42, "Female", "+1-555-901-2233", "12 Oak St", "Dr. Alan Grant", "REG-9012"
        );

        // Manual override onto expired batch must be blocked
        assertThatThrownBy(() -> billingService.finalizeBill(new BillingDtos.FinalizeBillRequest(
                null, "Jane Doe", "", BigDecimal.ZERO, "", patientDetails,
                List.of(new BillingDtos.BillLineRequest(item.id(), expiredBatchId, SellUnitMode.BASE_UNIT, 5, BigDecimal.ZERO)),
                List.of(new BillingDtos.PaymentSplitRequest(PaymentMode.CASH, new BigDecimal("50.00"), ""))
        ))).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("expired");

        // Controlled item without patient details must be blocked before stock deduction
        assertThatThrownBy(() -> billingService.finalizeBill(new BillingDtos.FinalizeBillRequest(
                null, "Jane Doe", "", BigDecimal.ZERO, "", null,
                List.of(new BillingDtos.BillLineRequest(item.id(), null, SellUnitMode.BASE_UNIT, 4, BigDecimal.ZERO)),
                List.of(new BillingDtos.PaymentSplitRequest(PaymentMode.CASH, new BigDecimal("50.00"), ""))
        ))).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("mandatory");

        // Finalize 3 loose tablets (50.00 * 3 / 10 = 15.00 + 13% tax = 16.95)
        BillingDtos.SalesBillDto finalized = billingService.finalizeBill(new BillingDtos.FinalizeBillRequest(
                null, "Jane Doe", "+1-555-901-2233", BigDecimal.ZERO, "Verified Rx", patientDetails,
                List.of(new BillingDtos.BillLineRequest(item.id(), null, SellUnitMode.BASE_UNIT, 3, BigDecimal.ZERO)),
                List.of(new BillingDtos.PaymentSplitRequest(PaymentMode.CASH, new BigDecimal("20.00"), ""))
        ));

        assertThat(finalized.invoiceNumber()).startsWith("INV-");
        assertThat(finalized.taxableAmount()).isEqualByComparingTo("15.00");
        assertThat(finalized.taxAmount()).isEqualByComparingTo("1.95");
        assertThat(finalized.grandTotal()).isEqualByComparingTo("16.95");
        assertThat(finalized.changeAmount()).isEqualByComparingTo("3.05");
        assertThat(finalized.items().getFirst().batchNumber()).isEqualTo("VAL-" + suffix);

        // Verify Controlled Drug Register recorded it
        List<ComplianceDtos.ControlledDrugEntryDto> register = complianceService.searchControlledRegister(
                finalized.invoiceNumber(), null, null
        );
        assertThat(register).hasSize(1);
        assertThat(register.getFirst().status()).isEqualTo("DISPENSED");
        assertThat(register.getFirst().quantityDispensedBaseUnits()).isEqualTo(3L);

        // Void the bill and verify stock + controlled register + audit log
        BillingDtos.SalesBillDto voided = billingService.voidBill(
                finalized.id(), new BillingDtos.VoidBillRequest("Prescriber changed dosage strength")
        );
        assertThat(voided.status()).isEqualTo(BillStatus.VOIDED);

        InventoryDtos.InventoryItemSummaryDto afterVoid = inventoryService.listInventory("EXP-" + suffix, null, null).getFirst();
        assertThat(afterVoid.totalAvailableBaseUnits()).isEqualTo(20L); // Valid batch restored from 17 back to 20

        List<ComplianceDtos.ControlledDrugEntryDto> registerAfterVoid = complianceService.searchControlledRegister(
                finalized.invoiceNumber(), null, null
        );
        assertThat(registerAfterVoid.getFirst().status()).isEqualTo("VOIDED");

        List<ComplianceDtos.AuditLogDto> logs = complianceService.listAuditLogs(
                AuditLogEvent.AuditActionType.BILL_VOIDED, finalized.invoiceNumber()
        );
        assertThat(logs).isNotEmpty();
    }

    @Test
    void localSnapshotBackupCreatesVerifiedChecksumSnapshot() {
        BackupDtos.BackupHistoryDto backup = backupService.triggerBackup("Automated test snapshot");
        assertThat(backup.status()).isEqualTo("COMPLETED");
        assertThat(backup.fileSizeBytes()).isGreaterThan(0L);
        assertThat(backup.sha256Checksum()).hasSize(64);
        assertThat(backupService.loadSnapshotFile(backup.id()).resource().exists()).isTrue();
    }
}
