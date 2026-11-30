package com.raysi.pharmaflow;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "pharmaflow.mail.enabled=true")
class DeltaFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void customTerminalsLifecycleRenameHistoricalPreservationAndTenantIsolation() throws Exception {
        String kenishToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String everestToken = login("everest_admin", "admin123", "everest-care", "Counter-1");
        String uniqueName = "Anjali - Desk " + UUID.randomUUID().toString().substring(0, 4);

        // 1. Create custom-named terminal without manually specifying slug
        MvcResult createdRes = mockMvc.perform(post("/api/v1/terminals")
                        .header("Authorization", "Bearer " + kenishToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "%s",
                                  "terminalType": "HYBRID",
                                  "receiptPaperSize": "80MM"
                                }
                                """.formatted(uniqueName)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value(uniqueName))
                .andExpect(jsonPath("$.terminalType").value("HYBRID"))
                .andExpect(jsonPath("$.receiptPaperSize").value("80MM"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        JsonNode termJson = objectMapper.readTree(createdRes.getResponse().getContentAsString());
        long termId = termJson.get("id").asLong();
        String termCode = termJson.get("code").asString();
        assertThat(termCode).startsWith("anjali-desk-");

        // 2. Finalize an invoice from this custom counter using X-Terminal-Code & X-Terminal-Id
        MvcResult billRes = mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + kenishToken)
                        .header("X-Terminal-Code", termCode)
                        .header("X-Terminal-Id", String.valueOf(termId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Walk-in Counter Test",
                                  "items": [
                                    {"itemId": 1, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                                  ],
                                  "payments": [
                                    {"paymentMode": "CASH", "amount": 50.00, "referenceNo": ""}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.terminalId").value(termId))
                .andExpect(jsonPath("$.terminalDisplayName").value(uniqueName))
                .andReturn();

        long billId = objectMapper.readTree(billRes.getResponse().getContentAsString()).get("id").asLong();

        // 3. Rename counter & update paper size / type
        String renamed = uniqueName + " Express";
        mockMvc.perform(put("/api/v1/terminals/" + termId)
                        .header("Authorization", "Bearer " + kenishToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "%s",
                                  "terminalType": "POS_COUNTER",
                                  "receiptPaperSize": "58MM"
                                }
                                """.formatted(renamed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value(renamed))
                .andExpect(jsonPath("$.terminalType").value("POS_COUNTER"))
                .andExpect(jsonPath("$.receiptPaperSize").value("58MM"));

        // 4. Historical invoice must preserve original counter snapshot & terminalId link cleanly
        mockMvc.perform(get("/api/v1/bills/" + billId)
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.terminalId").value(termId))
                .andExpect(jsonPath("$.terminalDisplayName").value(uniqueName));

        // 5. Deactivate terminal without breaking history and verify activeOnly filter
        mockMvc.perform(patch("/api/v1/terminals/" + termId + "/status")
                        .header("Authorization", "Bearer " + kenishToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        String activeList = mockMvc.perform(get("/api/v1/terminals?activeOnly=true")
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(activeList).doesNotContain(renamed);

        String allList = mockMvc.perform(get("/api/v1/terminals")
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(allList).contains(renamed);

        // 6. Hard tenant isolation: Everest Care cannot see, rename, or toggle Kenish's counter
        String everestList = mockMvc.perform(get("/api/v1/terminals")
                        .header("Authorization", "Bearer " + everestToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(everestList).doesNotContain(renamed);

        mockMvc.perform(put("/api/v1/terminals/" + termId)
                        .header("Authorization", "Bearer " + everestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Hijacked Counter\",\"terminalType\":\"HYBRID\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/terminals/" + termId + "/status")
                        .header("Authorization", "Bearer " + everestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void multiStagePartialLooseReturnsProRataMathOverReturnGuardQuarantineAndControlledPin() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String email = "delta." + suffix + "@test.local";
        String verificationToken = verifyEmailAndGetToken(email);
        String regRes = mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pharmacyName": "Delta Test Pharmacy %s",
                                  "ownerName": "Dr. Delta",
                                  "username": "delta_%s",
                                  "email": "%s",
                                  "emailVerificationToken": "%s",
                                  "password": "Pass@123",
                                  "confirmPassword": "Pass@123",
                                  "quickPin": "7788",
                                  "confirmQuickPin": "7788",
                                  "drugLicenseNo": "DL-%s",
                                  "confirmDrugLicenseNo": "DL-%s",
                                  "taxId": "TAX-%s",
                                  "confirmTaxId": "TAX-%s",
                                  "address": "10 Return St",
                                  "phone": "+977-9800001122",
                                  "currencySymbol": "Rs",
                                  "calendarMode": "AD_ONLY",
                                  "receiptPaperSize": "80MM"
                                }
                                """.formatted(suffix, suffix, email, verificationToken, suffix, suffix, suffix, suffix)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(regRes).get("token").asString();

        // Create Supplier, General Taxable Medicine (13% tax, 10 tabs/strip), and Psychotropic Medicine
        long supplierId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/suppliers")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Delta Wholesale\",\"contactPerson\":\"Suman\",\"phone\":\"555\",\"taxId\":\"T9\",\"address\":\"Kathmandu\"}"))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        long taxableMedId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/catalog")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "sku": "DT-TAX-1",
                                          "barcode": "8909990001",
                                          "brandName": "DermoHeal 10",
                                          "genericSalt": "Mupirocin + Neomycin",
                                          "manufacturer": "DeltaBio",
                                          "dosageForm": "TABLET",
                                          "unitType": "STRIP",
                                          "unitsPerPack": 10,
                                          "hsnOrCategoryCode": "HSN-3004",
                                          "taxRatePercent": 13.00,
                                          "drugSchedule": "GENERAL",
                                          "reorderLevelBaseUnits": 20,
                                          "active": true
                                        }
                                        """))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        long ctrlMedId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/catalog")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "sku": "DT-CTRL-1",
                                          "barcode": "8909990002",
                                          "brandName": "CalmZ 0.5",
                                          "genericSalt": "Alprazolam 0.5 mg",
                                          "manufacturer": "DeltaBio",
                                          "dosageForm": "TABLET",
                                          "unitType": "STRIP",
                                          "unitsPerPack": 10,
                                          "hsnOrCategoryCode": "HSN-3004",
                                          "taxRatePercent": 0.00,
                                          "drugSchedule": "CONTROLLED_PSYCHOTROPIC",
                                          "reorderLevelBaseUnits": 10,
                                          "active": true
                                        }
                                        """))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        // Stock 100 base units (10 strips) of taxableMed and 50 base units of ctrlMed
        JsonNode poJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/purchases")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "supplierId": %d,
                                          "invoiceNumber": "PO-DELTA-1",
                                          "invoiceDate": "2026-11-28",
                                          "notes": "Initial return test stock",
                                          "items": [
                                            {"itemId": %d, "batchNumber": "TBATCH1", "expiryDate": "2028-06-30", "packsQuantity": 10, "freePacksQuantity": 0, "purchaseRatePerPack": 90.00, "mrpPerPack": 137.00},
                                            {"itemId": %d, "batchNumber": "CBATCH1", "expiryDate": "2028-06-30", "packsQuantity": 5, "freePacksQuantity": 0, "purchaseRatePerPack": 40.00, "mrpPerPack": 60.00}
                                          ]
                                        }
                                        """.formatted(supplierId, taxableMedId, ctrlMedId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long taxBatchId = poJson.get("items").get(0).get("batchId").asLong();
        long ctrlBatchId = poJson.get("items").get(1).get("batchId").asLong();

        // Sell 5 strips (50 tablets) with 10% line discount + 5% bill-level discount + 13% tax
        JsonNode billJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "customerName": "Partial Return Patient",
                                          "billDiscountPercent": 5.00,
                                          "items": [
                                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 5, "discountPercent": 10.00}
                                          ],
                                          "payments": [
                                            {"paymentMode": "CASH", "amount": 1000.00, "referenceNo": ""}
                                          ]
                                        }
                                        """.formatted(taxableMedId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long billId = billJson.get("id").asLong();
        long billItemId = billJson.get("items").get(0).get("id").asLong();
        BigDecimal origGrandTotal = new BigDecimal(billJson.get("grandTotal").asString());
        BigDecimal origTaxAmount = new BigDecimal(billJson.get("taxAmount").asString());
        assertThat(billJson.get("items").get(0).get("baseUnitsDeducted").asLong()).isEqualTo(50L);
        assertThat(fetchBatchAvailable(token, taxableMedId, taxBatchId)).isEqualTo(50L);

        // Stage 1 Return: 24 loose tablets -> RESELLABLE_TO_BATCH (restores 50 -> 74)
        JsonNode stage1Json = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/returns")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "originalBillId": %d,
                                          "returnReason": "EXCESS_QUANTITY",
                                          "refundMode": "CASH",
                                          "notes": "Stage 1 loose return",
                                          "items": [
                                            {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 24, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                          ]
                                        }
                                        """.formatted(billId, billItemId, taxableMedId, taxBatchId)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.items[0].returnedBaseUnits").value(24))
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(stage1Json.get("returnNumber").asString()).startsWith("SRN-");
        assertThat(fetchBatchAvailable(token, taxableMedId, taxBatchId)).isEqualTo(74L);

        // Partially returned bill cannot be voided anymore
        mockMvc.perform(post("/api/v1/bills/" + billId + "/void")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"voidReason\":\"Try void after partial return\"}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("CANNOT_VOID_AFTER_RETURN"));

        // Over-return (> remaining 26 tablets) must be rejected cleanly
        mockMvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalBillId": %d,
                                  "returnReason": "EXCESS_QUANTITY",
                                  "refundMode": "CASH",
                                  "items": [
                                    {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 30, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                  ]
                                }
                                """.formatted(billId, billItemId, taxableMedId, taxBatchId)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("OVER_RETURN_FORBIDDEN"));

        // Stage 2 Return: remaining 26 loose tablets -> QUARANTINE_DAMAGED (does NOT increment shelf batch 74)
        JsonNode stage2Json = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/returns")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "originalBillId": %d,
                                          "returnReason": "DAMAGED_DEFECTIVE",
                                          "refundMode": "CASH",
                                          "notes": "Stage 2 damaged quarantine",
                                          "items": [
                                            {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 26, "stockDisposition": "QUARANTINE_DAMAGED"}
                                          ]
                                        }
                                        """.formatted(billId, billItemId, taxableMedId, taxBatchId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(fetchBatchAvailable(token, taxableMedId, taxBatchId)).isEqualTo(74L);

        // Exact cumulative pro-rata penny reconciliation down to 0.00
        BigDecimal totalRefunded = new BigDecimal(stage1Json.get("netRefundAmount").asString())
                .add(new BigDecimal(stage2Json.get("netRefundAmount").asString()));
        BigDecimal totalTaxRefunded = new BigDecimal(stage1Json.get("taxRefund").asString())
                .add(new BigDecimal(stage2Json.get("taxRefund").asString()));
        assertThat(totalRefunded).isEqualByComparingTo(origGrandTotal);
        assertThat(totalTaxRefunded).isEqualByComparingTo(origTaxAmount);

        // Quarantine stock log must hold 26 units awaiting supplier return; convert it into PRN Debit Note
        JsonNode qLogs = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/inventory/quarantine?status=PENDING_SUPPLIER_RETURN")
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(qLogs).hasSize(1);
        long quarantineId = qLogs.get(0).get("id").asLong();
        assertThat(qLogs.get(0).get("baseUnits").asLong()).isEqualTo(26L);

        JsonNode prnJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/purchases/returns")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "supplierId": %d,
                                          "returnDate": "2026-11-28",
                                          "notes": "Damaged quarantine claim",
                                          "items": [
                                            {"batchId": %d, "quarantineLogId": %d, "baseUnitsReturned": 26, "reason": "Crushed foil return"}
                                          ]
                                        }
                                        """.formatted(supplierId, taxBatchId, quarantineId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(prnJson.get("debitNoteNumber").asString()).startsWith("PRN-");

        JsonNode qPendingAfter = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/inventory/quarantine?status=PENDING_SUPPLIER_RETURN")
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        assertThat(qPendingAfter).isEmpty();

        // Controlled Drug Sale & Return requiring valid Supervisor PIN
        JsonNode ctrlBillJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "customerName": "Controlled Return Patient",
                                          "customerPhone": "+977-9800009999",
                                          "controlledPatientDetails": {
                                            "patientName": "Controlled Return Patient",
                                            "patientAge": 42,
                                            "patientGender": "F",
                                            "patientPhone": "+977-9800009999",
                                            "patientAddress": "Clinic Road",
                                            "prescriberName": "Dr. A. Rai",
                                            "prescriberRegNo": "NMC-5511"
                                          },
                                          "items": [
                                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                                          ],
                                          "payments": [
                                            {"paymentMode": "CASH", "amount": 60.00, "referenceNo": ""}
                                          ]
                                        }
                                        """.formatted(ctrlMedId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long ctrlBillId = ctrlBillJson.get("id").asLong();
        long ctrlBillItemId = ctrlBillJson.get("items").get(0).get("id").asLong();

        // Reject wrong/missing supervisor PIN
        mockMvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalBillId": %d,
                                  "returnReason": "DOCTOR_CHANGED_RX",
                                  "refundMode": "CASH",
                                  "supervisorPin": "0000",
                                  "items": [
                                    {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 4, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                  ]
                                }
                                """.formatted(ctrlBillId, ctrlBillItemId, ctrlMedId, ctrlBatchId)))
                .andExpect(status().is(422));

        // Accept with valid owner PIN 7788 & log reverse RETURNED compliance entry
        JsonNode ctrlRetJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/returns")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "originalBillId": %d,
                                          "returnReason": "DOCTOR_CHANGED_RX",
                                          "refundMode": "CASH",
                                          "supervisorPin": "7788",
                                          "items": [
                                            {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 4, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                          ]
                                        }
                                        """.formatted(ctrlBillId, ctrlBillItemId, ctrlMedId, ctrlBatchId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long ctrlRetId = ctrlRetJson.get("id").asLong();
        assertThat(ctrlRetJson.get("supervisorApprovedBy").asString()).isEqualTo("delta_" + suffix);

        String ctrlReg = mockMvc.perform(get("/api/v1/compliance/controlled-register?status=RETURNED")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(ctrlReg).contains("\"returnId\":" + ctrlRetId).contains("\"status\":\"RETURNED\"");
    }

    @Test
    void genericSaltSubstitutesKhataLedgerRefillRxAndCounterShiftZReportMath() throws Exception {
        // 1. Verify Kenish Medico seed Generic Salt Substitutes for Dolo 650 (Paracetamol 650 mg -> Calpol 650)
        String kenishToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String subsJson = mockMvc.perform(get("/api/v1/inventory/substitutes?itemId=1")
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(subsJson).contains("Calpol 650").doesNotContain("Dolo 650");

        // 2. Clean pharmacy test for Customer Khata, Refill Rx & Shift Z-Report exact math
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String email = "shift." + suffix + "@test.local";
        String verificationToken = verifyEmailAndGetToken(email);
        String regRes = mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pharmacyName": "Shift Khata Clinic %s",
                                  "ownerName": "Shift Owner",
                                  "username": "shift_%s",
                                  "email": "%s",
                                  "emailVerificationToken": "%s",
                                  "password": "Pass@123",
                                  "confirmPassword": "Pass@123",
                                  "quickPin": "4455",
                                  "confirmQuickPin": "4455",
                                  "drugLicenseNo": "SK-%s",
                                  "confirmDrugLicenseNo": "SK-%s",
                                  "taxId": "TAX-SK-%s",
                                  "confirmTaxId": "TAX-SK-%s",
                                  "address": "22 Square Rd",
                                  "phone": "+977-9812345678",
                                  "currencySymbol": "Rs",
                                  "calendarMode": "AD_ONLY",
                                  "receiptPaperSize": "80MM"
                                }
                                """.formatted(suffix, suffix, email, verificationToken, suffix, suffix, suffix, suffix)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(regRes).get("token").asString();

        JsonNode customCounter = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/terminals")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"displayName\":\"Express Care Counter\",\"terminalType\":\"HYBRID\",\"receiptPaperSize\":\"80MM\"}"))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long shiftTermId = customCounter.get("id").asLong();
        String shiftTermCode = customCounter.get("code").asString();

        long supId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/suppliers")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Shift Supply\",\"contactPerson\":\"Kiran\",\"phone\":\"111\",\"taxId\":\"T2\",\"address\":\"Pokhara\"}"))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        long medId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/catalog")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "sku": "SK-M1",
                                          "barcode": "8908880001",
                                          "brandName": "CardioCare 40",
                                          "genericSalt": "Telmisartan 40 mg",
                                          "manufacturer": "HealPharma",
                                          "dosageForm": "TABLET",
                                          "unitType": "STRIP",
                                          "unitsPerPack": 10,
                                          "hsnOrCategoryCode": "HSN-3004",
                                          "taxRatePercent": 0.00,
                                          "drugSchedule": "GENERAL",
                                          "reorderLevelBaseUnits": 10,
                                          "active": true
                                        }
                                        """))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        JsonNode poJson = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/purchases")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "supplierId": %d,
                                          "invoiceNumber": "PO-SK-1",
                                          "invoiceDate": "2026-11-28",
                                          "notes": "Shift stock",
                                          "items": [
                                            {"itemId": %d, "batchNumber": "CC40B1", "expiryDate": "2028-09-01", "packsQuantity": 10, "freePacksQuantity": 0, "purchaseRatePerPack": 140.00, "mrpPerPack": 200.00}
                                          ]
                                        }
                                        """.formatted(supId, medId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long batchId = poJson.get("items").get(0).get("batchId").asLong();

        // Create Chronic Khata Customer with limit 500.00
        long customerId = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/customers")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "name": "Sita Gurung",
                                          "phone": "+977-9841009900",
                                          "address": "Lakeside",
                                          "creditLimit": 500.00,
                                          "chronicNotes": "Hypertension · CardioCare 40 daily"
                                        }
                                        """))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("id").asLong();

        // Open Cash Drawer Shift on Express Care Counter with Rs 1000.00 float
        JsonNode openShift = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/shifts/open")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", shiftTermCode)
                                .header("X-Terminal-Id", String.valueOf(shiftTermId))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"openingCashFloat\":1000.00,\"notes\":\"Morning shift\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("OPEN"))
                        .andExpect(jsonPath("$.terminalDisplayName").value("Express Care Counter"))
                        .andReturn().getResponse().getContentAsString()
        );
        long shiftId = openShift.get("id").asLong();
        assertThat(openShift.get("shiftNumber").asString()).startsWith("SHF-");

        // Block CREDIT_ACCOUNT sale exceeding credit limit (600.00 > 500.00)
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Terminal-Code", shiftTermCode)
                        .header("X-Terminal-Id", String.valueOf(shiftTermId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": %d,
                                  "customerName": "Sita Gurung",
                                  "customerPhone": "+977-9841009900",
                                  "items": [
                                    {"itemId": %d, "sellUnitMode": "PACK", "quantity": 3, "discountPercent": 0}
                                  ],
                                  "payments": [
                                    {"paymentMode": "CREDIT_ACCOUNT", "amount": 600.00, "referenceNo": ""}
                                  ]
                                }
                                """.formatted(customerId, medId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREDIT_LIMIT_EXCEEDED"));

        // Credit sale Rs 200.00 (1 pack = 10 tabs @ 20/tab)
        JsonNode creditBill = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", shiftTermCode)
                                .header("X-Terminal-Id", String.valueOf(shiftTermId))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "customerId": %d,
                                          "customerName": "Sita Gurung",
                                          "customerPhone": "+977-9841009900",
                                          "items": [
                                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                                          ],
                                          "payments": [
                                            {"paymentMode": "CREDIT_ACCOUNT", "amount": 200.00, "referenceNo": ""}
                                          ]
                                        }
                                        """.formatted(customerId, medId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long creditBillId = creditBill.get("id").asLong();
        long creditBillItemId = creditBill.get("items").get(0).get("id").asLong();

        // Cash Khata Repayment Rs 50.00
        mockMvc.perform(post("/api/v1/customers/" + customerId + "/repayments")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Terminal-Code", shiftTermCode)
                        .header("X-Terminal-Id", String.valueOf(shiftTermId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":50.00,\"paymentMode\":\"CASH\",\"referenceNo\":\"RCPT-1\",\"notes\":\"Part payment\"}"))
                .andExpect(status().isCreated());

        // Customer Credit Note return of 2 tabs (Rs 40.00) -> remaining Khata balance 200 - 50 - 40 = 110.00
        mockMvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Terminal-Code", shiftTermCode)
                        .header("X-Terminal-Id", String.valueOf(shiftTermId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalBillId": %d,
                                  "customerId": %d,
                                  "returnReason": "EXCESS_QUANTITY",
                                  "refundMode": "CUSTOMER_CREDIT_NOTE",
                                  "items": [
                                    {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 2, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                  ]
                                }
                                """.formatted(creditBillId, customerId, creditBillItemId, medId, batchId)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(110.0));

        // Verify Refill Last Rx returns CardioCare 40
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/last-rx")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].brandName").value("CardioCare 40"));

        // Cash sale Rs 200.00 + Cash Refund Return 1 tab (Rs 20.00)
        JsonNode cashBill = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/bills/finalize")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", shiftTermCode)
                                .header("X-Terminal-Id", String.valueOf(shiftTermId))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "customerName": "Cash Walkin",
                                          "items": [
                                            {"itemId": %d, "sellUnitMode": "PACK", "quantity": 1, "discountPercent": 0}
                                          ],
                                          "payments": [
                                            {"paymentMode": "CASH", "amount": 200.00, "referenceNo": ""}
                                          ]
                                        }
                                        """.formatted(medId)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        );
        long cashBillId = cashBill.get("id").asLong();
        long cashBillItemId = cashBill.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Terminal-Code", shiftTermCode)
                        .header("X-Terminal-Id", String.valueOf(shiftTermId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalBillId": %d,
                                  "returnReason": "EXCESS_QUANTITY",
                                  "refundMode": "CASH",
                                  "items": [
                                    {"originalBillItemId": %d, "itemId": %d, "batchId": %d, "returnedBaseUnits": 1, "stockDisposition": "RESELLABLE_TO_BATCH"}
                                  ]
                                }
                                """.formatted(cashBillId, cashBillItemId, medId, batchId)))
                .andExpect(status().isCreated());

        // Expected Cash = Opening (1000) + CashSales (200) + CashKhataRepayments (50) - CashRefunds (20) = 1230.00
        // Counted Cash = 1245.00 -> Cash Variance = +15.00
        JsonNode closedShift = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/shifts/" + shiftId + "/close")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Terminal-Code", shiftTermCode)
                                .header("X-Terminal-Id", String.valueOf(shiftTermId))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"countedCash\":1245.00,\"notes\":\"Evening Z-Report\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("CLOSED"))
                        .andExpect(jsonPath("$.terminalDisplayName").value("Express Care Counter"))
                        .andReturn().getResponse().getContentAsString()
        );

        assertThat(new BigDecimal(closedShift.get("cashSalesTotal").asString())).isEqualByComparingTo("200.00");
        assertThat(new BigDecimal(closedShift.get("creditSalesTotal").asString())).isEqualByComparingTo("200.00");
        assertThat(new BigDecimal(closedShift.get("creditRepaymentsCashTotal").asString())).isEqualByComparingTo("50.00");
        assertThat(new BigDecimal(closedShift.get("cashRefundsTotal").asString())).isEqualByComparingTo("20.00");
        assertThat(new BigDecimal(closedShift.get("expectedCash").asString())).isEqualByComparingTo("1230.00");
        assertThat(new BigDecimal(closedShift.get("cashVariance").asString())).isEqualByComparingTo("15.00");
    }

    private long fetchBatchAvailable(String token, long itemId, long batchId) throws Exception {
        JsonNode inv = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/inventory")
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        for (JsonNode entry : inv) {
            if (entry.get("item").get("id").asLong() == itemId) {
                for (JsonNode b : entry.get("batches")) {
                    if (b.get("id").asLong() == batchId) {
                        return b.get("baseUnitsAvailable").asLong();
                    }
                }
            }
        }
        throw new AssertionError("Batch " + batchId + " not found in inventory response");
    }

    private String verifyEmailAndGetToken(String email) throws Exception {
        AtomicReference<String> capturedOtp = new AtomicReference<>();
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        doAnswer(inv -> {
            MimeMessage mime = inv.getArgument(0);
            String subject = mime.getSubject();
            if (subject != null) {
                Matcher matcher = Pattern.compile("(\\d{6})").matcher(subject);
                if (matcher.find()) {
                    capturedOtp.set(matcher.group(1));
                }
            }
            return null;
        }).when(mailSender).send(any(MimeMessage.class));

        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isOk());

        MvcResult verifyRes = mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "otp", capturedOtp.get()))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(verifyRes.getResponse().getContentAsString()).get("emailVerificationToken").asString();
    }

    private String login(String username, String password, String tenantSlug, String terminalCode) throws Exception {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("username", username);
        map.put("password", password);
        if (tenantSlug != null) map.put("tenantSlug", tenantSlug);
        if (terminalCode != null) map.put("terminalCode", terminalCode);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(map)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asString();
    }
}
