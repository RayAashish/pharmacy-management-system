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

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "pharmaflow.mail.enabled=true")
class AppSplitAndPlatform2faIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void publicWorkspaceBrandingReturnsSafeDisplayMetadataWithoutSensitiveSecrets() throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/public/workspace-branding/kenish-medico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantSlug").value("kenish-medico"))
                .andExpect(jsonPath("$.pharmacyDisplayName").isNotEmpty())
                .andExpect(jsonPath("$.defaultTerminalCode").isNotEmpty())
                .andExpect(jsonPath("$.activeTerminals").isArray())
                .andReturn();

        String rawJson = res.getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(rawJson);

        // Ensure zero tenant secrets, credentials, or PII leak onto the public branding endpoint
        assertThat(json.has("email")).isFalse();
        assertThat(json.has("licenseNumber")).isFalse();
        assertThat(json.has("taxRegistrationNo")).isFalse();
        assertThat(json.has("passwordHash")).isFalse();
        assertThat(json.has("geminiApiKeyEncrypted")).isFalse();
        assertThat(json.has("encryptionMasterKey")).isFalse();
        assertThat(json.has("jwt")).isFalse();

        // Unknown slugs and platform tenant slug must never resolve as pharmacy branding
        mockMvc.perform(get("/api/v1/public/workspace-branding/pharmaflow-platform"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/public/workspace-branding/does-not-exist-pharmacy"))
                .andExpect(status().isNotFound());
    }

    @Test
    void platform2faRejectsRegularPharmacyUsersAndEnforcesValidOtpBeforeIssuingJwt() throws Exception {
        // 1. Regular pharmacy ADMIN account strictly rejected with 403 Forbidden (zero email sent)
        mockMvc.perform(post("/api/v1/platform/auth/login-step1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", "everest_admin",
                                "password", "admin123"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPER_ADMIN_ONLY"));
        verifyNoInteractions(mailSender);

        // 2. Wrong Super-Admin password rejected cleanly with 401
        mockMvc.perform(post("/api/v1/platform/auth/login-step1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", "superadmin@pharmaflow.io",
                                "password", "WrongPass999"
                        ))))
                .andExpect(status().isUnauthorized());

        // 3. Valid Super-Admin credentials trigger 6-digit Gmail OTP challenge & enforce 5-attempt lockout
        AtomicReference<String> firstOtp = new AtomicReference<>();
        configureMailCapture(firstOtp);

        MvcResult step1LockoutRes = mockMvc.perform(post("/api/v1/platform/auth/login-step1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", "superadmin@pharmaflow.io",
                                "password", "Super@123"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.challengeId").isNotEmpty())
                .andExpect(jsonPath("$.expiresInSeconds").value(300))
                .andExpect(jsonPath("$.cooldownSeconds").value(60))
                .andReturn();

        String lockedChallengeId = objectMapper.readTree(step1LockoutRes.getResponse().getContentAsString())
                .get("challengeId").asString();
        assertThat(firstOtp.get()).matches("^\\d{6}$");

        String wrongOtp = firstOtp.get().equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/platform/auth/login-step2")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "challengeId", lockedChallengeId,
                                    "otp", wrongOtp
                            ))))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INVALID_OTP"));
        }

        // 6th attempt even with correct OTP must fail due to max-5-attempts lockout
        mockMvc.perform(post("/api/v1/platform/auth/login-step2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "challengeId", lockedChallengeId,
                                "otp", firstOtp.get()
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_MAX_ATTEMPTS"));

        // 4. Fresh challenge succeeds with correct 6-digit OTP and issues working SUPER_ADMIN JWT
        AtomicReference<String> validOtp = new AtomicReference<>();
        configureMailCapture(validOtp);

        MvcResult step1OkRes = mockMvc.perform(post("/api/v1/platform/auth/login-step1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", "superadmin@pharmaflow.io",
                                "password", "Super@123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String challengeId = objectMapper.readTree(step1OkRes.getResponse().getContentAsString())
                .get("challengeId").asString();
        assertThat(validOtp.get()).matches("^\\d{6}$");

        MvcResult step2Res = mockMvc.perform(post("/api/v1/platform/auth/login-step2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "challengeId", challengeId,
                                "otp", validOtp.get()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("SUPER_ADMIN"))
                .andReturn();

        String superJwt = objectMapper.readTree(step2Res.getResponse().getContentAsString())
                .get("token").asString();

        // Issued SUPER_ADMIN JWT can inspect /api/v1/platform/overview
        mockMvc.perform(get("/api/v1/platform/overview")
                        .header("Authorization", "Bearer " + superJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPharmacies").isNumber());

        // Single-use challenge cannot be replayed
        mockMvc.perform(post("/api/v1/platform/auth/login-step2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "challengeId", challengeId,
                                "otp", validOtp.get()
                        ))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CHALLENGE_ALREADY_USED"));
    }

    private void configureMailCapture(AtomicReference<String> otpRef) {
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
            return null;
        }).when(mailSender).send(any(MimeMessage.class));
    }
}
