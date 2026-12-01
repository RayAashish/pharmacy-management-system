-- V14: Super-Admin 2FA Login Challenges & Audit Action Support

DO $$
DECLARE
    constraint_name text;
BEGIN
    FOR constraint_name IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'email_verification_otps'::regclass
          AND contype = 'c'
    LOOP
        EXECUTE format('ALTER TABLE email_verification_otps DROP CONSTRAINT %I', constraint_name);
    END LOOP;
END $$;

ALTER TABLE email_verification_otps
    ADD CONSTRAINT email_verification_otps_purpose_check
        CHECK (purpose IN ('REGISTRATION', 'ADMIN_SECURITY_CHANGE', 'ADMIN_RECOVERY', 'PLATFORM_2FA_LOGIN'));

ALTER TABLE audit_logs
    DROP CONSTRAINT IF EXISTS audit_logs_action_type_check;

ALTER TABLE audit_logs
    ADD CONSTRAINT audit_logs_action_type_check CHECK (
        action_type::text = ANY (ARRAY[
            'BILL_FINALIZED',
            'BILL_VOIDED',
            'STOCK_ADJUSTED',
            'PURCHASE_ADDED',
            'SETTINGS_UPDATED',
            'STORE_PROFILE_UPDATED',
            'BACKUP_CREATED',
            'BACKUP_RESTORED',
            'TERMINAL_UPDATED',
            'SALES_RETURN',
            'QUARANTINE_LOGGED',
            'SUPPLIER_RETURN',
            'SUPPLIER_PAYMENT_RECORDED',
            'CUSTOMER_CREDIT_REPAYMENT',
            'CUSTOMER_UPDATED',
            'CUSTOMER_SOFT_DELETED',
            'CUSTOMER_RESTORED',
            'REFILL_REMINDER_LOGGED',
            'SHIFT_OPENED',
            'SHIFT_CLOSED',
            'AI_INVOICE_COMMITTED',
            'STAFF_CREATED',
            'STAFF_UPDATED',
            'STAFF_PASSWORD_RESET_BY_ADMIN',
            'PASSWORD_CHANGED',
            'ADMIN_CREDENTIAL_RECOVERY',
            'TENANT_SUSPENDED',
            'TENANT_ACTIVATED',
            'TIER_CHANGED',
            'QUOTA_UPDATED',
            'PLATFORM_OTP_DISPATCHED',
            'PLATFORM_2FA_LOGIN'
        ]::text[])
    );
