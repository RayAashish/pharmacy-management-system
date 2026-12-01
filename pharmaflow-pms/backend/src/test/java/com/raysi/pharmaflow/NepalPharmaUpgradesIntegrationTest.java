package com.raysi.pharmaflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NepalPharmaUpgradesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JavaMailSender mailSender;

    private String login(String username, String password, String tenantSlug, String terminalCode) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "tenantSlug", tenantSlug,
                                "terminalCode", terminalCode
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
    }

    @Test
    void multiSplitWholesalePurchaseAndSupplierSettlementUpdatePayablesAndLedgerExact() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6);

        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Himalayan Med Distributors %s",
                                  "contactPerson": "Nabin Karki",
                                  "phone": "+977-9841001122",
                                  "taxId": "PAN-70123456",
                                  "address": "Biratnagar Road",
                                  "defaultCreditDays": 30
                                }
                                """.formatted(sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long supplierId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult medRes = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "NP-SPLIT-%s",
                                  "barcode": "8901234%s",
                                  "brandName": "SplitCet %s",
                                  "genericSalt": "Cetirizine 10mg",
                                  "manufacturer": "Nepal Remedies",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 10,
                                  "active": true
                                }
                                """.formatted(sfx, sfx, sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long medId = objectMapper.readTree(medRes.getResponse().getContentAsString()).get("id").asLong();

        // Total = 1000 packs * 100.00 = 100,000.00
        // Overpayment split sum = 105,000.00 -> must reject with 400 Bad Request
        mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "OVERPAY-%s",
                                  "invoiceDate": "%s",
                                  "notes": "Overpayment guard test",
                                  "creditDays": 30,
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "OVP-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 1000,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 100.00,
                                      "mrpPerPack": 125.00
                                    }
                                  ],
                                  "paymentSplits": [
                                    {"paymentMode": "CASH", "amount": 60000.00, "referenceNumber": ""},
                                    {"paymentMode": "BANK_TRANSFER", "amount": 45000.00, "referenceNumber": "UTR-OVP"}
                                  ]
                                }
                                """.formatted(supplierId, sfx, LocalDate.now(), medId, sfx, LocalDate.now().plusMonths(12))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_TOTAL"));

        // Valid multi-split purchase: Total 100,000 -> Cash 5,000 + Cheque #441 2,000 + Bank Transfer UTR#991 3,000 = 10,000 Paid, 90,000 Payable
        MvcResult purchaseRes = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "MSPLIT-%s",
                                  "invoiceDate": "%s",
                                  "notes": "Mixed instrument purchase",
                                  "creditDays": 30,
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "MSB-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 1000,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 100.00,
                                      "mrpPerPack": 125.00
                                    }
                                  ],
                                  "paymentSplits": [
                                    {"paymentMode": "CASH", "amount": 5000.00, "referenceNumber": "Till-1"},
                                    {"paymentMode": "CHEQUE", "amount": 2000.00, "referenceNumber": "441", "chequeDate": "%s"},
                                    {"paymentMode": "BANK_TRANSFER", "amount": 3000.00, "referenceNumber": "UTR#991"}
                                  ]
                                }
                                """.formatted(supplierId, sfx, LocalDate.now(), medId, sfx, LocalDate.now().plusMonths(18), LocalDate.now().plusDays(7))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(100000.0))
                .andExpect(jsonPath("$.amountPaid").value(10000.0))
                .andExpect(jsonPath("$.balancePayable").value(90000.0))
                .andExpect(jsonPath("$.paymentStatus").value("PARTIAL_CREDIT"))
                .andExpect(jsonPath("$.paymentSplits.length()").value(3))
                .andReturn();
        long purchaseId = objectMapper.readTree(purchaseRes.getResponse().getContentAsString()).get("id").asLong();

        // Check supplier ledger: payableBalance == 90,000 and itemized ledger entries (1 debit 100k + 3 upfront splits)
        MvcResult ledgerRes = mockMvc.perform(get("/api/v1/suppliers/" + supplierId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.payableBalance").value(90000.0))
                .andExpect(jsonPath("$.entriesTotalElements").value(4))
                .andReturn();
        JsonNode ledgerJson = objectMapper.readTree(ledgerRes.getResponse().getContentAsString());
        assertThat(ledgerJson.get("purchases").get(0).get("paymentSplits").size()).isEqualTo(3);

        // Multi-split settlement of remaining 90,000 (Cash 40,000 + Bank Transfer 50,000)
        mockMvc.perform(post("/api/v1/suppliers/" + supplierId + "/payments")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetPurchaseId": %d,
                                  "notes": "Mixed settlement of remaining credit",
                                  "paymentSplits": [
                                    {"paymentMode": "CASH", "amount": 40000.00, "referenceNumber": "Drawer-Cash"},
                                    {"paymentMode": "BANK_TRANSFER", "amount": 50000.00, "referenceNumber": "IPS-7788"}
                                  ]
                                }
                                """.formatted(purchaseId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplier.payableBalance").value(0.0))
                .andExpect(jsonPath("$.paymentSplits.length()").value(2))
                .andExpect(jsonPath("$.ledgerEntries.length()").value(2));

        // Verify Insights accurately aggregates Cash vs Bank/Cheque supplier outflows (Cash: 5k + 40k = 45k; Bank/Cheque: 5k + 50k = 55k)
        MvcResult insightsRes = mockMvc.perform(get("/api/v1/insights/overview?preset=TODAY")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode insightsJson = objectMapper.readTree(insightsRes.getResponse().getContentAsString());
        assertThat(new BigDecimal(insightsJson.get("purchaseCashOutflow").asString())).isGreaterThanOrEqualTo(new BigDecimal("45000.00"));
        assertThat(new BigDecimal(insightsJson.get("purchaseBankOutflow").asString())).isGreaterThanOrEqualTo(new BigDecimal("55000.00"));
    }

    @Test
    void universalRevisionHistoryTracksMedicineBatchSupplierAndStoreSettingsFieldDiffs() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String sfx = UUID.randomUUID().toString().substring(0, 6);

        // 1. Medicine Create + Update -> check MEDICINE revision diffs
        MvcResult medCreate = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "REV-MED-%s",
                                  "barcode": "9901%s",
                                  "brandName": "NapaRev %s",
                                  "genericSalt": "Paracetamol 500mg",
                                  "manufacturer": "Nepal Pharma Lab",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 20,
                                  "active": true
                                }
                                """.formatted(sfx, sfx, sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long medId = objectMapper.readTree(medCreate.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/v1/catalog/" + medId)
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "REV-MED-%s",
                                  "barcode": "9901%s",
                                  "brandName": "NapaRev Extra %s",
                                  "genericSalt": "Paracetamol 650mg",
                                  "manufacturer": "Nepal Pharma Lab",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 45,
                                  "active": true
                                }
                                """.formatted(sfx, sfx, sfx)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/revisions/MEDICINE/" + medId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].actionType").value("UPDATED"))
                .andExpect(jsonPath("$.content[0].changedByUsername").value("admin"))
                .andExpect(jsonPath("$.content[0].terminalName").value("Counter-1"))
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='reorderLevelBaseUnits')].oldValue").value("20"))
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='reorderLevelBaseUnits')].newValue").value("45"));

        // 2. Supplier Create + Update -> check SUPPLIER revision diffs
        MvcResult supCreate = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "RevSup %s",
                                  "contactPerson": "Sita Gurung",
                                  "phone": "9800001111",
                                  "taxId": "PAN-100",
                                  "address": "Pokhara",
                                  "defaultCreditDays": 15
                                }
                                """.formatted(sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long supId = objectMapper.readTree(supCreate.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/v1/suppliers/" + supId)
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "RevSup %s",
                                  "contactPerson": "Sita Gurung",
                                  "phone": "9800009999",
                                  "taxId": "PAN-100",
                                  "address": "Kathmandu",
                                  "defaultCreditDays": 45,
                                  "gstVatNumber": "VAT-888",
                                  "bankOrUpiDetails": "NIC Asia 001122",
                                  "active": true,
                                  "reason": "Annual terms renewal"
                                }
                                """.formatted(sfx)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/revisions/SUPPLIER/" + supId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].actionType").value("UPDATED"))
                .andExpect(jsonPath("$.content[0].changeReason").value("Annual terms renewal"))
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='defaultCreditDays')].oldValue").value("15"))
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='defaultCreditDays')].newValue").value("45"));

        // 3. Batch create via purchase + Batch edit -> check BATCH revision diffs
        MvcResult pRes = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "REVB-%s",
                                  "invoiceDate": "%s",
                                  "notes": "Batch diff test",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "BDIFF-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 10,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 80.00,
                                      "mrpPerPack": 142.00
                                    }
                                  ]
                                }
                                """.formatted(supId, sfx, LocalDate.now(), medId, sfx, LocalDate.now().plusMonths(12))))
                .andExpect(status().isCreated())
                .andReturn();
        long batchId = objectMapper.readTree(pRes.getResponse().getContentAsString())
                .get("items").get(0).get("batchId").asLong();

        mockMvc.perform(put("/api/v1/inventory/batches/" + batchId)
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "batchNumber": "BDIFF-%s",
                                  "expiryDate": "%s",
                                  "mrpPerPack": 155.00,
                                  "purchaseRatePerPack": 84.50,
                                  "reason": "MRP revision sticker update"
                                }
                                """.formatted(sfx, LocalDate.now().plusMonths(12))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/revisions/BATCH/" + batchId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='mrpPerPack')].oldValue").value("142"))
                .andExpect(jsonPath("$.content[0].fieldDiffs[?(@.field=='mrpPerPack')].newValue").value("155"));

        // 4. FX / Store Settings edit -> check EXCHANGE_RATE & recent feed
        mockMvc.perform(put("/api/v1/fx/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "baseCurrency": "NPR",
                                  "secondaryCurrencyEnabled": true,
                                  "secondaryCurrencyCode": "INR",
                                  "fxRateMode": "CUSTOM",
                                  "officialPeggedRate": 1.6000,
                                  "customFxRate": 1.6200,
                                  "allowCashierFxOverride": true,
                                  "reason": "Border counter custom exchange adjustment"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fxRateMode").value("CUSTOM"))
                .andExpect(jsonPath("$.customFxRate").value(1.62));

        mockMvc.perform(get("/api/v1/revisions/recent")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].entityType").value("EXCHANGE_RATE"));
    }

    @Test
    void crossBorderInrCheckoutCustomRateMixedSplitsAndDualCurrencyShiftDrawer() throws Exception {
        String adminToken = login("admin", "admin123", "kenish-medico", "Counter-2");
        String sfx = UUID.randomUUID().toString().substring(0, 6);

        // Setup FX cleanly back to 1.60 official pegged + override allowed
        mockMvc.perform(put("/api/v1/fx/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "baseCurrency": "NPR",
                                  "secondaryCurrencyEnabled": true,
                                  "secondaryCurrencyCode": "INR",
                                  "fxRateMode": "PEGGED_OFFICIAL",
                                  "officialPeggedRate": 1.6000,
                                  "customFxRate": 1.6000,
                                  "allowCashierFxOverride": true,
                                  "reason": "Test baseline FX"
                                }
                                """))
                .andExpect(status().isOk());

        // Create supplier + medicine priced cleanly at NPR 160.00/pack & NPR 153.50 test item
        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "FX Sup %s",
                                  "contactPerson": "Ram",
                                  "phone": "9811112222",
                                  "taxId": "PAN-99",
                                  "address": "Birgunj"
                                }
                                """.formatted(sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long supId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult medRes = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "FX-MED-%s",
                                  "brandName": "BorderDol %s",
                                  "genericSalt": "Paracetamol 500mg",
                                  "manufacturer": "Border Lab",
                                  "dosageForm": "TABLET",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 10,
                                  "active": true
                                }
                                """.formatted(sfx, sfx)))
                .andExpect(status().isCreated())
                .andReturn();
        long medId = objectMapper.readTree(medRes.getResponse().getContentAsString()).get("id").asLong();

        // Batch with MRP 160.00 / pack (2 packs = 320.00 NPR)
        mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "FXP-%s",
                                  "invoiceDate": "%s",
                                  "notes": "FX stock",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "batchNumber": "FXB-%s",
                                      "expiryDate": "%s",
                                      "packsQuantity": 20,
                                      "freePacksQuantity": 0,
                                      "purchaseRatePerPack": 110.00,
                                      "mrpPerPack": 160.00
                                    }
                                  ]
                                }
                                """.formatted(supId, sfx, LocalDate.now(), medId, sfx, LocalDate.now().plusMonths(12))))
                .andExpect(status().isCreated());

        // Open shift on Counter-2 with NPR 1000 float and INR 200 float
        MvcResult openShiftRes = mockMvc.perform(post("/api/v1/shifts/open")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "openingCashFloat": 1000.00,
                                  "openingInrFloat": 200.00,
                                  "notes": "Morning border counter float"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expectedCash").value(1000.0))
                .andExpect(jsonPath("$.expectedInrCash").value(200.0))
                .andReturn();
        long shiftId = objectMapper.readTree(openShiftRes.getResponse().getContentAsString()).get("id").asLong();

        // 1. Checkout NPR 320.00 paid with INR 500.00 @ 1.60 -> NPR equiv = 800.00, change = NPR 480.00
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Walk-in Customer",
                                  "changeCurrency": "NPR",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "sellUnitMode": "PACK",
                                      "quantity": 2
                                    }
                                  ],
                                  "payments": [
                                    {
                                      "paymentMode": "CASH",
                                      "amount": 800.00,
                                      "tenderCurrency": "INR",
                                      "tenderAmount": 500.00,
                                      "exchangeRateApplied": 1.6000,
                                      "referenceNo": "INR-500-NOTE"
                                    }
                                  ]
                                }
                                """.formatted(medId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value(320.0))
                .andExpect(jsonPath("$.paidAmount").value(800.0))
                .andExpect(jsonPath("$.changeAmount").value(480.0))
                .andExpect(jsonPath("$.changeGivenCurrency").value("NPR"))
                .andExpect(jsonPath("$.changeGivenAmount").value(480.0))
                .andExpect(jsonPath("$.payments[0].tenderCurrency").value("INR"))
                .andExpect(jsonPath("$.payments[0].tenderAmount").value(500.0))
                .andExpect(jsonPath("$.payments[0].exchangeRateApplied").value(1.6));

        // 2. Mixed INR + NPR split at custom rate 1.62:
        //    Bill 2 packs = NPR 320.00. Pay INR 100.00 @ 1.62 (NPR 162.00) + NPR 158.00 = NPR 320.00 exact!
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Walk-in Customer",
                                  "items": [
                                    {
                                      "itemId": %d,
                                      "sellUnitMode": "PACK",
                                      "quantity": 2
                                    }
                                  ],
                                  "payments": [
                                    {
                                      "paymentMode": "CASH",
                                      "amount": 162.00,
                                      "tenderCurrency": "INR",
                                      "tenderAmount": 100.00,
                                      "exchangeRateApplied": 1.6200,
                                      "referenceNo": "INR-100"
                                    },
                                    {
                                      "paymentMode": "CASH",
                                      "amount": 158.00,
                                      "tenderCurrency": "NPR",
                                      "tenderAmount": 158.00,
                                      "exchangeRateApplied": 1.0000,
                                      "referenceNo": "NPR-PART"
                                    }
                                  ]
                                }
                                """.formatted(medId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value(320.0))
                .andExpect(jsonPath("$.paidAmount").value(320.0))
                .andExpect(jsonPath("$.changeAmount").value(0.0));

        // 3. Verify Dual-Currency Cash Drawer math on active & closed Z-Report:
        //    Opening NPR 1000 - 480 change + 158 NPR cash = NPR 678.00
        //    Opening INR 200 + 500 + 100 INR cash = INR 800.00
        mockMvc.perform(post("/api/v1/shifts/" + shiftId + "/close")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "countedCash": 678.00,
                                  "countedInrCash": 800.00,
                                  "notes": "Zero variance dual-currency close"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expectedCash").value(678.0))
                .andExpect(jsonPath("$.cashVariance").value(0.0))
                .andExpect(jsonPath("$.expectedInrCash").value(800.0))
                .andExpect(jsonPath("$.inrCashVariance").value(0.0))
                .andExpect(jsonPath("$.inrCashReceivedTotal").value(600.0));
    }
}
