package com.raysi.pharmaflow.tenant.repository;

import com.raysi.pharmaflow.tenant.model.EmailVerificationOtp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationOtpRepository extends JpaRepository<EmailVerificationOtp, UUID> {
    Optional<EmailVerificationOtp> findTopByEmailIgnoreCaseOrderByCreatedAtDesc(String email);
    Optional<EmailVerificationOtp> findByVerificationToken(String verificationToken);
    long countByEmailIgnoreCaseAndCreatedAtAfter(String email, Instant after);
}
