package com.raysi.pharmaflow;

import com.raysi.pharmaflow.backup.adapter.BackupCloudProperties;
import com.raysi.pharmaflow.backup.adapter.S3CompatibleCloudSyncAdapter;
import com.raysi.pharmaflow.backup.port.CloudBackupPort;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantRealtimeEventHub;
import com.raysi.pharmaflow.common.security.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConcurrentLastStripCheckoutIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TenantRealtimeEventHub realtimeEventHub;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Test
    void tenCountersCompetingForLastSingleStripAllowExactlyOneSaleAndPreventNegativeStock() throws Exception {
        String token = loginKenishAdmin();
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        long medId = createMedicine(token, "LAST1-" + suffix, "LastStripTab " + suffix, "Azithromycin 500mg", 10);
        long supplierId = createSupplier(token, "Race Distributor " + suffix);
        long batchId = receivePurchase(token, supplierId, "PO-LAST-" + suffix, medId, "LASTB-" + suffix, 1, new BigDecimal("120.00"));

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflict409Count = new AtomicInteger(0);
        List<String> unexpectedErrors = new ArrayList<>();
        List<Future<?>> futures = new ArrayList<>(threads);

        for (int i = 0; i < threads; i++) {
            final int counterIdx = i + 1;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                String body = """
                        {
                          "customerName": "Walk-in Rush %d",
                          "customerPhone": "",
                          "billDiscountPercent": 0,
                          "notes": "10-counter last-strip stress test",
                          "items": [
                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                          ],
                          "payments": [
                            {"paymentMode": "CASH", "amount": 120.00, "referenceNo": ""}
                          ]
                        }
                        """.formatted(counterIdx, medId);

                MvcResult res = mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", "Counter-" + counterIdx)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn();

                int status = res.getResponse().getStatus();
                if (status == 201) {
                    JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
                    if ("FINALIZED".equals(json.path("status").asString())) {
                        successCount.incrementAndGet();
                    } else {
                        synchronized (unexpectedErrors) {
                            unexpectedErrors.add("Unexpected status payload on 201: " + res.getResponse().getContentAsString());
                        }
                    }
                } else if (status == 409) {
                    JsonNode err = objectMapper.readTree(res.getResponse().getContentAsString());
                    if ("INSUFFICIENT_STOCK".equals(err.path("code").asString())
                            && err.path("details").path("medicineId").asLong() == medId
                            && err.path("details").path("requestedUnits").asLong() == 10L
                            && err.path("details").path("availableUnits").asLong() == 0L) {
                        conflict409Count.incrementAndGet();
                    } else {
                        synchronized (unexpectedErrors) {
                            unexpectedErrors.add("Unexpected 409 payload: " + res.getResponse().getContentAsString());
                        }
                    }
                } else {
                    synchronized (unexpectedErrors) {
                        unexpectedErrors.add("Counter-" + counterIdx + " HTTP " + status + ": " + res.getResponse().getContentAsString());
                    }
                }
                return null;
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflict409Count.get()).isEqualTo(9);

        Long finalBatchAvailable = jdbcTemplate.queryForObject(
                "SELECT base_units_available FROM stock_batches WHERE id = ?",
                Long.class,
                batchId
        );
        assertThat(finalBatchAvailable).isNotNull().isZero();

        Integer finalizedInvoicesForMed = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT sb.id)
                FROM sales_bills sb
                JOIN sales_bill_items sbi ON sbi.bill_id = sb.id
                WHERE sbi.item_id = ?
                  AND sb.status = 'FINALIZED'
                """, Integer.class, medId);
        assertThat(finalizedInvoicesForMed).isEqualTo(1);
    }

    @Test
    void concurrentInverseOrderMultiItemCheckoutsNeverDeadlock() throws Exception {
        String token = loginKenishAdmin();
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        long medA = createMedicine(token, "DLK-A-" + suffix, "DeadlockMedA " + suffix, "SaltA 100mg", 10);
        long medB = createMedicine(token, "DLK-B-" + suffix, "DeadlockMedB " + suffix, "SaltB 200mg", 10);
        long supplierId = createSupplier(token, "Deadlock Supplier " + suffix);
        long batchA = receivePurchase(token, supplierId, "PO-DLA-" + suffix, medA, "DLAB-" + suffix, 20, new BigDecimal("50.00"));
        long batchB = receivePurchase(token, supplierId, "PO-DLB-" + suffix, medB, "DLBB-" + suffix, 20, new BigDecimal("50.00"));

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger completed = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>(threads);

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                long first = (idx % 2 == 0) ? medA : medB;
                long second = (idx % 2 == 0) ? medB : medA;
                String body = """
                        {
                          "customerName": "DeadlockCheck %d",
                          "customerPhone": "",
                          "billDiscountPercent": 0,
                          "notes": "Ordered row lock verification",
                          "items": [
                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0},
                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                          ],
                          "payments": [
                            {"paymentMode": "CASH", "amount": 100.00, "referenceNo": ""}
                          ]
                        }
                        """.formatted(idx, first, second);

                mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", "Counter-" + ((idx % 2) + 1))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isCreated());
                completed.incrementAndGet();
                return null;
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(completed.get()).isEqualTo(10);
        Long remA = jdbcTemplate.queryForObject("SELECT base_units_available FROM stock_batches WHERE id = ?", Long.class, batchA);
        Long remB = jdbcTemplate.queryForObject("SELECT base_units_available FROM stock_batches WHERE id = ?", Long.class, batchB);
        assertThat(remA).isEqualTo(100L);
        assertThat(remB).isEqualTo(100L);
    }

    @Test
    void realtimeSseStreamSupportsQueryTokenAuthAndTigrisLabelConfig() throws Exception {
        String token = loginKenishAdmin();

        mockMvc.perform(get("/api/v1/realtime/stream"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/realtime/stream").param("token", token))
                .andExpect(status().isOk());

        assertThat(realtimeEventHub.activeSubscriberCount(TenantContext.DEFAULT_TENANT_ID))
                .isGreaterThanOrEqualTo(1);

        // Emitting a domain audit event executes cleanly without disrupting active subscribers
        eventPublisher.publishEvent(new AuditLogEvent(
                TenantContext.DEFAULT_TENANT_ID,
                AuditLogEvent.AuditActionType.STOCK_ADJUSTED,
                "StockBatch",
                "1",
                "admin",
                "Counter-1",
                "SSE broadcast check",
                null,
                Map.of("batchId", 1L, "baseUnitsAvailable", 10L)
        ));

        BackupCloudProperties props = new BackupCloudProperties();
        props.getProviders().getS3().setEnabled(true);
        props.getProviders().getS3().setEndpoint("https://t3.storage.dev");
        props.getProviders().getS3().setRegion("auto");
        props.getProviders().getS3().setBucket("pharmaflow-backup-raysi");
        props.getProviders().getS3().setAccessKey("sample-access-key");
        props.getProviders().getS3().setSecretKey("sample-secret-key");

        S3CompatibleCloudSyncAdapter adapter = new S3CompatibleCloudSyncAdapter(props);
        assertThat(adapter.isProviderConfigured(CloudBackupPort.CloudProvider.AWS_S3)).isTrue();
        assertThat(adapter.getConfiguredBucket(CloudBackupPort.CloudProvider.AWS_S3)).isEqualTo("pharmaflow-backup-raysi");
        assertThat(adapter.getConfiguredEndpoint(CloudBackupPort.CloudProvider.AWS_S3)).isEqualTo("https://t3.storage.dev");
    }

    private String loginKenishAdmin() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", "admin");
        body.put("password", "admin123");
        body.put("tenantSlug", "kenish-medico");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("token").asString();
    }

    private long createMedicine(String token, String sku, String brandName, String salt, int unitsPerPack) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "%s",
                                  "barcode": null,
                                  "brandName": "%s",
                                  "genericSalt": "%s",
                                  "manufacturer": "Clinical Labs",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": %d,
                                  "hsnOrCategoryCode": "HSN-3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 10,
                                  "active": true
                                }
                                """.formatted(sku, brandName, salt, unitsPerPack)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private long createSupplier(String token, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "contactPerson", "Distributor Desk",
                                "phone", "+977-9800001122",
                                "taxId", "VAT-991",
                                "address", "Kathmandu"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private long receivePurchase(
            String token,
            long supplierId,
            String invoiceNumber,
            long itemId,
            String batchNumber,
            int packsQty,
            BigDecimal mrpPerPack
    ) throws Exception {
        String payload = """
                {
                  "supplierId": %d,
                  "invoiceNumber": "%s",
                  "invoiceDate": "%s",
                  "notes": "Concurrency test seed",
                  "items": [
                    {
                      "itemId": %d,
                      "batchNumber": "%s",
                      "expiryDate": "%s",
                      "packsQuantity": %d,
                      "freePacksQuantity": 0,
                      "purchaseRatePerPack": 80.00,
                      "mrpPerPack": %s
                    }
                  ]
                }
                """.formatted(
                supplierId,
                invoiceNumber,
                LocalDate.now(),
                itemId,
                batchNumber,
                LocalDate.now().plusMonths(12),
                packsQty,
                mrpPerPack.toPlainString()
        );
        MvcResult res = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("items").get(0).path("batchId").asLong();
    }
}
