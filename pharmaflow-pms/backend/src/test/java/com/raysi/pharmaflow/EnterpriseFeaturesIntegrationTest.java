package com.raysi.pharmaflow;

import com.raysi.pharmaflow.inventory.ocr.GeminiVisionClient;
import com.raysi.pharmaflow.inventory.ocr.InvoiceOcrDtos;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "pharmaflow.mail.enabled=true")
class EnterpriseFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private JavaMailSender mailSender;

    @MockitoBean
    private GeminiVisionClient geminiVisionClient;

    @Test
    void aiInvoiceScannerHybridPdfBoxGeminiEncryptionAndAtomicCommit() throws Exception {
        RegisteredTenant tenant = registerFreshTenant("scanner");
        String token = tenant.token();

        // 1. Seed existing catalog medicines ("Dolo 650" and "Augmentin 625 Duo") for fuzzy & dosage-stripping matching
        long doloId = createMedicine(token, "DOLO-650-SCAN", "Dolo 650", "Paracetamol 650 mg", 15);
        long augmentinId = createMedicine(token, "AUG-625-SCAN", "Augmentin 625 Duo", "Amoxicillin 500mg + Clavulanic Acid 125mg", 10);

        // 2a. Stage 1 Offline PDFBox (no Gemini key saved yet): delimited digital PDF -> PDFBOX_DIGITAL
        byte[] digitalPdf = buildDigitalInvoicePdf(
                "Supplier: MediSupply Nepal Pvt Ltd",
                "Invoice No: PO-PDF-901",
                "Invoice Date: 2026-11-28",
                "Dolo 650 | DL-901 | 2028-06-30 | 5 | 1 | 15 | 25.00 | 32.00 | 0 | 125.00",
                "CardioMax 50mg | CM-102 | 2028-09-30 | 2 | 0 | 10 | 80.00 | 110.00 | 13 | 180.80",
                "Grand Total: 305.80"
        );
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "wholesale-digital.pdf", "application/pdf", digitalPdf
        );
        MvcResult pdfScanRes = mockMvc.perform(multipart("/api/v1/purchases/scan-invoice")
                        .file(pdfFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionEngine").value("PDFBOX_DIGITAL"))
                .andExpect(jsonPath("$.itemsDetected").value(2))
                .andExpect(jsonPath("$.supplierInvoiceNumber").value("PO-PDF-901"))
                .andReturn();

        JsonNode pdfJson = objectMapper.readTree(pdfScanRes.getResponse().getContentAsString());
        assertThat(pdfJson.get("lineItems").get(0).get("matchedMedicineId").asLong()).isEqualTo(doloId);
        assertThat(pdfJson.get("lineItems").get(0).get("confidenceStatus").asString()).isEqualTo("READY_GREEN");
        assertThat(pdfJson.get("lineItems").get(1).get("createNewCatalogItem").asBoolean()).isTrue();
        assertThat(new BigDecimal(pdfJson.get("discrepancy").asString())).isEqualByComparingTo("0.00");

        // 2b. Coordinate-aware PDFBox table test: multi-line wrapped brand/salt/manufacturer cells
        // must NOT turn "Lifesciences" or "(Psychotropic) · Helix Clinical" into fake rows,
        // and "Augmentin 625 Duo Tablet" must auto-match "Augmentin 625 Duo" cleanly.
        byte[] coordTablePdf = buildCoordinateWholesaleTablePdf();
        MockMultipartFile coordFile = new MockMultipartFile(
                "file", "everest-wholesale-table.pdf", "application/pdf", coordTablePdf
        );
        MvcResult coordScanRes = mockMvc.perform(multipart("/api/v1/purchases/scan-invoice")
                        .file(coordFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionEngine").value("PDFBOX_DIGITAL"))
                .andExpect(jsonPath("$.itemsDetected").value(3))
                .andReturn();
        JsonNode coordJson = objectMapper.readTree(coordScanRes.getResponse().getContentAsString());
        JsonNode coordItems = coordJson.get("lineItems");
        assertThat(coordItems.get(0).get("rawMedicineName").asString()).contains("Augmentin 625 Duo");
        assertThat(coordItems.get(0).get("matchedMedicineId").asLong()).isEqualTo(augmentinId);
        assertThat(coordItems.get(0).get("confidenceStatus").asString()).isEqualTo("READY_GREEN");
        assertThat(coordItems.get(0).get("manufacturerGuess").asString()).isEqualTo("GSK");
        assertThat(new BigDecimal(coordItems.get(0).get("mrpPerPack").asString())).isEqualByComparingTo("210.00");
        assertThat(new BigDecimal(coordItems.get(0).get("purchaseRatePerPack").asString())).isEqualByComparingTo("168.00");
        assertThat(new BigDecimal(coordItems.get(0).get("discountPercent").asString())).isEqualByComparingTo("5.00");
        assertThat(new BigDecimal(coordItems.get(0).get("printedLineTotal").asString())).isEqualByComparingTo("3192.00");
        assertThat(coordItems.get(1).get("rawMedicineName").asString()).isEqualTo("Atorva 20 Tablet");
        assertThat(coordItems.get(1).get("manufacturerGuess").asString()).isEqualTo("Zydus Lifesciences");
        assertThat(coordItems.get(2).get("rawMedicineName").asString()).isEqualTo("Alpramed 0.5 Tablet");
        assertThat(coordItems.get(2).get("manufacturerGuess").asString()).isEqualTo("Helix Clinical");

        // 3. Encrypt & save custom Gemini API key, confirm plaintext never leaves API or DB
        String fakeKey = "AIzaSyTestSecretKey9876543210";
        mockMvc.perform(put("/api/v1/settings/ai")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "aiScannerEnabled": true,
                                  "geminiApiKey": "%s",
                                  "clearCustomKey": false,
                                  "preferredVisionModel": "gemini-2.5-flash"
                                }
                                """.formatted(fakeKey)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasCustomKey").value(true))
                .andExpect(jsonPath("$.maskedKeyHint").value("AIza••••••••3210"));

        String rawDtoBody = mockMvc.perform(get("/api/v1/settings/ai")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(rawDtoBody).doesNotContain(fakeKey);

        String dbCipher = jdbcTemplate.queryForObject(
                "SELECT gemini_api_key_encrypted FROM tenant_ai_settings WHERE tenant_id = ?",
                String.class,
                tenant.tenantId()
        );
        assertThat(dbCipher).isNotBlank().doesNotContain(fakeKey);

        // 4. Priority Gemini routing: with a configured key, BOTH digital PDF & scanned PDF route to GEMINI_2_5_FLASH
        when(geminiVisionClient.extractFromImages(anyString(), anyString(), anyList(), anyString(), any()))
                .thenReturn(new InvoiceOcrDtos.GeminiExtractedInvoice(
                        "Himalayan Pharma Wholesale",
                        "GEM-INV-77",
                        "2026-11-28",
                        new BigDecimal("180.00"),
                        List.of(new InvoiceOcrDtos.GeminiExtractedLine(
                                "NeuroCalm 10mg",
                                "Escitalopram 10 mg",
                                "TABLET",
                                "NC-88",
                                "2028-10-31",
                                3,
                                0,
                                10,
                                new BigDecimal("85.00"),
                                new BigDecimal("60.00"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                new BigDecimal("180.00")
                        ))
                ));

        mockMvc.perform(multipart("/api/v1/purchases/scan-invoice")
                        .file(pdfFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionEngine").value("GEMINI_2_5_FLASH"))
                .andExpect(jsonPath("$.supplierInvoiceNumber").value("GEM-INV-77"));

        byte[] blankScannedPdf = buildBlankPdf();
        MockMultipartFile scannedFile = new MockMultipartFile(
                "file", "scanned-bill.pdf", "application/pdf", blankScannedPdf
        );
        MvcResult gemScanRes = mockMvc.perform(multipart("/api/v1/purchases/scan-invoice")
                        .file(scannedFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionEngine").value("GEMINI_2_5_FLASH"))
                .andExpect(jsonPath("$.itemsDetected").value(1))
                .andReturn();

        UUID gemScanId = UUID.fromString(objectMapper.readTree(gemScanRes.getResponse().getContentAsString()).get("scanId").asString());

        // 5. Commit verified rows atomically (creates new Supplier + new Catalog SKU + Batch + AI_INVOICE_COMMITTED log)
        String commitPayload = """
                {
                  "scanId": "%s",
                  "supplierId": null,
                  "createNewSupplierName": "Himalayan Pharma Wholesale",
                  "invoiceNumber": "GEM-INV-77",
                  "invoiceDate": "2026-11-28",
                  "notes": "Verified from scan",
                  "items": [
                    {
                      "existingMedicineId": %d,
                      "createNewCatalogItem": false,
                      "batchNumber": "DL-901",
                      "expiryDate": "2028-06-30",
                      "packQuantity": 5,
                      "freePackQuantity": 1,
                      "purchaseRatePerPack": 25.00,
                      "mrpPerPack": 32.00
                    },
                    {
                      "existingMedicineId": null,
                      "createNewCatalogItem": true,
                      "brandName": "NeuroCalm 10mg",
                      "genericSalt": "Escitalopram 10 mg",
                      "dosageForm": "TABLET",
                      "unitType": "STRIP",
                      "unitsPerPack": 10,
                      "taxRatePercent": 0.00,
                      "drugSchedule": "GENERAL",
                      "batchNumber": "NC-88",
                      "expiryDate": "2028-10-31",
                      "packQuantity": 3,
                      "freePackQuantity": 0,
                      "purchaseRatePerPack": 60.00,
                      "mrpPerPack": 85.00
                    }
                  ]
                }
                """.formatted(gemScanId, doloId);

        mockMvc.perform(post("/api/v1/purchases/commit-scanned")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(commitPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoiceNumber").value("GEM-INV-77"))
                .andExpect(jsonPath("$.supplierName").value("Himalayan Pharma Wholesale"));

        String scanLogs = mockMvc.perform(get("/api/v1/purchases/scan-logs")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(scanLogs).contains("COMMITTED_TO_PURCHASE");

        String inventoryAfter = mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(inventoryAfter).contains("NeuroCalm 10mg").contains("NC-88").contains("DL-901");

        Long aiAuditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE tenant_id = ? AND action_type = 'AI_INVOICE_COMMITTED'",
                Long.class,
                tenant.tenantId()
        );
        assertThat(aiAuditCount).isGreaterThanOrEqualTo(1L);
    }

    @Test
    void khataSortingFilteringAndCreditCalculationsAreAccurate() throws Exception {
        RegisteredTenant tenant = registerFreshTenant("khata");
        String token = tenant.token();

        // Seed inventory so credit bills can deduct real stock
        long medId = createMedicine(token, "KHATA-M1", "Cetirizine 10", "Cetirizine 10 mg", 10);
        long supId = createSupplier(token, "Valley Distributors");
        mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "KH-PO-1",
                                  "invoiceDate": "2026-11-28",
                                  "notes": "Seed stock",
                                  "items": [
                                    {"itemId": %d, "batchNumber": "KH-B1", "expiryDate": "2028-11-30", "packsQuantity": 100, "freePacksQuantity": 0, "purchaseRatePerPack": 60.00, "mrpPerPack": 100.00}
                                  ]
                                }
                                """.formatted(supId, medId)))
                .andExpect(status().isCreated());

        // Create 3 customers with distinct credit limits & chronic flags
        long aaravId = createCustomer(token, "Aarav Sharma", "9801000001", new BigDecimal("1000.00"), "");
        long zaraId = createCustomer(token, "Zara Karki", "9801000002", new BigDecimal("5000.00"), "Chronic Hypertension");
        createCustomer(token, "Bikram Thapa", "9801000003", new BigDecimal("2000.00"), "");

        // Charge Aarav 900 (90% of 1000 -> NEAR_LIMIT + DUE)
        finalizeCreditBill(token, medId, 9, aaravId, "Aarav Sharma", "9801000001");
        // Charge Zara 1500 (30% of 5000 -> CHRONIC + DUE)
        finalizeCreditBill(token, medId, 15, zaraId, "Zara Karki", "9801000002");

        // Sort by balance DESC -> [Zara (1500), Aarav (900), Bikram (0)]
        JsonNode byBalanceDesc = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("sortBy", "balance")
                        .param("sortDir", "DESC")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(byBalanceDesc)).containsExactly("Zara Karki", "Aarav Sharma", "Bikram Thapa");

        // Sort by name ASC -> [Aarav, Bikram, Zara]
        JsonNode byNameAsc = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("sortBy", "name")
                        .param("sortDir", "ASC")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(byNameAsc)).containsExactly("Aarav Sharma", "Bikram Thapa", "Zara Karki");

        // Sort by availableCredit ASC -> [Aarav (100), Bikram (2000), Zara (3500)]
        JsonNode byAvailAsc = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("sortBy", "availableCredit")
                        .param("sortDir", "ASC")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(byAvailAsc)).containsExactly("Aarav Sharma", "Bikram Thapa", "Zara Karki");

        // Quick filters
        JsonNode nearLimit = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("filter", "NEAR_LIMIT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(nearLimit)).containsExactly("Aarav Sharma");

        JsonNode chronic = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("filter", "CHRONIC")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(chronic)).containsExactly("Zara Karki");

        JsonNode due = objectMapper.readTree(mockMvc.perform(get("/api/v1/customers")
                        .param("filter", "DUE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(namesOf(due)).containsExactly("Zara Karki", "Aarav Sharma");
    }

    @Test
    void securityHardeningVerifyLockStaffResetSelfChangeForgotPasswordAndTokenRevocation() throws Exception {
        RegisteredTenant tenant = registerFreshTenant("sec");
        String adminToken = tenant.token();
        String adminPass = tenant.password();
        String slug = tenant.tenantSlug();

        // 1. Server unlock / verify-credentials checks
        mockMvc.perform(post("/api/v1/auth/verify-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"WrongPassword1\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(post("/api/v1/auth/verify-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", adminPass))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        // 2. Create Pharmacist user & capture JWT before reset
        MvcResult staffCreated = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "pharm_%s",
                                  "email": "pharm.%s@clinic.local",
                                  "fullName": "Sita Pharmacist",
                                  "password": "Staff@123",
                                  "pin": "5566",
                                  "role": "PHARMACIST"
                                }
                                """.formatted(tenant.suffix(), tenant.suffix())))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode staffJson = objectMapper.readTree(staffCreated.getResponse().getContentAsString());
        long staffId = staffJson.get("id").asLong();
        String staffUsername = staffJson.get("username").asString();

        String staffOldToken = login(staffUsername, "Staff@123", slug, "Counter-1");

        // Edit staff account details (name + email + role + active)
        mockMvc.perform(put("/api/v1/users/" + staffId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Sita Gurung",
                                  "email": "sita.updated@clinic.local",
                                  "role": "PHARMACIST",
                                  "active": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Sita Gurung"));

        // Reset staff credentials fails with wrong Admin password
        mockMvc.perform(post("/api/v1/users/" + staffId + "/reset-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "adminCurrentPassword": "WrongPassword9",
                                  "newPassword": "NewStaff@99",
                                  "confirmNewPassword": "NewStaff@99"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_ADMIN_PASSWORD"));

        // Reset staff credentials succeeds with valid Admin current password -> revokes old JWT!
        mockMvc.perform(post("/api/v1/users/" + staffId + "/reset-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adminCurrentPassword", adminPass,
                                "newPassword", "NewStaff@99",
                                "confirmNewPassword", "NewStaff@99",
                                "newPin", "6677",
                                "confirmNewPin", "6677"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + staffOldToken))
                .andExpect(status().isUnauthorized());

        assertThat(login(staffUsername, "NewStaff@99", slug, "Counter-1")).isNotBlank();

        // 3. Admin Self-Service Credential Change requires Email OTP & dispatches Security Alert email
        mockMvc.perform(post("/api/v1/auth/change-my-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", adminPass,
                                "newPassword", "Rotated@2026",
                                "confirmNewPassword", "Rotated@2026"
                        ))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ADMIN_OTP_REQUIRED"));

        AtomicReference<String> securityOtpRef = new AtomicReference<>();
        List<String> subjects = new CopyOnWriteArrayList<>();
        configureMailCapture(securityOtpRef, subjects);

        mockMvc.perform(post("/api/v1/auth/send-security-otp")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedEmail").isNotEmpty());

        MvcResult changedRes = mockMvc.perform(post("/api/v1/auth/change-my-credentials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", adminPass,
                                "newPassword", "Rotated@2026",
                                "confirmNewPassword", "Rotated@2026",
                                "securityOtp", securityOtpRef.get()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String rotatedAdminToken = objectMapper.readTree(changedRes.getResponse().getContentAsString()).get("token").asString();
        assertThat(subjects).anyMatch(s -> s.contains("Security Alert"));

        // Previous Admin token must now fail with 401
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isUnauthorized());

        // 4. Forgot Admin Password / PIN Email OTP recovery flow
        AtomicReference<String> recoveryOtpRef = new AtomicReference<>();
        List<String> recSubjects = new CopyOnWriteArrayList<>();
        configureMailCapture(recoveryOtpRef, recSubjects);

        mockMvc.perform(post("/api/v1/auth/forgot-password/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", tenant.email(),
                                "tenantSlug", slug
                        ))))
                .andExpect(status().isOk());

        MvcResult verifyRec = mockMvc.perform(post("/api/v1/auth/forgot-password/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", tenant.email(),
                                "tenantSlug", slug,
                                "otp", recoveryOtpRef.get()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andReturn();
        String recToken = objectMapper.readTree(verifyRec.getResponse().getContentAsString()).get("recoveryToken").asString();

        mockMvc.perform(post("/api/v1/auth/forgot-password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", tenant.email(),
                                "tenantSlug", slug,
                                "recoveryToken", recToken,
                                "newPassword", "Recovered@99",
                                "confirmNewPassword", "Recovered@99",
                                "newPin", "9191",
                                "confirmNewPin", "9191"
                        ))))
                .andExpect(status().isNoContent());

        // Rotated token invalidated too; new password logs in cleanly
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + rotatedAdminToken))
                .andExpect(status().isUnauthorized());
        assertThat(login(tenant.username(), "Recovered@99", slug, "Counter-1")).isNotBlank();
    }

    @Test
    void logoUploadFetchResetAndRealtimeEventDrivenAutoBackups() throws Exception {
        RegisteredTenant tenant = registerFreshTenant("autobk");
        String token = tenant.token();
        String slug = tenant.tenantSlug();

        // 1. Immediate async baseline snapshot on TenantRegisteredEvent (<slug>_init_*.pfbackup.enc)
        JsonNode initBackups = waitForBackupMatch(token, "_init_");
        String initPath = "";
        for (JsonNode row : initBackups.get("history")) {
            if (row.get("filename").asString().contains("_init_")) {
                initPath = row.get("storagePath").asString();
                break;
            }
        }
        assertThat(initPath).isNotBlank();
        assertThat(Files.exists(Path.of(initPath))).isTrue();

        // 2. Mutation triggers debounced auto-snapshot asynchronously (AUTO_DEBOUNCE)
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "cash_%s",
                                  "fullName": "Debounce Cashier",
                                  "password": "Cashier@123",
                                  "pin": "3232",
                                  "role": "CASHIER"
                                }
                                """.formatted(tenant.suffix())))
                .andExpect(status().isCreated());

        JsonNode afterMutation = waitForBackupMatch(token, "_auto_");
        assertThat(afterMutation.get("history").size()).isGreaterThanOrEqualTo(2);

        // 3. Logo Upload + Public Fetch (PNG bytes) + Reset back to /logo.svg
        byte[] pngBytes = buildTinyPng();
        MockMultipartFile logoFile = new MockMultipartFile("file", "brand-mark.png", "image/png", pngBytes);
        mockMvc.perform(multipart("/api/v1/tenant/logo")
                        .file(logoFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl", startsWith("/api/v1/tenant/logo/" + slug)));

        byte[] fetchedLogo = mockMvc.perform(get("/api/v1/tenant/logo/" + slug))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(fetchedLogo).isEqualTo(pngBytes);

        mockMvc.perform(delete("/api/v1/tenant/logo")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").value("/logo.svg"));

        // 4. Sliding session refresh works seamlessly across restarts and SSE event stream connects cleanly
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.tenantSlug").value(slug))
                .andExpect(jsonPath("$.storeSettings.logoUrl").value("/logo.svg"));

        mockMvc.perform(get("/api/v1/events/stream")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void enterpriseSaasControlPlaneOverviewQuotasForceBackupAndMandatorySuspension() throws Exception {
        RegisteredTenant tenant = registerFreshTenant("saas");
        String tenantToken = tenant.token();
        UUID tenantId = tenant.tenantId();
        String superToken = login("superadmin@pharmaflow.io", "Super@123", "pharmaflow-platform", null);

        // 1. Platform executive overview + zero-PII tenant inspector
        mockMvc.perform(get("/api/v1/platform/overview")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPharmacies").isNumber())
                .andExpect(jsonPath("$.backupCompliancePercent").isNumber());

        MvcResult detailsRes = mockMvc.perform(get("/api/v1/platform/tenants/" + tenantId + "/details")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.tenantSlug").value(tenant.tenantSlug()))
                .andExpect(jsonPath("$.terminals").isArray())
                .andReturn();
        assertThat(detailsRes.getResponse().getContentAsString()).doesNotContain("patientName");

        // 2. Enforce terminal quota = 1 and aiScannerEnabled = false from SaaS Control Plane
        mockMvc.perform(patch("/api/v1/platform/tenants/" + tenantId + "/controls")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subscriptionTier": "PRO",
                                  "trialEndsAt": null,
                                  "maxTerminals": 1,
                                  "maxStaffSeats": 5,
                                  "aiScannerEnabled": false,
                                  "multiCloudBackupEnabled": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionTier").value("PRO"))
                .andExpect(jsonPath("$.maxTerminals").value(1))
                .andExpect(jsonPath("$.aiScannerEnabled").value(false));

        // Pharmacy trying to exceed 1 counter hits TERMINAL_QUOTA_EXCEEDED
        mockMvc.perform(post("/api/v1/terminals")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Overflow Counter\",\"terminalType\":\"POS_COUNTER\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TERMINAL_QUOTA_EXCEEDED"));

        // Pharmacy trying AI scan when disabled at platform level hits AI_SCANNER_DISABLED_BY_PLATFORM
        MockMultipartFile dummyPdf = new MockMultipartFile("file", "inv.pdf", "application/pdf", buildBlankPdf());
        mockMvc.perform(multipart("/api/v1/purchases/scan-invoice")
                        .file(dummyPdf)
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("AI_SCANNER_DISABLED_BY_PLATFORM"));

        // 3. Force snapshot from platform console
        mockMvc.perform(post("/api/v1/platform/tenants/" + tenantId + "/force-backup")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triggeredBy").value("PLATFORM_ADMIN"));

        // 4. Mandatory suspension reason + immediate access block + reactivation
        mockMvc.perform(patch("/api/v1/platform/tenants/" + tenantId + "/status")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"   \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUSPENSION_REASON_REQUIRED"));

        mockMvc.perform(patch("/api/v1/platform/tenants/" + tenantId + "/status")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"Compliance hold test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/settings")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/v1/platform/tenants/" + tenantId + "/status")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\",\"reason\":\"Resolved hold\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(login(tenant.username(), tenant.password(), tenant.tenantSlug(), "Counter-1")).isNotBlank();
    }

    private RegisteredTenant registerFreshTenant(String tag) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String email = tag + "." + suffix + "@clinic.local";
        String username = tag + "_adm_" + suffix;
        String password = "Pass@" + suffix + "1";

        AtomicReference<String> otpRef = new AtomicReference<>();
        List<String> subjects = new CopyOnWriteArrayList<>();
        configureMailCapture(otpRef, subjects);

        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isOk());

        MvcResult verRes = mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "otp", otpRef.get()))))
                .andExpect(status().isOk())
                .andReturn();
        String emailToken = objectMapper.readTree(verRes.getResponse().getContentAsString())
                .get("emailVerificationToken").asString();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pharmacyName", "Enterprise Test " + tag + " " + suffix);
        body.put("ownerName", "Dr Test Owner");
        body.put("username", username);
        body.put("email", email);
        body.put("emailVerificationToken", emailToken);
        body.put("password", password);
        body.put("confirmPassword", password);
        body.put("quickPin", "4321");
        body.put("confirmQuickPin", "4321");
        body.put("drugLicenseNo", "DL-" + tag + "-" + suffix);
        body.put("confirmDrugLicenseNo", "DL-" + tag + "-" + suffix);
        body.put("taxId", "PAN-" + tag + "-" + suffix);
        body.put("confirmTaxId", "PAN-" + tag + "-" + suffix);
        body.put("address", "100 Clinical Plaza");
        body.put("phone", "+977-980000" + suffix.substring(0, 4));
        body.put("initialCounterName", "Main Counter");
        body.put("currencySymbol", "Rs");
        body.put("calendarMode", "AD_ONLY");
        body.put("receiptPaperSize", "80MM");

        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(regRes.getResponse().getContentAsString());
        return new RegisteredTenant(
                UUID.fromString(json.get("user").get("tenantId").asString()),
                json.get("user").get("tenantSlug").asString(),
                username,
                email,
                password,
                json.get("token").asString(),
                suffix
        );
    }

    private void configureMailCapture(AtomicReference<String> otpRef, List<String> subjects) {
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        doAnswer(inv -> {
            MimeMessage mime = inv.getArgument(0);
            String subject = mime.getSubject();
            if (subject != null) {
                subjects.add(subject);
                Matcher sm = Pattern.compile("(\\d{6})").matcher(subject);
                if (sm.find()) {
                    otpRef.set(sm.group(1));
                }
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            mime.writeTo(baos);
            String raw = baos.toString(StandardCharsets.UTF_8);
            Matcher bm = Pattern.compile("\\b(\\d{6})\\b").matcher(raw);
            if (otpRef.get() == null && bm.find()) {
                otpRef.set(bm.group(1));
            }
            return null;
        }).when(mailSender).send(any(MimeMessage.class));
    }

    private JsonNode waitForBackupMatch(String token, String needle) throws Exception {
        for (int attempt = 0; attempt < 30; attempt++) {
            String body = mockMvc.perform(get("/api/v1/backups")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            JsonNode tree = objectMapper.readTree(body);
            for (JsonNode row : tree.get("history")) {
                if (row.get("filename").asString().contains(needle)) {
                    return tree;
                }
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Timed out waiting for async backup matching: " + needle);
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
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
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
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createCustomer(
            String token,
            String name,
            String phone,
            BigDecimal creditLimit,
            String chronicNotes
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "phone", phone,
                                "address", "Patan",
                                "creditLimit", creditLimit,
                                "chronicNotes", chronicNotes
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private void finalizeCreditBill(
            String token,
            long itemId,
            int packs,
            long customerId,
            String customerName,
            String phone
    ) throws Exception {
        BigDecimal total = BigDecimal.valueOf(packs).multiply(new BigDecimal("100.00"));
        String payload = """
                {
                  "customerId": %d,
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "billDiscountPercent": 0,
                  "notes": "Khata test sale",
                  "items": [
                    {
                      "itemId": %d,
                      "sellUnitMode": "PACK",
                      "quantity": %d,
                      "discountPercent": 0
                    }
                  ],
                  "payments": [
                    {
                      "paymentMode": "CREDIT_ACCOUNT",
                      "amount": %s,
                      "referenceNo": "KHATA"
                    }
                  ]
                }
                """.formatted(customerId, customerName, phone, itemId, packs, total.toPlainString());
        mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated());
    }

    private List<String> namesOf(JsonNode arrayNode) {
        List<String> names = new ArrayList<>();
        for (JsonNode n : arrayNode) {
            names.add(n.get("name").asString());
        }
        return names;
    }

    private String login(String username, String password, String tenantSlug, String terminalCode) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        if (tenantSlug != null) body.put("tenantSlug", tenantSlug);
        if (terminalCode != null) body.put("terminalCode", terminalCode);

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
    }

    private static byte[] buildDigitalInvoicePdf(String... lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.COURIER), 10);
                cs.setLeading(14.5f);
                cs.newLineAtOffset(36, 740);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private static byte[] buildCoordinateWholesaleTablePdf() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                drawText(cs, font, 10, 36, 760, "EVEREST MEDICO DISTRIBUTORS PVT. LTD.");
                drawText(cs, font, 9, 36, 744, "Invoice No: EMD-2083-04916   Invoice Date: 2026-11-28");

                // Header
                drawText(cs, font, 8, 30, 710, "#");
                drawText(cs, font, 8, 52, 710, "Item / Medicine & Salt");
                drawText(cs, font, 8, 220, 710, "Batch No.");
                drawText(cs, font, 8, 280, 710, "Expiry");
                drawText(cs, font, 8, 330, 710, "Pack");
                drawText(cs, font, 8, 365, 710, "Qty");
                drawText(cs, font, 8, 395, 710, "Free");
                drawText(cs, font, 8, 425, 710, "MRP");
                drawText(cs, font, 8, 465, 710, "Rate");
                drawText(cs, font, 8, 500, 710, "Disc%");
                drawText(cs, font, 8, 530, 710, "VAT%");
                drawText(cs, font, 8, 560, 710, "Net Amt");

                // Row 1 (multi-line wrapped brand + salt)
                drawText(cs, font, 8, 30, 690, "1");
                drawText(cs, font, 8, 52, 690, "Augmentin 625 Duo");
                drawText(cs, font, 8, 52, 678, "Tablet");
                drawText(cs, font, 7, 52, 666, "Amoxicillin 500mg +");
                drawText(cs, font, 7, 52, 656, "Clavulanic Acid 125mg · GSK");
                drawText(cs, font, 8, 220, 690, "AUG2619A");
                drawText(cs, font, 8, 280, 690, "09/2028");
                drawText(cs, font, 8, 330, 690, "1x10");
                drawText(cs, font, 8, 365, 690, "20");
                drawText(cs, font, 8, 395, 690, "2");
                drawText(cs, font, 8, 425, 690, "210.00");
                drawText(cs, font, 8, 465, 690, "168.00");
                drawText(cs, font, 8, 500, 690, "5.0");
                drawText(cs, font, 8, 530, 690, "0");
                drawText(cs, font, 8, 560, 690, "3,192.00");

                // Row 2 ("Lifesciences" wraps onto next Y line without Batch/Numbers!)
                drawText(cs, font, 8, 30, 636, "2");
                drawText(cs, font, 8, 52, 636, "Atorva 20 Tablet");
                drawText(cs, font, 7, 52, 624, "Atorvastatin 20mg · Zydus");
                drawText(cs, font, 7, 52, 614, "Lifesciences");
                drawText(cs, font, 8, 220, 636, "ATV7714K");
                drawText(cs, font, 8, 280, 636, "06/2028");
                drawText(cs, font, 8, 330, 636, "1x15");
                drawText(cs, font, 8, 365, 636, "15");
                drawText(cs, font, 8, 395, 636, "0");
                drawText(cs, font, 8, 425, 636, "142.00");
                drawText(cs, font, 8, 465, 636, "110.00");
                drawText(cs, font, 8, 500, 636, "2.0");
                drawText(cs, font, 8, 530, 636, "0");
                drawText(cs, font, 8, 560, 636, "1,617.00");

                // Row 3 ("(Psychotropic) · Helix Clinical" wraps onto next Y line)
                drawText(cs, font, 8, 30, 592, "3");
                drawText(cs, font, 8, 52, 592, "Alpramed 0.5 Tablet");
                drawText(cs, font, 7, 52, 580, "Alprazolam 0.5mg");
                drawText(cs, font, 7, 52, 570, "(Psychotropic) · Helix Clinical");
                drawText(cs, font, 8, 220, 592, "ALP5520P");
                drawText(cs, font, 8, 280, 592, "04/2028");
                drawText(cs, font, 8, 330, 592, "1x10");
                drawText(cs, font, 8, 365, 592, "10");
                drawText(cs, font, 8, 395, 592, "0");
                drawText(cs, font, 8, 425, 592, "42.00");
                drawText(cs, font, 8, 465, 592, "32.00");
                drawText(cs, font, 8, 500, 592, "0.0");
                drawText(cs, font, 8, 530, 592, "0");
                drawText(cs, font, 8, 560, 592, "320.00");

                drawText(cs, font, 9, 430, 540, "Grand Total: 5,129.00");
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private static void drawText(
            PDPageContentStream cs,
            PDType1Font font,
            float size,
            float x,
            float y,
            String text
    ) throws Exception {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        cs.endText();
    }

    private static byte[] buildBlankPdf() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private static byte[] buildTinyPng() throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        }
    }

    private record RegisteredTenant(
            UUID tenantId,
            String tenantSlug,
            String username,
            String email,
            String password,
            String token,
            String suffix
    ) {}
}
