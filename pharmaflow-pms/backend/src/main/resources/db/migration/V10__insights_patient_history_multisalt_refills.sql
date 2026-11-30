-- V10: Patient Revision History & 90-Day Soft Delete, Multi-Salt Combinations, Course Duration & Refills, Store Profile Audit

-- 1. Customers 90-day soft-delete retention & immutable revision history
ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ NULL,
    ADD COLUMN IF NOT EXISTS purge_after TIMESTAMPTZ NULL,
    ADD COLUMN IF NOT EXISTS deleted_by_username VARCHAR(100) NULL,
    ADD COLUMN IF NOT EXISTS deletion_reason TEXT NULL;

DROP INDEX IF EXISTS uq_customers_tenant_phone;
CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_tenant_phone
    ON customers (tenant_id, phone)
    WHERE phone::text <> ''::text AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_customers_tenant_deleted
    ON customers (tenant_id, deleted_at, purge_after);

CREATE TABLE IF NOT EXISTS customer_revision_history (
    id BIGSERIAL PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    customer_id BIGINT NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    action_type VARCHAR(30) NOT NULL CHECK (action_type IN ('CREATED', 'UPDATED', 'SOFT_DELETED', 'RESTORED')),
    changed_by_user_id BIGINT NULL REFERENCES users(id) ON DELETE SET NULL,
    changed_by_username VARCHAR(100) NOT NULL,
    previous_snapshot_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    new_snapshot_json JSONB NULL,
    change_summary TEXT NOT NULL DEFAULT '',
    changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_customer_rev_history_tenant_cust
    ON customer_revision_history (tenant_id, customer_id, changed_at DESC);

INSERT INTO customer_revision_history (
    tenant_id,
    customer_id,
    action_type,
    changed_by_user_id,
    changed_by_username,
    previous_snapshot_json,
    new_snapshot_json,
    change_summary,
    changed_at
)
SELECT c.tenant_id,
       c.id,
       'CREATED',
       NULL,
       'system-migration',
       '{}'::jsonb,
       jsonb_build_object(
           'name', c.name,
           'phone', c.phone,
           'address', c.address,
           'creditLimit', c.credit_limit,
           'chronicNotes', c.chronic_notes,
           'active', c.active
       ),
       'Baseline customer profile snapshot',
       c.created_at
FROM customers c
WHERE NOT EXISTS (
    SELECT 1 FROM customer_revision_history h WHERE h.customer_id = c.id
);

-- 2. Multi-Salt Combinations, N/A flag & Default Course Duration on catalog_items
ALTER TABLE catalog_items
    ADD COLUMN IF NOT EXISTS salt_components JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS is_salt_not_applicable BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS default_course_days INT NULL CHECK (default_course_days IS NULL OR default_course_days >= 1);

UPDATE catalog_items
SET is_salt_not_applicable = CASE
        WHEN UPPER(TRIM(generic_salt)) IN ('N/A', 'NA', 'NONE', '-') THEN TRUE
        ELSE FALSE
    END,
    salt_components = CASE
        WHEN UPPER(TRIM(generic_salt)) IN ('N/A', 'NA', 'NONE', '-') THEN '[]'::jsonb
        ELSE COALESCE(
            (
                SELECT jsonb_agg(jsonb_build_object('saltName', TRIM(part), 'strength', ''))
                FROM unnest(string_to_array(generic_salt, '+')) AS part
                WHERE TRIM(part) <> ''
            ),
            '[]'::jsonb
        )
    END
WHERE salt_components = '[]'::jsonb
  AND is_salt_not_applicable = FALSE;

CREATE INDEX IF NOT EXISTS idx_catalog_salt_components
    ON catalog_items USING GIN (salt_components);

-- 3. Course duration, expected refill date & WhatsApp reminder tracking on sales_bill_items
ALTER TABLE sales_bill_items
    ADD COLUMN IF NOT EXISTS course_days INT NULL CHECK (course_days IS NULL OR course_days >= 1),
    ADD COLUMN IF NOT EXISTS expected_refill_date DATE NULL,
    ADD COLUMN IF NOT EXISTS last_reminded_at TIMESTAMPTZ NULL;

CREATE INDEX IF NOT EXISTS idx_sales_bill_items_refill_date
    ON sales_bill_items (tenant_id, expected_refill_date)
    WHERE expected_refill_date IS NOT NULL;

-- 4. Tenant Settings auto-refill feature flag
ALTER TABLE tenant_settings
    ADD COLUMN IF NOT EXISTS auto_refill_reminders_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- 5. Audit log action types extension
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
            'PLATFORM_OTP_DISPATCHED'
        ]::text[])
    );
