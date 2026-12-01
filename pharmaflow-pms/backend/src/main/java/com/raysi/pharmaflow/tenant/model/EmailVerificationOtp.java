package com.raysi.pharmaflow.tenant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_verification_otps")
public class EmailVerificationOtp {

    public enum OtpPurpose {
        REGISTRATION,
        ADMIN_SECURITY_CHANGE,
        ADMIN_RECOVERY,
        PLATFORM_2FA_LOGIN
    }

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 40)
    private OtpPurpose purpose = OtpPurpose.REGISTRATION;

    @Column(name = "target_user_id")
    private @Nullable Long targetUserId;

    @Column(name = "email", nullable = false, length = 160)
    private String email = "";

    @Column(name = "otp_hash", nullable = false, length = 255)
    private String otpHash = "";

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt = Instant.now();

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "verified", nullable = false)
    private boolean verified = false;

    @Column(name = "verification_token", length = 120)
    private @Nullable String verificationToken;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public EmailVerificationOtp() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public OtpPurpose getPurpose() { return purpose; }
    public void setPurpose(OtpPurpose purpose) { this.purpose = purpose; }
    public @Nullable Long getTargetUserId() { return targetUserId; }
    public void setTargetUserId(@Nullable Long targetUserId) { this.targetUserId = targetUserId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getOtpHash() { return otpHash; }
    public void setOtpHash(String otpHash) { this.otpHash = otpHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public @Nullable String getVerificationToken() { return verificationToken; }
    public void setVerificationToken(@Nullable String verificationToken) { this.verificationToken = verificationToken; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
