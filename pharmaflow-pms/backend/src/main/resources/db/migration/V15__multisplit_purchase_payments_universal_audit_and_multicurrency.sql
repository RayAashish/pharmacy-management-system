-- V15: NepalPharma Rebrand Defaults, Multi-Split Purchase/Settlement Payments, Universal Field-Level Revision History & NPR<->INR Multi-Currency Billing

-- 1. Rebrand default demo / platform titles cleanly & default seed currency from $ -> Rs (NPR)
UPDATE tenants
SET pharmacy_name = 'NepalPharma Cloud Control Plane',
    legal_entity_name = 'NepalPharma SaaS Platform'
WHERE id = '00000000-0000-4000-8000-000000000000'::uuid;

ALTER TABLE tenant_settings
    ALTER COLUMN currency_symbol SET DEFAULT 'Rs';

UPDATE tenant_settings
SET currency_symbol = 'Rs'
WHERE currency_symbol = '$';

UPDATE tenant_settings
SET store_name = 'NepalPharma Retail Pharmacy',
    legal_name = CASE WHEN legal_name = 'PharmaFlow Clinical Dispensary LLC' THEN 'NepalPharma Clinical Dispensary Pvt. Ltd.' ELSE legal_name END,
    receipt_footer = REPLACE(receipt_footer, 'choosing PharmaFlow.', 'choosing NepalPharma.')
WHERE store_name = 'PharmaFlow Retail Pharmacy'
   OR receipt_footer LIKE '%choosing PharmaFlow.%';

-- 2. Cross-Border NPR <-> INR Exchange Rate Preferences on tenant_settings
ALTER TABLE tenant_settings
    ADD COLUMN IF NOT EXISTS base_currency VARCHAR(8) NOT NULL DEFAULT 'NPR',
    ADD COLUMN IF NOT EXISTS secondary_currency_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS secondary_currency_code VARCHAR(8) NOT NULL DEFAULT 'INR',
    ADD COLUMN IF NOT EXISTS fx_rate_mode VARCHAR(24) NOT NULL DEFAULT 'PEGGED_OFFICIAL',
    ADD COLUMN IF NOT EXISTS official_pegged_rate NUMERIC(10, 4) NOT NULL DEFAULT 1.6000,
    ADD COLUMN IF NOT EXISTS custom_fx_rate NUMERIC(10, 4) NOT NULL DEFAULT 1.6000,
    ADD COLUMN IF NOT EXISTS allow_cashier_fx_override BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE tenant_settings
    DROP CONSTRAINT IF EXISTS tenant_settings_fx_rate_mode_check;

ALTER TABLE tenant_settings
    ADD CONSTRAINT tenant_settings_fx_rate_mode_check
        CHECK (fx_rate_mode IN ('PEGGED_OFFICIAL', 'LIVE_AUTO', 'CUSTOM'));

