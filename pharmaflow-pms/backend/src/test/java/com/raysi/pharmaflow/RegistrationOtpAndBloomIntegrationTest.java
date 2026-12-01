package com.raysi.pharmaflow;

import com.raysi.pharmaflow.tenant.config.PharmaMailProperties;
import com.raysi.pharmaflow.tenant.service.UsernameAvailabilityService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "pharmaflow.mail.enabled=true")
class RegistrationOtpAndBloomIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UsernameAvailabilityService usernameAvailabilityService;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void sanitizedPasswordStripsSpacesReliablyForAppPasswords() {
        PharmaMailProperties props = new PharmaMailProperties();
        props.setPassword(" abcd efgh ijkl mnop ");
        assertThat(props.sanitizedPassword()).isEqualTo("abcdefghijklmnop");
    }

    @Test
    void otpLifecycleCooldownLockoutExpiryValidationAndSingleUseToken() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String blockedEmail = "admin@everestcare.local";

        // 1. Existing pharmacy account email rejected
        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", blockedEmail))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));

        // 2. Capture HTML + plain text OTP email on first valid send
        String emailOne = "otp.lock." + suffix + "@clinic.local";
        AtomicReference<String> otpRefOne = new AtomicReference<>();
        AtomicReference<String> rawMimeRef = new AtomicReference<>();
        configureMailCapture(otpRefOne, rawMimeRef);

        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", emailOne))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(emailOne))
                .andExpect(jsonPath("$.cooldownSeconds").value(60))
                .andExpect(jsonPath("$.expiresInSeconds").value(600));

        assertThat(otpRefOne.get()).matches("^\\d{6}$");
        assertThat(rawMimeRef.get())
                .contains("NepalPharma Clinical SaaS")
                .contains("Your 6-digit verification code is: " + otpRefOne.get());

        // 3. Immediate resend triggers 60s cooldown (429)
        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", emailOne))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_COOLDOWN"));

        // 4. Five incorrect attempts lead to lockout (429 on 6th check)
        String wrongOtp = otpRefOne.get().equals("000000") ? "111111" : "000000";
        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", emailOne, "otp", wrongOtp))))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INVALID_OTP"));
        }
        mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", emailOne, "otp", otpRefOne.get()))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_MAX_ATTEMPTS"));

        // 5. Expired OTP check via timestamp backfill
        String expiredEmail = "otp.exp." + suffix + "@clinic.local";
        AtomicReference<String> expiredOtpRef = new AtomicReference<>();
        configureMailCapture(expiredOtpRef, new AtomicReference<>());
        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", expiredEmail))))
                .andExpect(status().isOk());
        jdbcTemplate.update(
                "UPDATE email_verification_otps SET expires_at = NOW() - INTERVAL '1 minute' WHERE LOWER(email) = ?",
                expiredEmail
        );
        mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", expiredEmail, "otp", expiredOtpRef.get()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));

        // 6. Fresh email verifies cleanly and yields single-use signed verification token
        String validEmail = "otp.ok." + suffix + "@clinic.local";
        AtomicReference<String> validOtpRef = new AtomicReference<>();
        configureMailCapture(validOtpRef, new AtomicReference<>());
        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", validEmail))))
                .andExpect(status().isOk());

        MvcResult verifyRes = mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", validEmail, "otp", validOtpRef.get()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andReturn();
        String verificationToken = objectMapper.readTree(verifyRes.getResponse().getContentAsString())
                .get("emailVerificationToken").asString();

        // 7. Two-step confirmation and strength validation checks
        String ownerUsername = "wowner_" + suffix;
        Map<String, Object> basePayload = buildRegisterPayload(suffix, ownerUsername, validEmail, verificationToken);

        assertRegisterError(withOverride(basePayload, "password", "onlychar", "confirmPassword", "onlychar"), "WEAK_PASSWORD");
        assertRegisterError(withOverride(basePayload, "confirmPassword", "Mismatch@1"), "PASSWORD_MISMATCH");
        assertRegisterError(withOverride(basePayload, "quickPin", "12a4", "confirmQuickPin", "12a4"), "INVALID_PIN");
        assertRegisterError(withOverride(basePayload, "confirmQuickPin", "9999"), "PIN_MISMATCH");
        assertRegisterError(withOverride(basePayload, "confirmDrugLicenseNo", "WRONG-DL"), "LICENSE_MISMATCH");
        assertRegisterError(withOverride(basePayload, "confirmTaxId", "WRONG-TAX"), "TAX_ID_MISMATCH");
        assertRegisterError(withOverride(basePayload, "emailVerificationToken", verificationToken + "tampered"), "INVALID_EMAIL_TOKEN");

        // 8. Valid registration creates custom initial Counter-1 displayName and consumes token
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(basePayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.terminalCode").value("Counter-1"))
                .andReturn();
        String token = objectMapper.readTree(regRes.getResponse().getContentAsString()).get("token").asString();

        String terminalsJson = mockMvc.perform(get("/api/v1/terminals")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode terminals = objectMapper.readTree(terminalsJson);
        assertThat(terminals.get(0).get("displayName").asString()).isEqualTo("Ramesh Front Desk");

        // Reusing already consumed token on a different email fails
        Map<String, Object> replayPayload = buildRegisterPayload(
                suffix + "2",
                "wowner2_" + suffix,
                "replay." + suffix + "@clinic.local",
                verificationToken
        );
        assertRegisterError(replayPayload, "INVALID_EMAIL_TOKEN");
    }

    @Test
    void bloomSnapshotClientBitAlignmentAndImmediatePostRegistrationUpdate() throws Exception {
        MvcResult snapRes = mockMvc.perform(get("/api/v1/auth/username-bloom-snapshot"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bitSize").value(1_440_000))
                .andExpect(jsonPath("$.hashCount").value(10))
                .andReturn();
        JsonNode snapNode = objectMapper.readTree(snapRes.getResponse().getContentAsString());
        byte[] bitset = Base64.getDecoder().decode(snapNode.get("bitsetBase64").asString());
        assertThat(bitset).hasSize(180_000);

        assertThat(clientMirrorMightContain(bitset, 1_440_000, 10, "admin")).isTrue();
        assertThat(clientMirrorMightContain(bitset, 1_440_000, 10, "superadmin")).isTrue();

        // Exact DB check reports taken + 3 available suggestions
        MvcResult takenRes = mockMvc.perform(get("/api/v1/auth/check-username")
                        .param("username", "Admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.normalized").value("admin"))
                .andExpect(jsonPath("$.validFormat").value(true))
                .andReturn();
        JsonNode takenNode = objectMapper.readTree(takenRes.getResponse().getContentAsString());
        assertThat(takenNode.get("suggestions").size()).isEqualTo(3);

        // Register a brand new owner and verify Bloom filter reflects it immediately
        String suffix = UUID.randomUUID().toString().substring(0, 6).toLowerCase();
        String newUsername = "oasis_" + suffix;
        mockMvc.perform(get("/api/v1/auth/check-username").param("username", newUsername))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));

        String email = "bloom." + suffix + "@clinic.local";
        AtomicReference<String> otpRef = new AtomicReference<>();
        configureMailCapture(otpRef, new AtomicReference<>());
        mockMvc.perform(post("/api/v1/auth/send-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isOk());
        String emailToken = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("email", email, "otp", otpRef.get()))))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        ).get("emailVerificationToken").asString();

        mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                buildRegisterPayload(suffix, newUsername, email, emailToken)
                        )))
                .andExpect(status().isCreated());

        assertThat(usernameAvailabilityService.mightContain(newUsername)).isTrue();
        mockMvc.perform(get("/api/v1/auth/check-username").param("username", newUsername.toUpperCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    private void configureMailCapture(AtomicReference<String> otpRef, AtomicReference<String> rawMimeRef) {
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        doAnswer(inv -> {
            MimeMessage mime = inv.getArgument(0);
            String subject = mime.getSubject();
            if (subject != null) {
                Matcher matcher = Pattern.compile("(\\d{6})").matcher(subject);
                if (matcher.find()) {
                    otpRef.set(matcher.group(1));
                }
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            mime.writeTo(baos);
            rawMimeRef.set(baos.toString(StandardCharsets.UTF_8));
            return null;
        }).when(mailSender).send(any(MimeMessage.class));
    }

    private void assertRegisterError(Map<String, Object> payload, String expectedCode) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register-pharmacy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    private Map<String, Object> buildRegisterPayload(String suffix, String username, String email, String emailToken) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("pharmacyName", "Sunrise Care " + suffix);
        map.put("ownerName", "Ramesh Adhikari");
        map.put("username", username);
        map.put("email", email);
        map.put("emailVerificationToken", emailToken);
        map.put("password", "Pass@1234");
        map.put("confirmPassword", "Pass@1234");
        map.put("quickPin", "4829");
        map.put("confirmQuickPin", "4829");
        map.put("drugLicenseNo", "DL-NP-" + suffix);
        map.put("confirmDrugLicenseNo", "DL-NP-" + suffix);
        map.put("taxId", "PAN-" + suffix);
        map.put("confirmTaxId", "PAN-" + suffix);
        map.put("address", "44 Ring Road, Kathmandu");
        map.put("phone", "+977-9811223344");
        map.put("initialCounterName", "Ramesh Front Desk");
        map.put("currencySymbol", "Rs");
        map.put("calendarMode", "BS_AND_AD");
        map.put("receiptPaperSize", "80MM");
        return map;
    }

    private Map<String, Object> withOverride(Map<String, Object> base, Object... keyValues) {
        Map<String, Object> copy = new LinkedHashMap<>(base);
        for (int i = 0; i < keyValues.length; i += 2) {
            copy.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return copy;
    }

    private static boolean clientMirrorMightContain(byte[] bitset, int bitSize, int hashCount, String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        long h1 = 0xcbf29ce484222325L;
        for (byte b : bytes) {
            h1 ^= (b & 0xffL);
            h1 *= 0x100000001b3L;
        }
        long z = h1 + 0x9e3779b97f4a7c15L;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        long h2 = (z ^ (z >>> 31)) | 1L;
        for (int i = 0; i < hashCount; i++) {
            long combined = h1 + (long) i * h2;
            int pos = (int) Long.remainderUnsigned(combined, bitSize);
            if ((bitset[pos >>> 3] & (1 << (pos & 7))) == 0) {
                return false;
            }
        }
        return true;
    }
}
