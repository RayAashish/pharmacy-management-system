package com.raysi.pharmaflow.tenant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_verification_otps")
public class EmailVerificationOtp {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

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
