package com.raysi.pharmaflow;

import com.raysi.pharmaflow.customer.service.CustomerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EnterpriseUpgradesV2IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CustomerService customerService;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void customerUpdateRevisionHistorySoftDeleteRestoreAndPurge() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String phone = "+977-98" + Math.abs(UUID.randomUUID().hashCode() % 100000000);

        // 1. Create Customer
        MvcResult createRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Aarav Sharma",
                                  "phone": "%s",
                                  "address": "Biratnagar Ward 4",
                                  "creditLimit": 5000.00,
                                  "chronicNotes": "Hypertension stage 1"
                                }
                                """.formatted(phone)))
                .andExpect(status().isCreated())
                .andReturn();
        long customerId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asLong();

        // 2. Update Profile and verify immutable field diffs
        mockMvc.perform(put("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Aarav Prasad Sharma",
                                  "phone": "%s",
                                  "address": "Biratnagar Ward 8",
                                  "creditLimit": 8500.00,
                                  "chronicNotes": "Hypertension + Type 2 Diabetes"
                                }
                                """.formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Aarav Prasad Sharma"))
                .andExpect(jsonPath("$.creditLimit").value(8500.0));

        MvcResult histRes = mockMvc.perform(get("/api/v1/customers/" + customerId + "/history")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode history = objectMapper.readTree(histRes.getResponse().getContentAsString());
        assertThat(history.isArray()).isTrue();
        assertThat(history.size()).isGreaterThanOrEqualTo(2);
        boolean foundUpdateDiffs = false;
        for (JsonNode rev : history) {
            if ("UPDATED".equals(rev.get("actionType").asString())) {
                String diffsStr = rev.get("fieldDiffs").toString();
                if (diffsStr.contains("Aarav Sharma")
                        && diffsStr.contains("Aarav Prasad Sharma")
                        && diffsStr.contains("5000")
                        && diffsStr.contains("8500")) {
                    foundUpdateDiffs = true;
                }
            }
        }
        assertThat(foundUpdateDiffs).isTrue();

        // 3. Give customer an open Khata credit balance via POS CREDIT bill
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        long itemId = createTestMedicine(
                adminToken,
                "KHATA-" + suffix,
                "KhataMed " + suffix,
                false,
                "[{\"saltName\":\"Metformin\",\"strength\":\"500mg\"}]",
                null
        );
        long supplierId = createSupplier(adminToken, "Khata Supplier " + suffix);
        recordPurchase(adminToken, supplierId, "K-INV-" + suffix, itemId, "KB-" + suffix,
                LocalDate.now().plusMonths(12), 10, new BigDecimal("50.00"), new BigDecimal("100.00"));

        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Aarav Prasad Sharma",
                                  "customerPhone": "%s",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CREDIT_ACCOUNT", "amount": 100.00, "referenceNo": "KH"}]
                                }
                                """.formatted(customerId, phone, itemId)))
                .andExpect(status().isCreated());

        // 4. Deleting ANY customer with open credit (> 0) must be strictly blocked even with adminOverride=true
        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"\",\"adminOverride\":false,\"currentPassword\":\"admin123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_CREDIT"));

        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Attempting override delete with pending due\",\"adminOverride\":true,\"currentPassword\":\"admin123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_CREDIT"));

        // Verify ledger recorded KHATA_DEBIT and settle full $100.00 Khata balance
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.creditBalance").value(100.0))
                .andExpect(jsonPath("$.repayments[0].transactionType").value("KHATA_DEBIT"));

        mockMvc.perform(post("/api/v1/customers/" + customerId + "/repayments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 100.00,
                                  "paymentMode": "CASH",
                                  "referenceNo": "SETTLE-1",
                                  "note": "Settled before archiving"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionType").value("REPAYMENT"))
                .andExpect(jsonPath("$.amount").value(100.0));

        // 5a. Deleting with missing or wrong currentPassword fails 401 INVALID_PASSWORD
        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"No password supplied\",\"adminOverride\":false}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Wrong password\",\"adminOverride\":false,\"currentPassword\":\"wrongpass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        // 5b. Soft delete with valid currentPassword moves 0-balance customer into 90-day vault
        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Duplicate patient chart merged\",\"adminOverride\":false,\"currentPassword\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isNotEmpty())
                .andExpect(jsonPath("$.daysUntilPurge").isNumber());

        // Active directory hides soft-deleted customer; deleted vault lists it
        String activeBody = mockMvc.perform(get("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(activeBody).doesNotContain("Aarav Prasad Sharma");

        String deletedBody = mockMvc.perform(get("/api/v1/customers/deleted")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(deletedBody).contains("Aarav Prasad Sharma");

        // 6. Restore brings customer back to active directory
        mockMvc.perform(post("/api/v1/customers/" + customerId + "/restore")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        // 7. Create disposable 0-balance customer, soft-delete, backdate purge_after & run cleanup job
        MvcResult dispRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Expired Vault Patient %s",
                                  "phone": "+977-9899%s",
                                  "creditLimit": 1000.00
                                }
                                """.formatted(suffix, String.valueOf(Math.abs(suffix.hashCode()) % 99999))))
                .andExpect(status().isCreated())
                .andReturn();
        long dispId = objectMapper.readTree(dispRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(delete("/api/v1/customers/" + dispId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Purge test\",\"adminOverride\":false,\"currentPassword\":\"admin123\"}"))
                .andExpect(status().isOk());

        jdbcTemplate.update(
                "UPDATE customers SET purge_after = NOW() - INTERVAL '1 day' WHERE id = ?",
                dispId
        );
        int purgedCount = customerService.purgeExpiredSoftDeletedCustomers();
        assertThat(purgedCount).isGreaterThanOrEqualTo(1);
        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM customers WHERE id = ?",
                Integer.class,
                dispId
        );
        assertThat(remaining).isZero();
    }

    @Test
    void multiSaltCombinationsNotApplicableAndCanonicalSubstitutes() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String salt1 = "AmoxTest" + sfx;
        String salt2 = "ClavTest" + sfx;

        long supplierId = createSupplier(adminToken, "Salt Supplier " + sfx);

        // Brand A & Brand B have identical multi-salt components in swapped order
        long brandA = createTestMedicine(
                adminToken,
                "SALT-A-" + sfx,
                "BrandA-" + sfx,
                false,
                "[{\"saltName\":\"" + salt1 + "\",\"strength\":\"500mg\"},{\"saltName\":\"" + salt2 + "\",\"strength\":\"125mg\"}]",
                null
        );
        long brandB = createTestMedicine(
                adminToken,
                "SALT-B-" + sfx,
                "BrandB-" + sfx,
                false,
                "[{\"saltName\":\"" + salt2 + "\",\"strength\":\"125mg\"},{\"saltName\":\"" + salt1 + "\",\"strength\":\"500mg\"}]",
                null
        );

        // Two N/A surgical items must NOT match each other as substitutes
        long bandageA = createTestMedicine(adminToken, "SURG-A-" + sfx, "Crepe Bandage " + sfx, true, "[]", null);
        long bandageB = createTestMedicine(adminToken, "SURG-B-" + sfx, "Cotton Gauze " + sfx, true, "[]", null);

        // Stock Brand A with 40% profit margin, Brand B with 15% profit margin
        recordPurchase(adminToken, supplierId, "SA-" + sfx, brandA, "BA-" + sfx, LocalDate.now().plusMonths(12),
                5, new BigDecimal("60.00"), new BigDecimal("100.00"));
        recordPurchase(adminToken, supplierId, "SB-" + sfx, brandB, "BB-" + sfx, LocalDate.now().plusMonths(12),
                5, new BigDecimal("85.00"), new BigDecimal("100.00"));
        recordPurchase(adminToken, supplierId, "SC-" + sfx, bandageA, "BC-" + sfx, LocalDate.now().plusMonths(12),
                5, new BigDecimal("20.00"), new BigDecimal("35.00"));
        recordPurchase(adminToken, supplierId, "SD-" + sfx, bandageB, "BD-" + sfx, LocalDate.now().plusMonths(12),
                5, new BigDecimal("15.00"), new BigDecimal("30.00"));

        // Verify /api/v1/catalog/salts contains our salts
        String saltsJson = mockMvc.perform(get("/api/v1/catalog/salts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(saltsJson).contains(salt1).contains(salt2);

        // Querying substitutes for lower-margin Brand B returns higher-margin Brand A with margin %
        MvcResult subsRes = mockMvc.perform(get("/api/v1/inventory/substitutes?itemId=" + brandB)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode subs = objectMapper.readTree(subsRes.getResponse().getContentAsString());
        assertThat(subs.size()).isEqualTo(1);
        assertThat(subs.get(0).get("item").get("id").asLong()).isEqualTo(brandA);
        assertThat(subs.get(0).get("estimatedMarginPercent").asDouble()).isCloseTo(40.0, org.assertj.core.data.Offset.offset(0.1));

        // Querying substitutes for N/A surgical item must return empty array
        mockMvc.perform(get("/api/v1/inventory/substitutes?itemId=" + bandageA)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void courseDurationEarlyRefillAlertsAndWhatsappReminderTracking() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String phone = "+977-981" + Math.abs(UUID.randomUUID().hashCode() % 10000000);

        long chronicMedId = createTestMedicine(
                adminToken,
                "REFILL-" + sfx,
                "Telma-H " + sfx,
                false,
                "[{\"saltName\":\"Telmisartan\",\"strength\":\"40mg\"}]",
                15
        );
        long supplierId = createSupplier(adminToken, "Chronic Supplier " + sfx);
        recordPurchase(adminToken, supplierId, "RF-INV-" + sfx, chronicMedId, "RF-B-" + sfx,
                LocalDate.now().plusMonths(12), 10, new BigDecimal("70.00"), new BigDecimal("110.00"));

        MvcResult custRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Bimala Koirala %s",
                                  "phone": "%s",
                                  "chronicNotes": "BP daily 1 tab"
                                }
                                """.formatted(sfx, phone)))
                .andExpect(status().isCreated())
                .andReturn();
        long customerId = objectMapper.readTree(custRes.getResponse().getContentAsString()).get("id").asLong();

        // Finalize sale with line-level courseDays=2 (within 3-day early alert window)
        MvcResult billRes = mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Bimala Koirala %s",
                                  "customerPhone": "%s",
                                  "items": [
                                    {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0, "courseDays": 2}
                                  ],
                                  "payments": [{"paymentMode": "CASH", "amount": 110.00, "referenceNo": ""}]
                                }
                                """.formatted(customerId, sfx, phone, chronicMedId)))
                .andExpect(status().isCreated())
                .andReturn();
        long billItemId = objectMapper.readTree(billRes.getResponse().getContentAsString())
                .get("items").get(0).get("id").asLong();

        // Refills due query detects billItemId with daysUntilDue == 2
        MvcResult refillsRes = mockMvc.perform(get("/api/v1/customers/refills/due?windowDays=3&overdueDays=7")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode refills = objectMapper.readTree(refillsRes.getResponse().getContentAsString());
        JsonNode matchedAlert = null;
        for (JsonNode r : refills) {
            if (r.get("billItemId").asLong() == billItemId) {
                matchedAlert = r;
                break;
            }
        }
        assertThat(matchedAlert).isNotNull();
        assertThat(matchedAlert.get("courseDays").asInt()).isEqualTo(2);
        assertThat(matchedAlert.get("daysUntilDue").asInt()).isEqualTo(2);

        // Log WhatsApp reminder & check wa.me URL
        mockMvc.perform(post("/api/v1/customers/refills/" + billItemId + "/remind")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"MANUAL_WHATSAPP_DEEPLINK\",\"messageText\":\"Please refill Telma-H\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("MANUAL_WHATSAPP_DEEPLINK"))
                .andExpect(jsonPath("$.whatsappUrl").value(org.hamcrest.Matchers.startsWith("https://wa.me/")));

        // Channels registry includes WhatsApp deep link, WhatsApp Cloud API stub & Twilio SMS stub
        String channelsJson = mockMvc.perform(get("/api/v1/customers/refills/channels")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(channelsJson)
                .contains("MANUAL_WHATSAPP_DEEPLINK")
                .contains("WHATSAPP_CLOUD_API")
                .contains("TWILIO_SMS");
    }

    @Test
    void businessAndFinanceInsightsPaymentMathProfitExpiryAndLeakage() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String cashierToken = loginWithPin("cashier", "3333", "kenish-medico", "Counter-1");

        // RBAC guard: Cashier forbidden from finance insights
        mockMvc.perform(get("/api/v1/insights/overview?preset=TODAY")
                        .header("Authorization", "Bearer " + cashierToken))
                .andExpect(status().isForbidden());

        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        long supplierId = createSupplier(adminToken, "Insights Sup " + sfx);
        long medId = createTestMedicine(adminToken, "INS-" + sfx, "InsightMed " + sfx,
                false, "[{\"saltName\":\"InsightSalt\",\"strength\":\"100mg\"}]", null);

        // Batch 1 at 100.00 MRP 200.00; Batch 2 near-expiry with rate hike 100.00 -> 130.00 (+30%)
        recordPurchase(adminToken, supplierId, "IP1-" + sfx, medId, "IB1-" + sfx,
                LocalDate.now().plusDays(25), 4, new BigDecimal("100.00"), new BigDecimal("200.00"));
        recordPurchase(adminToken, supplierId, "IP2-" + sfx, medId, "IB2-" + sfx,
                LocalDate.now().plusMonths(10), 4, new BigDecimal("130.00"), new BigDecimal("200.00"));

        JsonNode before = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/insights/overview?preset=TODAY")
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );

        // Bill 1: 1 pack (200.00), over-tendered CASH 500.00 -> must credit 200.00 net cash, NOT 500.00
        MvcResult cashBill = mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Cash Patient",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CASH", "amount": 500.00, "referenceNo": ""}]
                                }
                                """.formatted(medId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode cashBillNode = objectMapper.readTree(cashBill.getResponse().getContentAsString());
        long cashBillId = cashBillNode.get("id").asLong();
        long cashBillItemId = cashBillNode.get("items").get(0).get("id").asLong();
        long cashBatchId = cashBillNode.get("items").get(0).get("batchId").asLong();

        // Bill 2: 1 pack (200.00) paid split CARD 80.00 + QR_DIGITAL 120.00
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Digital Patient",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [
                                    {"paymentMode": "CARD", "amount": 80.00, "referenceNo": "CRD1"},
                                    {"paymentMode": "QR_DIGITAL", "amount": 120.00, "referenceNo": "QR1"}
                                  ]
                                }
                                """.formatted(medId)))
                .andExpect(status().isCreated());

        // Partial cash sales return on 2 base units (200/10 * 2 = 40.00 cash refund)
        mockMvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalBillId": %d,
                                  "returnReason": "EXCESS_QUANTITY",
                                  "refundMode": "CASH",
                                  "items": [
                                    {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 2, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                  ]
                                }
                                """.formatted(cashBillId, cashBillItemId, medId, cashBatchId)))
                .andExpect(status().isCreated());

        // Credit sale + partial cash Khata repayment (200.00 CREDIT, 50.00 CASH repayment)
        MvcResult custRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Khata Insight " + sfx + "\",\"creditLimit\":5000.00}"))
                .andExpect(status().isCreated())
                .andReturn();
        long custId = objectMapper.readTree(custRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Khata Insight %s",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CREDIT_ACCOUNT", "amount": 200.00, "referenceNo": "KH1"}]
                                }
                                """.formatted(custId, sfx, medId)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/customers/" + custId + "/repayments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":50.00,\"paymentMode\":\"CASH\",\"referenceNo\":\"RCP1\",\"notes\":\"Partial cash\"}"))
                .andExpect(status().isCreated());

        JsonNode after = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/insights/overview?preset=TODAY")
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );

        // cashSalesNet = 200.00 cash sale (after ignoring 300.00 change) - 40.00 cash refund = 160.00
        assertThat(dec(after, "cashSalesNet").subtract(dec(before, "cashSalesNet")))
                .isEqualByComparingTo("160.00");
        assertThat(dec(after, "cardSalesNet").subtract(dec(before, "cardSalesNet")))
                .isEqualByComparingTo("80.00");
        assertThat(dec(after, "qrDigitalSalesNet").subtract(dec(before, "qrDigitalSalesNet")))
                .isEqualByComparingTo("120.00");
        assertThat(dec(after, "creditIssued").subtract(dec(before, "creditIssued")))
                .isEqualByComparingTo("200.00");
        assertThat(dec(after, "khataCashCollected").subtract(dec(before, "khataCashCollected")))
                .isEqualByComparingTo("50.00");
        assertThat(dec(after, "cashRefunds").subtract(dec(before, "cashRefunds")))
                .isEqualByComparingTo("40.00");
        // netCashInHand delta = +200.00 (cash sale) + 50.00 (khata cash) - 40.00 (cash refund) = 210.00
        assertThat(dec(after, "netCashInHand").subtract(dec(before, "netCashInHand")))
                .isEqualByComparingTo("210.00");
        // bankDigitalSettlement delta = +80.00 (card) + 120.00 (qr) = 200.00
        assertThat(dec(after, "bankDigitalSettlement").subtract(dec(before, "bankDigitalSettlement")))
                .isEqualByComparingTo("200.00");

        assertThat(after.get("rateHikeAlerts").toString()).contains("InsightMed " + sfx);
        assertThat(after.get("topExpiringBatches").toString()).contains("IB1-" + sfx);
        assertThat(after.get("staffLeakage").toString()).contains("admin");
    }

    @Test
    void passwordProtectedStoreSettingsUpdateAndAuditLog() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String cashierToken = loginWithPin("cashier", "3333", "kenish-medico", "Counter-1");

        JsonNode original = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/settings")
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );

        String originalName = original.get("storeName").asString();
        String newName = originalName + " Verified";

        // Cashier forbidden
        mockMvc.perform(put("/api/v1/tenant/settings")
                        .header("Authorization", "Bearer " + cashierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSettingsJson(original, newName, true, "admin123")))
                .andExpect(status().isForbidden());

        // Missing or wrong Admin currentPassword must fail without changing settings
        mockMvc.perform(put("/api/v1/tenant/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSettingsJson(original, newName, true, "wrong-password")))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.code").value("INVALID_ADMIN_PASSWORD"));

        mockMvc.perform(put("/api/v1/tenant/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSettingsJson(original, newName, true, null)))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.code").value("INVALID_ADMIN_PASSWORD"));

        // Verify credentials endpoint + valid password save succeeds and logs audit event
        mockMvc.perform(post("/api/v1/auth/verify-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        mockMvc.perform(put("/api/v1/tenant/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSettingsJson(original, newName, true, "admin123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeName").value(newName))
                .andExpect(jsonPath("$.autoRefillRemindersEnabled").value(true));

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action_type = 'STORE_PROFILE_UPDATED'",
                Integer.class
        );
        assertThat(auditCount).isGreaterThanOrEqualTo(1);

        // Restore original store name cleanly so shared tests remain unaffected
        mockMvc.perform(put("/api/v1/tenant/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSettingsJson(
                                original,
                                originalName,
                                original.path("autoRefillRemindersEnabled").asBoolean(false),
                                "admin123"
                        )))
                .andExpect(status().isOk());
    }

    @Test
    void khataAutoDebitPartialPaymentWalkInGuardrailAndCreditLimit() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String phone = "98765" + String.format("%05d", Math.abs(sfx.hashCode()) % 100000);

        long itemId = createTestMedicine(
                adminToken,
                "KA-" + sfx,
                "KhataAutoMed " + sfx,
                false,
                "[{\"saltName\":\"Glimepiride\",\"strength\":\"2mg\"}]",
                null
        );
        long supplierId = createSupplier(adminToken, "Khata Auto Sup " + sfx);
        recordPurchase(adminToken, supplierId, "KA-INV-" + sfx, itemId, "KAB-" + sfx,
                LocalDate.now().plusMonths(12), 10, new BigDecimal("60.00"), new BigDecimal("100.00"));

        // 1. Walk-in customer strictly rejected on partial payment or CREDIT_ACCOUNT
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": null,
                                  "customerName": "Walk-in Customer",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CASH", "amount": 50.00}]
                                }
                                """.formatted(itemId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WALKIN_CREDIT_NOT_ALLOWED"));

        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": null,
                                  "customerName": "Walk-in Customer",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CREDIT_ACCOUNT", "amount": 100.00}]
                                }
                                """.formatted(itemId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WALKIN_CREDIT_NOT_ALLOWED"));

        // 2. Register KYC customer with +91 country code, NATIONAL_ID_CARD doc, and Credit Limit 150.00
        MvcResult custRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Sita Devi %s",
                                  "phone": "%s",
                                  "phoneCountryCode": "+91",
                                  "idDocumentType": "NATIONAL_ID_CARD",
                                  "idDocumentNumber": "ABCDE1234F",
                                  "creditLimit": 150.00
                                }
                                """.formatted(sfx, phone)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneCountryCode").value("+91"))
                .andExpect(jsonPath("$.idDocumentType").value("NATIONAL_ID_CARD"))
                .andExpect(jsonPath("$.idDocumentNumber").value("ABCDE1234F"))
                .andReturn();
        long customerId = objectMapper.readTree(custRes.getResponse().getContentAsString()).get("id").asLong();

        // 3. Registered customer pays $40 cash on $100 bill -> $60 remainder auto-debits Khata & appends CREDIT_ACCOUNT split
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Sita Devi %s",
                                  "customerPhone": "%s",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CASH", "amount": 40.00}]
                                }
                                """.formatted(customerId, sfx, phone, itemId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value(100.0))
                .andExpect(jsonPath("$.paidAmount").value(40.0))
                .andExpect(jsonPath("$.payments[1].paymentMode").value("CREDIT_ACCOUNT"))
                .andExpect(jsonPath("$.payments[1].amount").value(60.0));

        mockMvc.perform(get("/api/v1/customers/" + customerId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.creditBalance").value(60.0))
                .andExpect(jsonPath("$.repayments[0].transactionType").value("KHATA_DEBIT"))
                .andExpect(jsonPath("$.repayments[0].amount").value(60.0));

        // 4. Attempting another $100 unpaid credit bill ($60 + $100 = $160 > $150 limit) must reject 409 CREDIT_LIMIT_EXCEEDED
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Sita Devi %s",
                                  "customerPhone": "%s",
                                  "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                  "payments": [{"paymentMode": "CREDIT_ACCOUNT", "amount": 100.00}]
                                }
                                """.formatted(customerId, sfx, phone, itemId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREDIT_LIMIT_EXCEEDED"));
    }

    @Test
    void customerPaginatedInvoicesLimitFiveAndSearch() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String phone = "98123" + String.format("%05d", Math.abs(sfx.hashCode()) % 100000);

        long itemId = createTestMedicine(
                adminToken,
                "PAG-" + sfx,
                "PagedMed " + sfx,
                false,
                "[{\"saltName\":\"Atorvastatin\",\"strength\":\"10mg\"}]",
                null
        );
        long supplierId = createSupplier(adminToken, "Paginated Sup " + sfx);
        recordPurchase(adminToken, supplierId, "PG-INV-" + sfx, itemId, "PGB-" + sfx,
                LocalDate.now().plusMonths(12), 20, new BigDecimal("20.00"), new BigDecimal("50.00"));

        MvcResult custRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Paginated Patient %s",
                                  "phone": "%s",
                                  "phoneCountryCode": "+977"
                                }
                                """.formatted(sfx, phone)))
                .andExpect(status().isCreated())
                .andReturn();
        long customerId = objectMapper.readTree(custRes.getResponse().getContentAsString()).get("id").asLong();

        String thirdInvoiceNumber = "";
        for (int i = 1; i <= 7; i++) {
            MvcResult res = mockMvc.perform(post("/api/v1/bills/finalize")
                            .header("Authorization", "Bearer " + adminToken)
                            .header("X-Terminal-Code", "Counter-1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": %d,
                                      "customerName": "Paginated Patient %s",
                                      "customerPhone": "%s",
                                      "items": [{"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}],
                                      "payments": [{"paymentMode": "CASH", "amount": 50.00}]
                                    }
                                    """.formatted(customerId, sfx, phone, itemId)))
                    .andExpect(status().isCreated())
                    .andReturn();
            if (i == 3) {
                thirdInvoiceNumber = objectMapper.readTree(res.getResponse().getContentAsString())
                        .get("invoiceNumber").asString();
            }
        }

        // Ledger bounds preview strictly to latest 5 while reporting totalInvoiceCount=7
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalInvoiceCount").value(7))
                .andExpect(jsonPath("$.invoices.length()").value(5));

        // Paginated endpoint serves page 0 (5 rows), page 1 (2 rows), and invoice search
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/invoices?page=0&size=5")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(7))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(get("/api/v1/customers/" + customerId + "/invoices?page=1&size=5")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.hasNext").value(false));

        mockMvc.perform(get("/api/v1/customers/" + customerId + "/invoices?page=0&size=5&q=" + thirdInvoiceNumber)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].invoiceNumber").value(thirdInvoiceNumber));
    }

    @Test
    void customCountryCodesAndCustomKycDocumentTypesPersistence() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        // 1. Custom Japanese dial code (+81) + Custom KYC ID Document Type ("OCI Card")
        MvcResult jpRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Kenji Takahashi %s",
                                  "phone": "90123456%02d",
                                  "phoneCountryCode": "+81",
                                  "idDocumentType": "OCI Card",
                                  "idDocumentNumber": "OCI-JP-9921"
                                }
                                """.formatted(sfx, Math.abs(sfx.hashCode()) % 100)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneCountryCode").value("+81"))
                .andExpect(jsonPath("$.idDocumentType").value("OCI Card"))
                .andExpect(jsonPath("$.idDocumentNumber").value("OCI-JP-9921"))
                .andReturn();
        long custId = objectMapper.readTree(jpRes.getResponse().getContentAsString()).get("id").asLong();

        // 2. Update to UAE (+971) & Indian AADHAAR KYC format cleanly
        mockMvc.perform(put("/api/v1/customers/" + custId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Kenji Takahashi %s",
                                  "phone": "50123456%02d",
                                  "phoneCountryCode": "+971",
                                  "idDocumentType": "AADHAAR",
                                  "idDocumentNumber": "4829 1037 4920"
                                }
                                """.formatted(sfx, Math.abs(sfx.hashCode()) % 100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneCountryCode").value("+971"))
                .andExpect(jsonPath("$.idDocumentType").value("AADHAAR"))
                .andExpect(jsonPath("$.idDocumentNumber").value("4829 1037 4920"));

        // 3. Built-in PAN_CARD also works cleanly alongside invalid dial code rejection
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Arjun Mehta %s",
                                  "phone": "98111122%02d",
                                  "phoneCountryCode": "+91",
                                  "idDocumentType": "PAN_CARD",
                                  "idDocumentNumber": "ABCDE1234F"
                                }
                                """.formatted(sfx, Math.abs(sfx.hashCode()) % 100)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idDocumentType").value("PAN_CARD"));

        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "BadDial %s",
                                  "phone": "9800001122",
                                  "phoneCountryCode": "INVALID"
                                }
                                """.formatted(sfx)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_COUNTRY_CODE"));
    }

    @Test
    void idempotentOfflineBatchReplayAndPeerReconciliation() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String offlinePhone = "55123" + String.format("%05d", Math.abs(sfx.hashCode()) % 100000);

        long itemId = createTestMedicine(
                adminToken,
                "SYNC-" + sfx,
                "SyncMed " + sfx,
                false,
                "[{\"saltName\":\"Azithromycin\",\"strength\":\"500mg\"}]",
                null
        );
        long supplierId = createSupplier(adminToken, "Sync Sup " + sfx);
        recordPurchase(adminToken, supplierId, "SYN-INV-" + sfx, itemId, "SYB-" + sfx,
                LocalDate.now().plusMonths(12), 10, new BigDecimal("50.00"), new BigDecimal("100.00"));

        String mutCust = "mut-cust-" + UUID.randomUUID();
        String mutSale = "mut-sale-" + UUID.randomUUID();
        String mutPay = "mut-pay-" + UUID.randomUUID();
        long tempCustId = -9001L;

        String replayPayload = """
                {
                  "terminalCode": "Counter-1",
                  "items": [
                    {
                      "clientMutationId": "%s",
                      "operationType": "CREATE_CUSTOMER",
                      "tempCustomerId": %d,
                      "createdAt": "2026-11-30T16:15:00Z",
                      "payload": {
                        "name": "Offline Sync Patient %s",
                        "phone": "%s",
                        "phoneCountryCode": "+971",
                        "idDocumentType": "PASSPORT",
                        "idDocumentNumber": "PA1167776",
                        "creditLimit": 2000.00
                      }
                    },
                    {
                      "clientMutationId": "%s",
                      "operationType": "FINALIZE_SALE",
                      "createdAt": "2026-11-30T16:15:10Z",
                      "payload": {
                        "heldBillId": null,
                        "customerId": %d,
                        "customerName": "Offline Sync Patient %s",
                        "customerPhone": "%s",
                        "billDiscountPercent": 0,
                        "notes": "Offline POS sale",
                        "items": [
                          {"itemId": %d, "requestedBatchId": null, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                        ],
                        "payments": [
                          {"paymentMode": "CASH", "amount": 40.00, "referenceNo": ""}
                        ]
                      }
                    },
                    {
                      "clientMutationId": "%s",
                      "operationType": "RECORD_REPAYMENT",
                      "targetId": %d,
                      "createdAt": "2026-11-30T16:15:20Z",
                      "payload": {
                        "amount": 25.00,
                        "paymentMode": "QR_DIGITAL",
                        "referenceNo": "QR-OFF-1",
                        "notes": "Partial settlement queued offline"
                      }
                    }
                  ]
                }
                """.formatted(
                mutCust, tempCustId, sfx, offlinePhone,
                mutSale, tempCustId, sfx, offlinePhone, itemId,
                mutPay, tempCustId
        );

        // 1. First replay executes FIFO batch cleanly: customer + sale ($100 - $40 cash = $60 due) - $25 repayment = $35 balance
        MvcResult replayRes = mockMvc.perform(post("/api/v1/sync/replay-batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replayPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(3))
                .andExpect(jsonPath("$.syncedCount").value(3))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andReturn();

        JsonNode replayJson = objectMapper.readTree(replayRes.getResponse().getContentAsString());
        long realCustomerId = Long.parseLong(replayJson.get("results").get(0).get("entityId").asString());

        mockMvc.perform(get("/api/v1/customers/" + realCustomerId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneCountryCode").value("+971"))
                .andExpect(jsonPath("$.creditBalance").value(35.0));

        // 2. Replaying the exact same batch on reconnect skips all 3 idempotently without duplicating records or balance changes
        mockMvc.perform(post("/api/v1/sync/replay-batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replayPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.syncedCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(3))
                .andExpect(jsonPath("$.failedCount").value(0));

        mockMvc.perform(get("/api/v1/customers/" + realCustomerId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(35.0));

        // 3. Peer reconciliation merges new peer customer + colliding invoice number without duplicate key collision
        MvcResult snapRes = mockMvc.perform(get("/api/v1/sync/snapshot")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantSlug").value("kenish-medico"))
                .andReturn();
        JsonNode snapJson = objectMapper.readTree(snapRes.getResponse().getContentAsString());
        String existingInvNo = snapJson.get("invoices").get(0).get("originInvoiceNumber").asString();

        String peerReq = """
                {
                  "sourceLabel": "Host :18080 Peer",
                  "snapshot": {
                    "tenantId": "%s",
                    "tenantSlug": "kenish-medico",
                    "storeName": "Peer Counter Store",
                    "exportedAt": "2026-11-30T16:16:00Z",
                    "medicines": [],
                    "customers": [
                      {
                        "syncKey": "PEER-CUST-%s",
                        "name": "Peer Reconciled Patient %s",
                        "phone": "907766%04d",
                        "phoneCountryCode": "+81",
                        "idDocumentType": "Embassy Card",
                        "idDocumentNumber": "EMB-8812",
                        "address": "Kathmandu",
                        "creditLimit": 5000.00,
                        "creditBalance": 0.00,
                        "chronicNotes": "",
                        "active": true,
                        "deletedAt": null,
                        "updatedAt": "2026-11-30T16:16:00Z"
                      }
                    ],
                    "repayments": [],
                    "invoices": [
                      {
                        "syncKey": "PEER-INV-%s",
                        "originInvoiceNumber": "%s",
                        "customerSyncKey": "PEER-CUST-%s",
                        "customerPhone": "907766%04d",
                        "customerName": "Peer Reconciled Patient %s",
                        "terminalCode": "Counter-2",
                        "terminalDisplayName": "Peer Desk",
                        "cashierUsername": "admin",
                        "subtotalAmount": 120.00,
                        "lineDiscountTotal": 0.00,
                        "billDiscountPercent": 0.00,
                        "billDiscountAmount": 0.00,
                        "taxableAmount": 120.00,
                        "taxAmount": 0.00,
                        "grandTotal": 120.00,
                        "paidAmount": 120.00,
                        "changeAmount": 0.00,
                        "notes": "From Peer",
                        "finalizedAt": "2026-11-30T16:16:00Z",
                        "createdAt": "2026-11-30T16:16:00Z",
                        "items": [],
                        "payments": [
                          {"paymentMode": "CASH", "amount": 120.00, "referenceNo": ""}
                        ]
                      }
                    ]
                  }
                }
                """.formatted(
                snapJson.get("tenantId").asString(),
                sfx, sfx, Math.abs(sfx.hashCode()) % 10000,
                sfx, existingInvNo, sfx, Math.abs(sfx.hashCode()) % 10000, sfx
        );

        mockMvc.perform(post("/api/v1/sync/peer-reconcile")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(peerReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customersAdded").value(1))
                .andExpect(jsonPath("$.invoicesImported").value(1));

        // Second identical peer-reconcile is completely idempotent
        mockMvc.perform(post("/api/v1/sync/peer-reconcile")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(peerReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customersAdded").value(0))
                .andExpect(jsonPath("$.invoicesImported").value(0))
                .andExpect(jsonPath("$.duplicatesSkipped").value(1));
    }

    @Test
    void supplierCreditFifoSettlementPrnOffsetAndAutoSkuFlow() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");

        // 1. Smart SKU suggestion + auto-SKU creation when blank SKU is submitted
        mockMvc.perform(get("/api/v1/catalog/suggest-sku")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("brandName", "Amoxilac " + sfx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku", org.hamcrest.Matchers.startsWith("PF-AMOX-")));

        MvcResult autoMedRes = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "",
                                  "brandName": "Amoxilac %s",
                                  "genericSalt": "Amoxycillin 500mg",
                                  "manufacturer": "Raysi Labs",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "HSN-3004",
                                  "taxRatePercent": 0,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 10,
                                  "active": true
                                }
                                """.formatted(sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode autoMedJson = objectMapper.readTree(autoMedRes.getResponse().getContentAsString());
        long medId = autoMedJson.get("id").asLong();
        String generatedSku = autoMedJson.get("sku").asString();
        assertThat(generatedSku).startsWith("PF-AMOX-");

        // 2. Create supplier with custom credit days, GST/VAT, and Bank/UPI details
        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Everest Distributor %s",
                                  "contactPerson": "Bikash",
                                  "phone": "+977-9811112222",
                                  "taxId": "VAT-%s",
                                  "address": "Biratnagar",
                                  "defaultCreditDays": 15,
                                  "gstVatNumber": "VAT-%s",
                                  "bankOrUpiDetails": "NIC Asia 00112233"
                                }
                                """.formatted(sfx, sfx, sfx)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultCreditDays").value(15))
                .andReturn();
        long supplierId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();

        String invDate = LocalDate.now().toString();
        // 3. Purchase #1: 100% ON CREDIT (10 packs * 100.00 = 1000.00)
        MvcResult p1Res = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "CR1-%s",
                                  "invoiceDate": "%s",
                                  "notes": "Full credit batch",
                                  "paymentMode": "CREDIT",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "CR1B-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 10,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 100.00,
                                      "mrpPerPack": 140.00
                                    }
                                  ]
                                }
                                """.formatted(supplierId, sfx, invDate, medId, sfx, LocalDate.now().plusMonths(12))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID_CREDIT"))
                .andExpect(jsonPath("$.balancePayable").value(1000.0))
                .andExpect(jsonPath("$.creditDays").value(15))
                .andReturn();
        long purchase1Id = objectMapper.readTree(p1Res.getResponse().getContentAsString()).get("id").asLong();

        // 4. Purchase #2: PARTIAL CREDIT (5 packs * 100.00 = 500.00; paid 200.00 -> due 300.00)
        MvcResult p2Res = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "CR2-%s",
                                  "invoiceDate": "%s",
                                  "notes": "Partial paid batch",
                                  "paymentMode": "BANK_TRANSFER",
                                  "amountPaid": 200.00,
                                  "paymentReference": "NEFT-200",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "CR2B-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 5,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 100.00,
                                      "mrpPerPack": 140.00
                                    }
                                  ]
                                }
                                """.formatted(supplierId, sfx, invDate, medId, sfx, LocalDate.now().plusMonths(10))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("PARTIAL_CREDIT"))
                .andExpect(jsonPath("$.amountPaid").value(200.0))
                .andExpect(jsonPath("$.balancePayable").value(300.0))
                .andReturn();
        long purchase2Id = objectMapper.readTree(p2Res.getResponse().getContentAsString()).get("id").asLong();

        // Check Insights overview reports distributor payables >= 1300.00
        MvcResult insRes = mockMvc.perform(get("/api/v1/insights/overview")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode insJson = objectMapper.readTree(insRes.getResponse().getContentAsString());
        assertThat(dec(insJson, "totalDistributorPayables")).isGreaterThanOrEqualTo(new BigDecimal("1300.00"));

        // 5. Settle 1100.00 via BANK_TRANSFER (settles CR1 1000.00 + 100.00 off CR2 -> 200.00 remaining)
        mockMvc.perform(post("/api/v1/suppliers/" + supplierId + "/payments")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 1100.00,
                                  "paymentMode": "BANK_TRANSFER",
                                  "referenceNumber": "NEFT-%s",
                                  "notes": "FIFO settlement"
                                }
                                """.formatted(sfx)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplier.payableBalance").value(200.0))
                .andExpect(jsonPath("$.ledgerEntry.entryType").value("SUPPLIER_PAYMENT"))
                .andExpect(jsonPath("$.ledgerEntry.runningPayableBalance").value(200.0));

        // Fetch batch id for CR2B to issue a 1-pack (10 base units = 100.00) PRN with payable offset
        MvcResult invRes = mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("q", "Amoxilac " + sfx))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode invList = objectMapper.readTree(invRes.getResponse().getContentAsString());
        long batch2Id = -1L;
        for (JsonNode b : invList.get(0).get("batches")) {
            if (("CR2B-" + sfx).equals(b.get("batchNumber").asString())) {
                batch2Id = b.get("id").asLong();
                break;
            }
        }
        assertThat(batch2Id).isPositive();

        // 6. PRN return with adjustAgainstPayable = true reduces remaining payable from 200.00 -> 100.00
        mockMvc.perform(post("/api/v1/purchases/returns")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "returnDate": "%s",
                                  "notes": "Offset against supplier payable",
                                  "adjustAgainstPayable": true,
                                  "items": [
                                    {
                                      "batchId": %d,
                                      "baseUnitsReturned": 10,
                                      "reason": "Damaged pack return"
                                    }
                                  ]
                                }
                                """.formatted(supplierId, invDate, batch2Id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.adjustAgainstPayable").value(true))
                .andExpect(jsonPath("$.creditOffsetApplied").value(100.0));

        // 7. Verify ledger reflects remaining 100.00 payable and updated purchase statuses
        MvcResult ledgerRes = mockMvc.perform(get("/api/v1/suppliers/" + supplierId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.payableBalance").value(100.0))
                .andReturn();
        JsonNode ledgerJson = objectMapper.readTree(ledgerRes.getResponse().getContentAsString());
        Map<Long, String> statusByPurchase = new LinkedHashMap<>();
        for (JsonNode p : ledgerJson.get("purchases")) {
            statusByPurchase.put(p.get("id").asLong(), p.get("paymentStatus").asString());
        }
        assertThat(statusByPurchase.get(purchase1Id)).isEqualTo("PAID");
        assertThat(statusByPurchase.get(purchase2Id)).isEqualTo("PARTIAL_CREDIT");

        // 8. Overpayment guard: paying 500.00 when balance is 100.00 must be rejected with 422 PAYMENT_EXCEEDS_PAYABLE
        mockMvc.perform(post("/api/v1/suppliers/" + supplierId + "/payments")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 500.00,
                                  "paymentMode": "CASH"
                                }
                                """))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_PAYABLE"));
    }

    private String login(String username, String password, String tenantSlug, String terminalCode) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "%s",
                                  "tenantSlug": "%s",
                                  "terminalCode": "%s"
                                }
                                """.formatted(username, password, tenantSlug, terminalCode)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
    }

    private String loginWithPin(String username, String quickPin, String tenantSlug, String terminalCode) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "pin": "%s",
                                  "tenantSlug": "%s",
                                  "terminalCode": "%s"
                                }
                                """.formatted(username, quickPin, tenantSlug, terminalCode)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
    }

    private long createTestMedicine(
            String token,
            String sku,
            String brandName,
            boolean isSaltNotApplicable,
            String saltComponentsJson,
            Integer defaultCourseDays
    ) throws Exception {
        String body = """
                {
                  "sku": "%s",
                  "brandName": "%s",
                  "genericSalt": "%s",
                  "manufacturer": "Raysi Labs",
                  "dosageForm": "%s",
                  "unitType": "STRIP",
                  "unitsPerPack": 10,
                  "hsnOrCategoryCode": "HSN-3004",
                  "taxRatePercent": 0,
                  "drugSchedule": "GENERAL",
                  "reorderLevelBaseUnits": 10,
                  "active": true,
                  "saltComponents": %s,
                  "isSaltNotApplicable": %s,
                  "defaultCourseDays": %s
                }
                """.formatted(
                sku,
                brandName,
                isSaltNotApplicable ? "N/A" : "Test Salt",
                isSaltNotApplicable ? "SURGICAL" : "TABLET",
                saltComponentsJson,
                isSaltNotApplicable,
                defaultCourseDays == null ? "null" : defaultCourseDays
        );
        MvcResult res = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createSupplier(String token, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "contactPerson": "Sales Desk",
                                  "phone": "+977-9800001111",
                                  "taxId": "PAN-9988",
                                  "address": "Kathmandu"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private void recordPurchase(
            String token,
            long supplierId,
            String invoiceNumber,
            long itemId,
            String batchNumber,
            LocalDate expiryDate,
            int packsQty,
            BigDecimal purchaseRate,
            BigDecimal mrpPerPack
    ) throws Exception {
        mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "%s",
                                  "invoiceDate": "%s",
                                  "notes": "Test stock receipt",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": %d,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": %s,
                                      "mrpPerPack": %s
                                    }
                                  ]
                                }
                                """.formatted(
                                supplierId,
                                invoiceNumber,
                                LocalDate.now().toString(),
                                itemId,
                                batchNumber,
                                expiryDate.toString(),
                                packsQty,
                                purchaseRate.toPlainString(),
                                mrpPerPack.toPlainString()
                        )))
                .andExpect(status().isCreated());
    }

    private String buildSettingsJson(
            JsonNode original,
            String storeName,
            boolean autoRefillRemindersEnabled,
            String currentPassword
    ) {
        return """
                {
                  "storeName": %s,
                  "legalName": %s,
                  "tagline": %s,
                  "logoUrl": %s,
                  "licenseNumber": %s,
                  "taxRegistrationNo": %s,
                  "address": %s,
                  "phone": %s,
                  "email": %s,
                  "receiptFooter": %s,
                  "receiptPaperSize": %s,
                  "calendarMode": %s,
                  "fiscalYearCode": %s,
                  "currencySymbol": %s,
                  "autoRefillRemindersEnabled": %s,
                  "currentPassword": %s
                }
                """.formatted(
                q(storeName),
                q(original.get("legalName").asString()),
                q(original.path("tagline").asString("")),
                q(original.get("logoUrl").asString()),
                q(original.get("licenseNumber").asString()),
                q(original.get("taxRegistrationNo").asString()),
                q(original.get("address").asString()),
                q(original.get("phone").asString()),
                q(original.path("email").asString("")),
                q(original.get("receiptFooter").asString()),
                q(original.get("receiptPaperSize").asString()),
                q(original.get("calendarMode").asString()),
                q(original.get("fiscalYearCode").asString()),
                q(original.get("currencySymbol").asString()),
                autoRefillRemindersEnabled,
                currentPassword == null ? "null" : q(currentPassword)
        );
    }

    private static BigDecimal dec(JsonNode node, String field) {
        return new BigDecimal(node.get(field).asString()).setScale(2, RoundingMode.HALF_UP);
    }

    private static String q(String v) {
        return "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
