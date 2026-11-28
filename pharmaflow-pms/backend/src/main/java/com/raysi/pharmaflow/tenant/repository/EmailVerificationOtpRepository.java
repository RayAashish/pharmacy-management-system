package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationOtpRepository extends JpaRepository<EmailVerificationOtp, UUID> {
    Optional<EmailVerificationOtp> findTopByEmailIgnoreCaseOrderByCreatedAtDesc(String email);
    Optional<EmailVerificationOtp> findTopByEmailIgnoreCaseAndPurposeOrderByCreatedAtDesc(String email, EmailVerificationOtp.OtpPurpose purpose);
    Optional<EmailVerificationOtp> findByVerificationToken(String verificationToken);
    Optional<EmailVerificationOtp> findByVerificationTokenAndPurpose(String verificationToken, EmailVerificationOtp.OtpPurpose purpose);
    long countByEmailIgnoreCaseAndCreatedAtAfter(String email, Instant after);
    long countByEmailIgnoreCaseAndPurposeAndCreatedAtAfter(String email, EmailVerificationOtp.OtpPurpose purpose, Instant after);
}
