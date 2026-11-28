package com.raysi.pharmaflow.tenant.security;

import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class JwtService {

    private static final String HEADER_B64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final byte[] secretBytes;
    private final long expirationHours;
    private final ObjectMapper objectMapper;

    public JwtService(
            @Value("${pharmaflow.jwt.secret}") String secret,
            @Value("${pharmaflow.jwt.expiration-hours:16}") long expirationHours,
            ObjectMapper objectMapper
    ) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationHours = expirationHours;
        this.objectMapper = objectMapper;
    }

    public IssuedToken issueToken(AuthenticatedUser user) {
        return issueToken(user, 1);
    }

    public IssuedToken issueToken(AuthenticatedUser user, int tokenVersion) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(expirationHours, ChronoUnit.HOURS);

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("uid", user.id());
        claims.put("tid", user.tenantId().toString());
        claims.put("tslug", user.tenantSlug());
        claims.put("sub", user.username());
        claims.put("name", user.fullName());
        claims.put("role", user.role());
        claims.put("term", user.terminalCode());
        claims.put("ver", tokenVersion);
        claims.put("iat", now.getEpochSecond());
        claims.put("exp", expiresAt.getEpochSecond());

        String payloadJson = objectMapper.writeValueAsString(claims);
        String payloadB64 = URL_ENCODER.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = HEADER_B64 + "." + payloadB64;
        String signatureB64 = signHmacSha256(signingInput);

        return new IssuedToken(signingInput + "." + signatureB64, expiresAt);
    }

    public @Nullable AuthenticatedUser parseAndValidate(String token, @Nullable String overrideTerminalCode) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSignature = signHmacSha256(signingInput);
        if (!MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return null;
        }

        try {
            byte[] decoded = URL_DECODER.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(decoded, new TypeReference<>() {});
            Object expObj = claims.get("exp");
            if (!(expObj instanceof Number expNum)) {
                return null;
            }
            if (Instant.now().getEpochSecond() >= expNum.longValue()) {
                return null;
            }
            Object tidObj = claims.get("tid");
            if (tidObj == null) {
                return null;
            }
            UUID tenantId = UUID.fromString(String.valueOf(tidObj));
            String tenantSlug = String.valueOf(claims.getOrDefault("tslug", ""));
            long uid = claims.get("uid") instanceof Number n ? n.longValue() : 0L;
            String username = String.valueOf(claims.getOrDefault("sub", ""));
            String fullName = String.valueOf(claims.getOrDefault("name", username));
            String role = String.valueOf(claims.getOrDefault("role", "CASHIER"));
            String terminal = overrideTerminalCode != null && !overrideTerminalCode.isBlank()
                    ? overrideTerminalCode.trim()
                    : String.valueOf(claims.getOrDefault("term", "Counter-1"));
            if (username.isBlank() || tenantSlug.isBlank()) {
                return null;
            }
            return new AuthenticatedUser(uid, tenantId, tenantSlug, username, fullName, role, terminal);
        } catch (Exception ex) {
            return null;
        }
    }

    public int extractTokenVersion(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return 1;
            byte[] decoded = URL_DECODER.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(decoded, new TypeReference<>() {});
            Object verObj = claims.get("ver");
            return verObj instanceof Number n ? n.intValue() : 1;
        } catch (Exception ex) {
            return 1;
        }
    }

    private String signHmacSha256(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] raw = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            return URL_ENCODER.encodeToString(raw);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign token", ex);
        }
    }

    public record IssuedToken(String token, Instant expiresAt) {}
}
