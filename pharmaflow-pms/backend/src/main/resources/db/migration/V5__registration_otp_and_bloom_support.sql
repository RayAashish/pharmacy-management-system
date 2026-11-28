-- PharmaFlow V5: Email Registration OTP Verification & Username Availability Index

CREATE TABLE email_verification_otps (
    id                 UUID PRIMARY KEY,
    email              VARCHAR(160) NOT NULL,
    otp_hash           VARCHAR(255) NOT NULL,
    expires_at         TIMESTAMPTZ  NOT NULL,
    attempts           INT          NOT NULL DEFAULT 0,
    verified           BOOLEAN      NOT NULL DEFAULT FALSE,
    verification_token VARCHAR(120) NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_email_verification_otps_lookup
    ON email_verification_otps (LOWER(email), created_at DESC);

CREATE INDEX idx_email_verification_otps_token
    ON email_verification_otps (verification_token)
    WHERE verification_token IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_users_lower_username_global
    ON users (LOWER(username));

CREATE INDEX IF NOT EXISTS idx_users_lower_email_global
    ON users (LOWER(email))
    WHERE email IS NOT NULL;