-- 3. Multi-Split Partial & Mixed-Mode Purchase Payments
CREATE TABLE IF NOT EXISTS purchase_payment_splits (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    purchase_id          BIGINT NOT NULL REFERENCES purchase_invoices(id) ON DELETE CASCADE,
    payment_mode         VARCHAR(32) NOT NULL CHECK (payment_mode IN ('CASH', 'BANK_TRANSFER', 'CHEQUE', 'UPI_ONLINE', 'FONEPAY_QR', 'CARD')),
    amount               NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    reference_number     VARCHAR(120) NULL,
    cheque_date          DATE NULL,
    notes                TEXT NULL,
    paid_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    recorded_by_username VARCHAR(100) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_purchase_payment_splits_lookup
    ON purchase_payment_splits (tenant_id, purchase_id, paid_at ASC);

-- Backfill existing paid / part-paid purchase invoices into itemized split rows safely
INSERT INTO purchase_payment_splits (
    id, tenant_id, purchase_id, payment_mode, amount, reference_number, notes, paid_at, recorded_by_username
)
SELECT
    (
        substr(md5('pps-' || pi.id::text), 1, 8) || '-' ||
        substr(md5('pps-' || pi.id::text), 9, 4) || '-' ||
        '4' || substr(md5('pps-' || pi.id::text), 14, 3) || '-' ||
        '8' || substr(md5('pps-' || pi.id::text), 18, 3) || '-' ||
        substr(md5('pps-' || pi.id::text), 21, 12)
    )::uuid,
    pi.tenant_id,
    pi.id,
    CASE
        WHEN UPPER(COALESCE(pi.payment_mode, 'CASH')) IN ('CASH', 'BANK_TRANSFER', 'CHEQUE', 'UPI_ONLINE', 'FONEPAY_QR', 'CARD')
            THEN UPPER(pi.payment_mode)
        ELSE 'CASH'
    END,
    pi.amount_paid,
    pi.payment_reference,
    'Baseline payment split migrated from purchase invoice',
    pi.created_at,
    pi.entered_by_username
FROM purchase_invoices pi
WHERE pi.amount_paid > 0
  AND NOT EXISTS (
      SELECT 1 FROM purchase_payment_splits s WHERE s.purchase_id = pi.id
  );

-- 4. Multi-Split Supplier Settlement Payments
CREATE TABLE IF NOT EXISTS supplier_settlement_splits (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    supplier_id          BIGINT NOT NULL REFERENCES suppliers(id) ON DELETE CASCADE,
    settlement_group_id  UUID NOT NULL,
    ledger_entry_id      UUID NULL REFERENCES supplier_ledger_entries(id) ON DELETE SET NULL,
    payment_mode         VARCHAR(32) NOT NULL CHECK (payment_mode IN ('CASH', 'BANK_TRANSFER', 'CHEQUE', 'UPI_ONLINE', 'FONEPAY_QR', 'CARD')),
    amount               NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    reference_number     VARCHAR(120) NULL,
    cheque_date          DATE NULL,
    notes                TEXT NULL,
    paid_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    recorded_by_username VARCHAR(100) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_supplier_settlement_splits_lookup
    ON supplier_settlement_splits (tenant_id, supplier_id, paid_at DESC);

-- 5. Support mixed-mode split repayments on customer_credit_payments as well
ALTER TABLE customer_credit_payments
    ADD COLUMN IF NOT EXISTS settlement_group_id UUID NULL,
    ADD COLUMN IF NOT EXISTS cheque_date DATE NULL;

DO $$
DECLARE
    constraint_name text;
BEGIN
    FOR constraint_name IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'customer_credit_payments'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%payment_mode%'
    LOOP
        EXECUTE format('ALTER TABLE customer_credit_payments DROP CONSTRAINT %I', constraint_name);
    END LOOP;
END $$;

ALTER TABLE customer_credit_payments
    ADD CONSTRAINT customer_credit_payments_mode_check
        CHECK (payment_mode IN ('CASH', 'QR_DIGITAL', 'CARD', 'BANK_TRANSFER', 'CHEQUE', 'UPI_ONLINE', 'FONEPAY_QR', 'KHATA_DEBIT'));

-- 6. Universal Field-Level Edit Audit History
CREATE TABLE IF NOT EXISTS entity_revision_history (
    id                     UUID PRIMARY KEY,
    tenant_id              UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    entity_type            VARCHAR(40) NOT NULL CHECK (entity_type IN (
        'MEDICINE', 'BATCH', 'SUPPLIER', 'PURCHASE', 'CUSTOMER',
        'STORE_SETTINGS', 'STAFF_USER', 'TERMINAL', 'EXCHANGE_RATE'
    )),
    entity_id              VARCHAR(64) NOT NULL,
    entity_label           VARCHAR(180) NOT NULL,
    action_type            VARCHAR(24) NOT NULL CHECK (action_type IN (
        'CREATED', 'UPDATED', 'SOFT_DELETED', 'RESTORED', 'STOCK_ADJUSTED'
    )),
    changed_by_user_id     BIGINT NULL REFERENCES users(id) ON DELETE SET NULL,
    changed_by_username    VARCHAR(100) NOT NULL,
    terminal_name          VARCHAR(100) NULL,
    field_diffs_json       JSONB NOT NULL DEFAULT '[]'::jsonb,
    previous_snapshot_json JSONB NULL,
    new_snapshot_json      JSONB NULL,
    change_reason          TEXT NULL,
    changed_at             TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_entity_revision_lookup
    ON entity_revision_history (tenant_id, entity_type, entity_id, changed_at DESC);

CREATE INDEX IF NOT EXISTS idx_entity_revision_recent
    ON entity_revision_history (tenant_id, changed_at DESC);

-- Backfill existing customer_revision_history rows into entity_revision_history cleanly
INSERT INTO entity_revision_history (
    id, tenant_id, entity_type, entity_id, entity_label, action_type,
    changed_by_user_id, changed_by_username, terminal_name,
    field_diffs_json, previous_snapshot_json, new_snapshot_json, change_reason, changed_at
)
SELECT
    (
        substr(md5('custrev-' || h.id::text), 1, 8) || '-' ||
        substr(md5('custrev-' || h.id::text), 9, 4) || '-' ||
        '4' || substr(md5('custrev-' || h.id::text), 14, 3) || '-' ||
        '8' || substr(md5('custrev-' || h.id::text), 18, 3) || '-' ||
        substr(md5('custrev-' || h.id::text), 21, 12)
    )::uuid,
    h.tenant_id,
    'CUSTOMER',
    h.customer_id::text,
    COALESCE(c.name, 'Customer #' || h.customer_id::text),
    h.action_type,
    h.changed_by_user_id,
    h.changed_by_username,
    'Counter',
    '[]'::jsonb,
    h.previous_snapshot_json,
    h.new_snapshot_json,
    h.change_summary,
    h.changed_at
FROM customer_revision_history h
LEFT JOIN customers c ON c.id = h.customer_id
WHERE NOT EXISTS (
    SELECT 1
    FROM entity_revision_history er
    WHERE er.entity_type = 'CUSTOMER'
      AND er.entity_id = h.customer_id::text
      AND er.changed_at = h.changed_at
      AND er.action_type = h.action_type
);

-- 7. Multi-Currency POS Checkout & Dual-Currency Shift Cash Drawer Columns
ALTER TABLE bill_payments
    ADD COLUMN IF NOT EXISTS tender_currency VARCHAR(8) NOT NULL DEFAULT 'NPR',
    ADD COLUMN IF NOT EXISTS tender_amount NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS exchange_rate_applied NUMERIC(10, 4) NOT NULL DEFAULT 1.0000,
    ADD COLUMN IF NOT EXISTS change_given_amount NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS change_given_currency VARCHAR(8) NOT NULL DEFAULT 'NPR';

UPDATE bill_payments
SET tender_amount = amount
WHERE tender_amount = 0 AND amount > 0;

ALTER TABLE sales_bills
    ADD COLUMN IF NOT EXISTS change_given_currency VARCHAR(8) NOT NULL DEFAULT 'NPR',
    ADD COLUMN IF NOT EXISTS change_given_amount NUMERIC(14, 2) NOT NULL DEFAULT 0.00;

UPDATE sales_bills
SET change_given_amount = change_amount
WHERE change_given_amount = 0 AND change_amount > 0;

ALTER TABLE counter_shifts
    ADD COLUMN IF NOT EXISTS opening_inr_float NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS expected_inr_cash NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS counted_inr_cash NUMERIC(14, 2) NULL,
    ADD COLUMN IF NOT EXISTS inr_cash_variance NUMERIC(14, 2) NULL,
    ADD COLUMN IF NOT EXISTS inr_cash_received_total NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS inr_change_returned_total NUMERIC(14, 2) NOT NULL DEFAULT 0.00;

-- Extend audit_logs action_type constraint for newly audited mutations
ALTER TABLE audit_logs
    DROP CONSTRAINT IF EXISTS audit_logs_action_type_check;

ALTER TABLE audit_logs
    ADD CONSTRAINT audit_logs_action_type_check CHECK (
        action_type::text = ANY (ARRAY[
            'BILL_FINALIZED',
            'BILL_VOIDED',
            'STOCK_ADJUSTED',
            'PURCHASE_ADDED',
            'PURCHASE_UPDATED',
            'SUPPLIER_UPDATED',
            'BATCH_UPDATED',
            'MEDICINE_CREATED',
            'MEDICINE_UPDATED',
            'EXCHANGE_RATE_UPDATED',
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
