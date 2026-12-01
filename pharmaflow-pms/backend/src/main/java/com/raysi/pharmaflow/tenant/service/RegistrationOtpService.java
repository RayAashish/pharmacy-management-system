package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.common.exception.ApiException;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.tenant.config.PharmaMailProperties;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp;
import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp.OtpPurpose;
import com.raysi.pharmaflow.tenant.repository.EmailVerificationOtpRepository;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class RegistrationOtpService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationOtpService.class);
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int TOKEN_EXPIRY_MINUTES = 30;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    private static final int MAX_SENDS_PER_HOUR = 8;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final EmailVerificationOtpRepository otpRepository;
    private final TenantRepository tenantRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final PharmaMailProperties mailProperties;
    private final TransactionTemplate transactionTemplate;
    private final byte[] hmacSecret;

    public RegistrationOtpService(
            EmailVerificationOtpRepository otpRepository,
            TenantRepository tenantRepository,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            JavaMailSender mailSender,
            PharmaMailProperties mailProperties,
            TransactionTemplate transactionTemplate,
            @Value("${pharmaflow.jwt.secret}") String jwtSecret
    ) {
        this.otpRepository = otpRepository;
        this.tenantRepository = tenantRepository;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.mailProperties = mailProperties;
        this.transactionTemplate = transactionTemplate;
        this.hmacSecret = (jwtSecret + "|otp-verify").getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public TenantDtos.SendOtpResponse sendRegistrationOtp(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (tenantRepository.existsByEmailIgnoreCase(email)
                || userAccountRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessRuleException(
                    "EMAIL_ALREADY_REGISTERED",
                    "This email is already registered to an existing NepalPharma pharmacy account."
            );
        }
        return sendOtpForPurpose(
                email,
                OtpPurpose.REGISTRATION,
                null,
                "Workspace Email Verification",
                "confirm and continue creating your pharmacy workspace"
        );
    }

    @Transactional
    public TenantDtos.SendOtpResponse sendSecurityOtp(
            String rawEmail,
            OtpPurpose purpose,
            @Nullable Long targetUserId,
            String subtitle,
            String actionDescription
    ) {
        String email = normalizeEmail(rawEmail);
        if (email.isBlank()) {
            throw new BusinessRuleException("EMAIL_REQUIRED", "No verified pharmacy or admin email is configured for OTP verification.");
        }
        return sendOtpForPurpose(email, purpose, targetUserId, subtitle, actionDescription);
    }

    private TenantDtos.SendOtpResponse sendOtpForPurpose(
            String email,
            OtpPurpose purpose,
            @Nullable Long targetUserId,
            String subtitle,
            String actionDescription
    ) {
        Instant now = Instant.now();
        Optional<EmailVerificationOtp> latestOpt = otpRepository
                .findTopByEmailIgnoreCaseAndPurposeOrderByCreatedAtDesc(email, purpose);
        if (latestOpt.isPresent()) {
            Instant nextAllowed = latestOpt.get().getCreatedAt().plusSeconds(RESEND_COOLDOWN_SECONDS);
            if (nextAllowed.isAfter(now)) {
                long remaining = Math.max(1, Duration.between(now, nextAllowed).getSeconds());
                throw new ApiException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "OTP_COOLDOWN",
                        "Please wait " + remaining + "s before requesting another verification code."
                );
            }
        }

        long hourlyCount = otpRepository.countByEmailIgnoreCaseAndPurposeAndCreatedAtAfter(
                email,
                purpose,
                now.minus(1, ChronoUnit.HOURS)
        );
        if (hourlyCount >= MAX_SENDS_PER_HOUR) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "OTP_RATE_LIMIT",
                    "Too many verification requests for this email. Try again later."
            );
        }

        if (!mailProperties.isEnabled()) {
            throw new BusinessRuleException(
                    "SMTP_NOT_CONFIGURED",
                    "SMTP email verification is disabled. Set MAIL_ENABLED=true and SMTP credentials in .env."
            );
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        EmailVerificationOtp entity = new EmailVerificationOtp();
        entity.setId(UUID.randomUUID());
        entity.setPurpose(purpose);
        entity.setTargetUserId(targetUserId);
        entity.setEmail(email);
        entity.setOtpHash(passwordEncoder.encode(otpCode));
        entity.setExpiresAt(now.plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        entity.setAttempts(0);
        entity.setVerified(false);
        entity.setVerificationToken(null);
        entity.setCreatedAt(now);
        otpRepository.saveAndFlush(entity);

        dispatchOtpEmail(email, otpCode, subtitle, actionDescription);

        return new TenantDtos.SendOtpResponse(
                email,
                RESEND_COOLDOWN_SECONDS,
                OTP_EXPIRY_MINUTES * 60,
                "6-digit verification code sent to " + maskEmail(email)
        );
    }

    @Transactional
    public PlatformChallengeIssued sendPlatform2faChallenge(Long targetUserId, String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (email.isBlank()) {
            throw new BusinessRuleException("EMAIL_REQUIRED", "Super-Admin account must have a configured Gmail address for 2FA.");
        }
        Instant now = Instant.now();
        long hourlyCount = otpRepository.countByEmailIgnoreCaseAndPurposeAndCreatedAtAfter(
                email,
                OtpPurpose.PLATFORM_2FA_LOGIN,
                now.minus(1, ChronoUnit.HOURS)
        );
        if (hourlyCount >= 15) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "OTP_RATE_LIMIT",
                    "Too many Super-Admin 2FA challenges requested. Try again later."
            );
        }
        if (!mailProperties.isEnabled()) {
            throw new BusinessRuleException(
                    "SMTP_NOT_CONFIGURED",
                    "SMTP email verification is disabled. Set MAIL_ENABLED=true and SMTP credentials in .env."
            );
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        UUID challengeId = UUID.randomUUID();
        EmailVerificationOtp entity = new EmailVerificationOtp();
        entity.setId(challengeId);
        entity.setPurpose(OtpPurpose.PLATFORM_2FA_LOGIN);
        entity.setTargetUserId(targetUserId);
        entity.setEmail(email);
        entity.setOtpHash(passwordEncoder.encode(otpCode));
        entity.setExpiresAt(now.plus(5, ChronoUnit.MINUTES));
        entity.setAttempts(0);
        entity.setVerified(false);
        entity.setVerificationToken(null);
        entity.setCreatedAt(now);
        otpRepository.saveAndFlush(entity);

        dispatchOtpEmail(
                email,
                otpCode,
                "Super-Admin 2-Factor Security Code",
                "complete sign-in to the NepalPharma Enterprise Control Plane"
        );

        return new PlatformChallengeIssued(
                challengeId,
                maskEmail(email),
                300,
                RESEND_COOLDOWN_SECONDS,
                "6-digit security code sent to " + maskEmail(email)
        );
    }

    public Long verifyPlatform2faChallenge(UUID challengeId, String rawOtp) {
        String otp = rawOtp == null ? "" : rawOtp.trim();
        Instant now = Instant.now();

        EmailVerificationOtp row = otpRepository.findById(challengeId)
                .filter(e -> e.getPurpose() == OtpPurpose.PLATFORM_2FA_LOGIN)
                .orElseThrow(() -> new BusinessRuleException(
                        "CHALLENGE_NOT_FOUND",
                        "2FA verification challenge not found or expired. Restart sign-in."
                ));

        if (row.isVerified()) {
            throw new BusinessRuleException(
                    "CHALLENGE_ALREADY_USED",
                    "This 2FA challenge has already been redeemed. Please sign in again."
            );
        }
        if (row.getExpiresAt().isBefore(now)) {
            throw new BusinessRuleException(
                    "OTP_EXPIRED",
                    "2FA security code expired after 5 minutes. Sign in again to request a fresh code."
            );
        }
        verifyRawOtpOrIncrementAttempt(row, otp);

        transactionTemplate.executeWithoutResult(status -> {
            EmailVerificationOtp locked = otpRepository.findById(row.getId()).orElse(row);
            locked.setVerified(true);
            otpRepository.saveAndFlush(locked);
        });
        return row.getTargetUserId();
    }

    public TenantDtos.VerifyOtpResponse verifyRegistrationOtp(String rawEmail, String rawOtp) {
        return verifyOtpForPurpose(rawEmail, rawOtp, OtpPurpose.REGISTRATION);
    }

    public TenantDtos.VerifyOtpResponse verifyOtpForPurpose(String rawEmail, String rawOtp, OtpPurpose purpose) {
        String email = normalizeEmail(rawEmail);
        String otp = rawOtp == null ? "" : rawOtp.trim();
        Instant now = Instant.now();

        EmailVerificationOtp row = otpRepository.findTopByEmailIgnoreCaseAndPurposeOrderByCreatedAtDesc(email, purpose)
                .orElseThrow(() -> new BusinessRuleException(
                        "OTP_NOT_FOUND",
                        "No verification code requested for " + maskEmail(email) + ". Request a 6-digit code first."
                ));

        if (row.isVerified() && row.getVerificationToken() != null && row.getExpiresAt().isAfter(now)) {
            return new TenantDtos.VerifyOtpResponse(true, email, row.getVerificationToken(), row.getExpiresAt());
        }

        if (row.getExpiresAt().isBefore(now)) {
            throw new BusinessRuleException(
                    "OTP_EXPIRED",
                    "Verification code expired after " + OTP_EXPIRY_MINUTES + " minutes. Request a new code."
            );
        }

        verifyRawOtpOrIncrementAttempt(row, otp);

        Instant tokenExpiry = now.plus(TOKEN_EXPIRY_MINUTES, ChronoUnit.MINUTES);
        String token = createSignedToken(row.getId(), tokenExpiry.getEpochSecond());

        transactionTemplate.executeWithoutResult(status -> {
            EmailVerificationOtp locked = otpRepository.findById(row.getId()).orElse(row);
            locked.setVerified(true);
            locked.setVerificationToken(token);
            locked.setExpiresAt(tokenExpiry);
            otpRepository.saveAndFlush(locked);
        });

        return new TenantDtos.VerifyOtpResponse(true, email, token, tokenExpiry);
    }

    private void verifyRawOtpOrIncrementAttempt(EmailVerificationOtp row, String otp) {
        if (row.getAttempts() >= MAX_VERIFY_ATTEMPTS) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "OTP_MAX_ATTEMPTS",
                    "Maximum verification attempts (5) exceeded. Request a fresh code."
            );
        }

        if (!passwordEncoder.matches(otp, row.getOtpHash())) {
            TransactionTemplate requiresNewTx = new TransactionTemplate(transactionTemplate.getTransactionManager());
            requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Integer currentAttemptsObj = requiresNewTx.execute(status -> {
                EmailVerificationOtp locked = otpRepository.findById(row.getId()).orElse(row);
                locked.setAttempts(locked.getAttempts() + 1);
                otpRepository.saveAndFlush(locked);
                return locked.getAttempts();
            });
            int currentAttempts = currentAttemptsObj != null ? currentAttemptsObj : (row.getAttempts() + 1);
            int remaining = Math.max(0, MAX_VERIFY_ATTEMPTS - currentAttempts);
            throw new BusinessRuleException(
                    "INVALID_OTP",
                    "Incorrect 6-digit code. " + remaining + " attempt(s) remaining."
            );
        }
    }

    public record PlatformChallengeIssued(
            UUID challengeId,
            String maskedEmail,
            int expiresInSeconds,
            int cooldownSeconds,
            String message
    ) {}

    public void verifyAndConsumeDirectOtp(String rawEmail, String rawOtp, OtpPurpose purpose) {
        TenantDtos.VerifyOtpResponse verified = verifyOtpForPurpose(rawEmail, rawOtp, purpose);
        consumeTokenForPurpose(verified.email(), verified.emailVerificationToken(), purpose);
    }

    @Transactional
    public void consumeVerifiedEmailToken(String rawEmail, String token) {
        consumeTokenForPurpose(rawEmail, token, OtpPurpose.REGISTRATION);
    }

    @Transactional
    public void consumeTokenForPurpose(String rawEmail, String token, OtpPurpose purpose) {
        String email = normalizeEmail(rawEmail);
        if (token == null || token.isBlank()) {
            throw new BusinessRuleException(
                    "EMAIL_VERIFICATION_REQUIRED",
                    "Verified email token is required to complete this action."
            );
        }
        String trimmed = token.trim();
        String[] parts = trimmed.split("\\.");
        if (parts.length != 3) {
            throw new BusinessRuleException("INVALID_EMAIL_TOKEN", "Invalid email verification token format.");
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        if (!MessageDigest.isEqual(expectedSig.getBytes(StandardCharsets.UTF_8), parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessRuleException("INVALID_EMAIL_TOKEN", "Email verification token signature is invalid.");
        }
        long expEpoch;
        try {
            expEpoch = Long.parseLong(parts[1]);
        } catch (NumberFormatException ex) {
            throw new BusinessRuleException("INVALID_EMAIL_TOKEN", "Malformed verification token expiry.");
        }
        Instant now = Instant.now();
        if (Instant.ofEpochSecond(expEpoch).isBefore(now)) {
            throw new BusinessRuleException("EMAIL_TOKEN_EXPIRED", "Email verification expired. Verify your email again.");
        }

        EmailVerificationOtp otpRow = otpRepository.findByVerificationTokenAndPurpose(trimmed, purpose)
                .orElseThrow(() -> new BusinessRuleException(
                        "INVALID_EMAIL_TOKEN",
                        "Email verification token was not found or has already been used."
                ));

        if (!otpRow.isVerified()
                || !email.equalsIgnoreCase(otpRow.getEmail())
                || otpRow.getExpiresAt().isBefore(now)) {
            throw new BusinessRuleException(
                    "EMAIL_TOKEN_EXPIRED",
                    "Email verification is expired or does not match " + maskEmail(email) + "."
            );
        }

        otpRow.setVerificationToken(null);
        otpRepository.saveAndFlush(otpRow);
    }

    public void sendSecurityAlertEmail(
            @Nullable String recipientEmail,
            String targetUsername,
            String pharmacyName,
            String changeSummary
    ) {
        if (!mailProperties.isEnabled() || recipientEmail == null || recipientEmail.isBlank()) {
            return;
        }
        String cleanEmail = normalizeEmail(recipientEmail);
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(mailProperties.getFrom());
            helper.setTo(cleanEmail);
            helper.setSubject("NepalPharma Security Alert: Credentials Changed (" + targetUsername + ")");

            String plainText = """
                    NepalPharma Security Notification

                    Pharmacy: %s
                    Account: %s
                    Event: %s
                    Timestamp (UTC): %s

                    Previous active sessions were invalidated. If you did not authorize this change, contact your NepalPharma administrator immediately.
                    """.formatted(pharmacyName, targetUsername, changeSummary, Instant.now());

            String htmlBody = """
                    <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; background:#F8FAFC; padding:32px 16px; color:#0F172A;">
                      <div style="max-width:480px; margin:0 auto; background:#FFFFFF; border:1px solid #FECACA; border-radius:8px; overflow:hidden;">
                        <div style="background:#991B1B; padding:16px 24px; color:#FFFFFF;">
                          <div style="font-size:16px; font-weight:700;">NepalPharma Security Alert</div>
                          <div style="font-size:12px; opacity:0.9; margin-top:2px;">Credential &amp; Session Activity Notice</div>
                        </div>
                        <div style="padding:24px; font-size:13px; color:#334155; line-height:1.5;">
                          <p style="margin:0 0 12px;">A security-sensitive credential change occurred for <strong>%s</strong> (%s):</p>
                          <div style="padding:12px; background:#FEF2F2; border:1px solid #FECACA; border-radius:6px; color:#991B1B; font-weight:600; margin-bottom:14px;">%s</div>
                          <p style="margin:0; font-size:12px; color:#64748B;">Prior sessions have been revoked. If this was not you, contact your system administrator immediately.</p>
                        </div>
                      </div>
                    </div>
                    """.formatted(targetUsername, pharmacyName, changeSummary);

            helper.setText(plainText, htmlBody);
            mailSender.send(mime);
        } catch (Exception ex) {
            log.warn("Failed to dispatch security alert email to {}: {}", cleanEmail, ex.getMessage());
        }
    }

    public static String maskEmail(String email) {
        String norm = normalizeEmail(email);
        int at = norm.indexOf('@');
        if (at <= 1) return norm;
        String local = norm.substring(0, at);
        String domain = norm.substring(at);
        return local.substring(0, Math.min(2, local.length())) + "***" + domain;
    }

    private void dispatchOtpEmail(String recipientEmail, String otpCode, String subtitle, String actionDescription) {
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(mailProperties.getFrom());
            helper.setTo(recipientEmail);
            helper.setSubject("NepalPharma Verification Code: " + otpCode);

            String plainText = """
                    NepalPharma %s

                    Your 6-digit verification code is: %s

                    This code expires in 10 minutes. Enter it to %s.
                    If you did not request this verification, you can safely ignore this message.
                    """.formatted(subtitle, otpCode, actionDescription);

            String htmlBody = """
                    <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; background:#F8FAFC; padding:32px 16px; color:#0F172A;">
                      <div style="max-width:480px; margin:0 auto; background:#FFFFFF; border:1px solid #E2E8F0; border-radius:8px; overflow:hidden;">
                        <div style="background:#0F766E; padding:18px 24px; color:#FFFFFF;">
                          <div style="font-size:16px; font-weight:700; letter-spacing:-0.01em;">NepalPharma Clinical SaaS</div>
                          <div style="font-size:12px; opacity:0.9; margin-top:2px;">%s</div>
                        </div>
                        <div style="padding:24px;">
                          <p style="margin:0 0 14px; font-size:14px; line-height:1.5; color:#334155;">
                            Use the verification code below for <strong>%s</strong> to %s:
                          </p>
                          <div style="margin:18px 0; padding:16px; background:#F0FDFA; border:1px solid #99F6E4; border-radius:6px; text-align:center;">
                            <span style="font-family: 'JetBrains Mono', ui-monospace, SFMono-Regular, monospace; font-size:28px; font-weight:700; letter-spacing:8px; color:#0F766E;">%s</span>
                          </div>
                          <p style="margin:0 0 8px; font-size:12px; color:#64748B;">
                            Valid for <strong>10 minutes</strong>. Do not share this code with anyone outside your pharmacy team.
                          </p>
                          <p style="margin:0; font-size:11px; color:#94A3B8;">
                            If you did not initiate this request, please disregard this message.
                          </p>
                        </div>
                      </div>
                    </div>
                    """.formatted(subtitle, recipientEmail, actionDescription, otpCode);

            helper.setText(plainText, htmlBody);
            mailSender.send(mime);
        } catch (MessagingException | MailException ex) {
            throw new BusinessRuleException(
                    "MAIL_DELIVERY_FAILED",
                    "Unable to send verification email to " + recipientEmail + ": " + ex.getMessage()
            );
        }
    }

    private String createSignedToken(UUID otpId, long expEpoch) {
        String idHex = otpId.toString().replace("-", "");
        String payload = idHex + "." + expEpoch;
        return payload + "." + sign(payload);
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacSecret, "HmacSHA256"));
            return URL_ENCODER.encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign email verification token", ex);
        }
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
