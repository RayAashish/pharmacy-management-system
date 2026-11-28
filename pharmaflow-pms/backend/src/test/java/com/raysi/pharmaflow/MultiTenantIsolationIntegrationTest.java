package com.raysi.pharmaflow;

import com.raysi.pharmaflow.backup.service.SnapshotCryptoService;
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "pharmaflow.mail.enabled=true")
class MultiTenantIsolationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SnapshotCryptoService cryptoService;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void tenantIsolationBlocksCrossPharmacyAccessForBatchesInvoicesAndControlledLogs() throws Exception {
        String kenishToken = login("admin", "admin123", "kenish-medico", "Counter-1");
        String everestToken = login("everest_admin", "admin123", "everest-care", "Counter-1");

        // 1. Kenish Medico sees its own catalog (Dolo 650) and NOT Everest's Lorazep-1
        String kenishCatalog = mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(kenishCatalog).contains("Dolo 650");
        assertThat(kenishCatalog).doesNotContain("Lorazep-1");

        // 2. Everest Care sees its own catalog (Lorazep-1) and NOT Kenish's Dolo 650
        String everestCatalog = mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + everestToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(everestCatalog).contains("Lorazep-1");
        assertThat(everestCatalog).doesNotContain("Dolo 650");

        // 3. Controlled Drug Register is strictly isolated per tenant
        String kenishControlled = mockMvc.perform(get("/api/v1/compliance/controlled-register")
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(kenishControlled).contains("Arthur Pendelton");
        assertThat(kenishControlled).doesNotContain("Suman Sharma");

        String everestControlled = mockMvc.perform(get("/api/v1/compliance/controlled-register")
                        .header("Authorization", "Bearer " + everestToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(everestControlled).contains("Suman Sharma");
        assertThat(everestControlled).doesNotContain("Arthur Pendelton");

        // 4. Cross-tenant direct invoice ID lookup & void attempt MUST fail with 404 Not Found
        MvcResult everestBillsRes = mockMvc.perform(get("/api/v1/bills")
                        .header("Authorization", "Bearer " + everestToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode everestBills = objectMapper.readTree(everestBillsRes.getResponse().getContentAsString());
        long everestBillId = everestBills.get(0).get("id").asLong();

        mockMvc.perform(get("/api/v1/bills/" + everestBillId)
                        .header("Authorization", "Bearer " + kenishToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/bills/" + everestBillId + "/void")
                        .header("Authorization", "Bearer " + kenishToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"voidReason\":\"Cross-tenant attack attempt\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void superAdminCanInspectPlatformMetricsWithoutAccessingClinicalLogs() throws Exception {
        // Verify both 'platform' shorthand alias and canonical 'pharmaflow-platform' slug work
        assertThat(login("superadmin@pharmaflow.io", "Super@123", "platform", null)).isNotBlank();
        String superToken = login("superadmin@pharmaflow.io", "Super@123", "pharmaflow-platform", null);

        MvcResult tenantsRes = mockMvc.perform(get("/api/v1/platform/tenants")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andReturn();
        String tenantsBody = tenantsRes.getResponse().getContentAsString();
        assertThat(tenantsBody).contains("kenish-medico");
        assertThat(tenantsBody).contains("everest-care");

        // SUPER_ADMIN must be blocked from accessing clinical controlled logs or POS bills
        mockMvc.perform(get("/api/v1/compliance/controlled-register")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/bills")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void selfServeOnboardingAndAes256BackupEncryptionDecryptionAndRestoreRoundTrip() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String email = "priya." + suffix + "@meridian.local";
        String verificationToken = verifyEmailAndGetToken(email);
        String registerPayload = """
                {
                  "pharmacyName": "Meridian Wellness %s",
                  "ownerName": "Dr. Priya Sharma",
                  "username": "priya_%s",
                  "email": "%s",
                  "emailVerificationToken": "%s",
                  "password": "Pass@123",
                  "confirmPassword": "Pass@123",
                  "quickPin": "7788",
                  "confirmQuickPin": "7788",
                  "drugLicenseNo": "MW-2026-%s",
                  "confirmDrugLicenseNo": "MW-2026-%s",
                  "taxId": "TAX-%s",
                  "confirmTaxId": "TAX-%s",
                  "address": "101 Clinic Lane",
                  "phone": "+977-9811112233",
                  "currencySymbol": "Rs",
                  "calendarMode": "BS_AND_AD",
                  "receiptPaperSize": "80MM",
                  "initialCounterName": "Meridian Front Desk"
                }
                """.formatted(suffix, suffix, email, verificationToken, suffix, suffix, suffix, suffix);

        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.terminalCode").value("Counter-1"))
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        String tenantToken = regJson.get("token").asString();
        String tenantSlug = regJson.get("user").get("tenantSlug").asString();
        assertThat(tenantSlug).startsWith("meridian-wellness-");

        // Create a medicine & supplier inside the new pharmacy
        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Meridian Supply\",\"contactPerson\":\"Raj\",\"phone\":\"555\",\"taxId\":\"T1\",\"address\":\"Addr\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long supplierId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult medRes = mockMvc.perform(post("/api/v1/catalog")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "MW-001",
                                  "barcode": "9988776655",
                                  "brandName": "Meridox 500",
                                  "genericSalt": "Amoxicillin 500mg",
                                  "manufacturer": "Meridian Labs",
                                  "dosageForm": "CAPSULE",
                                  "unitType": "STRIP",
                                  "unitsPerPack": 10,
                                  "hsnOrCategoryCode": "HSN-3004",
                                  "taxRatePercent": 0.00,
                                  "drugSchedule": "GENERAL",
                                  "reorderLevelBaseUnits": 20,
                                  "active": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long medId = objectMapper.readTree(medRes.getResponse().getContentAsString()).get("id").asLong();

        // Trigger AES-256-GCM encrypted backup snapshot
        MvcResult bkRes = mockMvc.perform(post("/api/v1/backups/trigger")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notes\":\"Pre-change snapshot\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.encryptionAlgorithm").value("AES-256-GCM"))
                .andExpect(jsonPath("$.localStatus").value("LOCAL_SAVED"))
                .andReturn();

        JsonNode bkJson = objectMapper.readTree(bkRes.getResponse().getContentAsString());
        long backupId = bkJson.get("id").asLong();
        Path snapshotFile = Path.of(bkJson.get("storagePath").asString());
        assertThat(Files.exists(snapshotFile)).isTrue();

        // Verify raw file on disk is encrypted (does NOT contain plain text medicine name)
        byte[] rawEncrypted = Files.readAllBytes(snapshotFile);
        assertThat(new String(rawEncrypted, StandardCharsets.UTF_8)).doesNotContain("Meridox 500");

        // Verify AES-256-GCM round-trip decryption & download-decrypted endpoint
        byte[] decryptedBytes = cryptoService.decryptAndDecompress(rawEncrypted);
        String decryptedJson = new String(decryptedBytes, StandardCharsets.UTF_8);
        assertThat(decryptedJson).contains("Meridox 500");
        assertThat(decryptedJson).doesNotContain("Dolo 650"); // Tenant isolation inside backup!

        MvcResult dlDecrypted = mockMvc.perform(get("/api/v1/backups/" + backupId + "/download-decrypted")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(dlDecrypted.getResponse().getContentAsString()).contains("Meridox 500");

        // Mutate data after backup (add a purchase increasing stock & adding another item)
        mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "invoiceNumber": "MW-PO-1",
                                  "invoiceDate": "2026-11-28",
                                  "notes": "Post-backup stock",
                                  "items": [
                                    {"itemId": %d, "batchNumber": "B99", "expiryDate": "2028-05-01", "packsQuantity": 5, "freePacksQuantity": 0, "purchaseRatePerPack": 50.00, "mrpPerPack": 80.00}
                                  ]
                                }
                                """.formatted(supplierId, medId)))
                .andExpect(status().isCreated());

        // Restore pre-change snapshot -> post-backup batch B99 should be rolled back cleanly!
        mockMvc.perform(post("/api/v1/backups/" + backupId + "/restore")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backupId").value(backupId));

        String invAfterRestore = mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(invAfterRestore).contains("Meridox 500");
        assertThat(invAfterRestore).doesNotContain("B99");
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
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", email))))
                .andExpect(status().isOk());

        MvcResult verifyRes = mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "otp", capturedOtp.get()))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(verifyRes.getResponse().getContentAsString()).get("emailVerificationToken").asString();
    }

    private String login(String username, String password, String tenantSlug, String terminalCode) throws Exception {
        String body = objectMapper.writeValueAsString(new java.util.LinkedHashMap<String, Object>() {{
            put("username", username);
            put("password", password);
            if (tenantSlug != null) put("tenantSlug", tenantSlug);
            if (terminalCode != null) put("terminalCode", terminalCode);
        }});
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
    }
}
