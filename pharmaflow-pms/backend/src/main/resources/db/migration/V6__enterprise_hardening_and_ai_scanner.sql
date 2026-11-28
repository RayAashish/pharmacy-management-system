-- PharmaFlow V6: Enterprise Hardening, Hybrid AI Invoice Scanner, Recovery OTPs & SaaS Controls

-- 1. Enterprise Tenant SaaS Controls & Quotas
ALTER TABLE tenants ADD COLUMN trial_ends_at TIMESTAMPTZ NULL;
ALTER TABLE tenants ADD COLUMN max_terminals INT NOT NULL DEFAULT 5 CHECK (max_terminals >= 1);
ALTER TABLE tenants ADD COLUMN max_staff_seats INT NOT NULL DEFAULT 10 CHECK (max_staff_seats >= 1);
ALTER TABLE tenants ADD COLUMN ai_scanner_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE tenants ADD COLUMN multi_cloud_backup_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE tenants ADD COLUMN suspension_reason VARCHAR(400) NULL;

UPDATE tenants
SET max_terminals = 10,
    max_staff_seats = 25
WHERE tenant_slug = 'kenish-medico';

UPDATE tenants
SET trial_ends_at = created_at + INTERVAL '30 days'
WHERE subscription_tier = 'TRIAL'
  AND trial_ends_at IS NULL;

-- 2. User Token Versioning (Immediate Session Invalidation on Credential Reset)
ALTER TABLE users ADD COLUMN token_version INT NOT NULL DEFAULT 1;
ALTER TABLE users ADD COLUMN password_changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 3. Encrypted Tenant AI Scanner Settings
CREATE TABLE tenant_ai_settings (
    tenant_id                 UUID PRIMARY KEY REFERENCES tenants (id),
    ai_scanner_enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    gemini_api_key_encrypted  TEXT         NULL,
    preferred_vision_model    VARCHAR(80)  NOT NULL DEFAULT 'gemini-2.5-flash',
    monthly_scan_count        INT          NOT NULL DEFAULT 0,
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

INSERT INTO tenant_ai_settings (tenant_id, ai_scanner_enabled, preferred_vision_model, monthly_scan_count)
SELECT id, TRUE, 'gemini-2.5-flash', 0
FROM tenants
WHERE tenant_slug <> 'pharmaflow-platform'
ON CONFLICT (tenant_id) DO NOTHING;

-- 4. Invoice AI / PDFBox Scan Logs
CREATE TABLE invoice_scan_logs (
    id                     UUID PRIMARY KEY,
    tenant_id              UUID         NOT NULL REFERENCES tenants (id),
    uploaded_by_user_id    BIGINT       NULL REFERENCES users (id) ON DELETE SET NULL,
    uploaded_by_username   VARCHAR(64)  NOT NULL,
    file_name              VARCHAR(255) NOT NULL,
    extraction_engine      VARCHAR(32)  NOT NULL CHECK (extraction_engine IN ('PDFBOX_DIGITAL', 'GEMINI_2_5_FLASH')),
    items_detected         INT          NOT NULL DEFAULT 0,
    status                 VARCHAR(32)  NOT NULL CHECK (status IN ('PARSED_PENDING_REVIEW', 'COMMITTED_TO_PURCHASE', 'FAILED')),
    committed_purchase_id  BIGINT       NULL REFERENCES purchase_invoices (id) ON DELETE SET NULL,
    error_message          TEXT         NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_invoice_scan_logs_tenant
    ON invoice_scan_logs (tenant_id, created_at DESC);

-- 5. Security & Recovery Purpose Support on OTP Verifications
ALTER TABLE email_verification_otps
    ADD COLUMN purpose VARCHAR(40) NOT NULL DEFAULT 'REGISTRATION'
        CHECK (purpose IN ('REGISTRATION', 'ADMIN_SECURITY_CHANGE', 'ADMIN_RECOVERY'));
ALTER TABLE email_verification_otps
    ADD COLUMN target_user_id BIGINT NULL REFERENCES users (id) ON DELETE CASCADE;

CREATE INDEX idx_email_verification_otps_purpose_lookup
    ON email_verification_otps (purpose, LOWER(email), created_at DESC);

-- 6. Expand audit_logs allowed action types for security & enterprise control plane events
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_type_check;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_action_type_check CHECK (
    action_type IN (
        'BILL_FINALIZED', 'BILL_VOIDED', 'STOCK_ADJUSTED', 'PURCHASE_ADDED',
        'SETTINGS_UPDATED', 'BACKUP_CREATED', 'BACKUP_RESTORED',
        'TERMINAL_UPDATED', 'SALES_RETURN', 'QUARANTINE_LOGGED',
        'SUPPLIER_RETURN', 'CUSTOMER_CREDIT_REPAYMENT', 'SHIFT_OPENED', 'SHIFT_CLOSED',
        'AI_INVOICE_COMMITTED', 'STAFF_CREATED', 'STAFF_UPDATED',
        'STAFF_PASSWORD_RESET_BY_ADMIN', 'PASSWORD_CHANGED', 'ADMIN_CREDENTIAL_RECOVERY',
        'TENANT_SUSPENDED', 'TENANT_ACTIVATED', 'TIER_CHANGED', 'QUOTA_UPDATED',
        'PLATFORM_OTP_DISPATCHED'
    )
);
