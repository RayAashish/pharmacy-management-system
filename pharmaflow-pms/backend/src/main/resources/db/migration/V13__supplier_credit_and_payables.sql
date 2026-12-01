-- V13: Supplier Credit & Accounts Payable Ledger, Purchase Due Terms & PRN Payable Offset

ALTER TABLE suppliers
    ADD COLUMN IF NOT EXISTS payable_balance NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS default_credit_days INT NOT NULL DEFAULT 30,
    ADD COLUMN IF NOT EXISTS gst_vat_number VARCHAR(60) NULL,
    ADD COLUMN IF NOT EXISTS bank_or_upi_details VARCHAR(255) NULL;

ALTER TABLE purchase_invoices
    ADD COLUMN IF NOT EXISTS payment_status VARCHAR(24) NOT NULL DEFAULT 'UNPAID_CREDIT',
    ADD COLUMN IF NOT EXISTS payment_mode VARCHAR(30) NULL,
    ADD COLUMN IF NOT EXISTS amount_paid NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS balance_payable NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS credit_days INT NOT NULL DEFAULT 30,
    ADD COLUMN IF NOT EXISTS due_date DATE NULL,
    ADD COLUMN IF NOT EXISTS payment_reference VARCHAR(100) NULL;

ALTER TABLE purchase_invoices
    DROP CONSTRAINT IF EXISTS purchase_invoices_payment_status_check;

ALTER TABLE purchase_invoices
    ADD CONSTRAINT purchase_invoices_payment_status_check
        CHECK (payment_status IN ('PAID', 'PARTIAL_CREDIT', 'UNPAID_CREDIT'));

-- Reconcile existing pre-V13 historical purchases as settled against historical payable_balance=0
UPDATE purchase_invoices
SET payment_status = 'PAID',
    payment_mode = COALESCE(payment_mode, 'CASH'),
    amount_paid = total_amount,
    balance_payable = 0.00,
    credit_days = COALESCE(credit_days, 30),
    due_date = COALESCE(due_date, (invoice_date + INTERVAL '30 days')::date)
WHERE due_date IS NULL;

ALTER TABLE supplier_returns
    ADD COLUMN IF NOT EXISTS adjust_against_payable BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS credit_offset_applied NUMERIC(14, 2) NOT NULL DEFAULT 0.00;

CREATE TABLE IF NOT EXISTS supplier_ledger_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id) ON DELETE CASCADE,
    purchase_invoice_id BIGINT NULL REFERENCES purchase_invoices(id) ON DELETE SET NULL,
    supplier_return_id BIGINT NULL REFERENCES supplier_returns(id) ON DELETE SET NULL,
    entry_type VARCHAR(30) NOT NULL CHECK (entry_type IN ('PURCHASE_CREDIT_DEBIT', 'SUPPLIER_PAYMENT', 'PRN_RETURN_CREDIT', 'ADJUSTMENT')),
    reference_number VARCHAR(80) NOT NULL DEFAULT '',
    payment_mode VARCHAR(30) NULL,
    amount NUMERIC(14, 2) NOT NULL,
    running_payable_balance NUMERIC(14, 2) NOT NULL,
    notes TEXT NULL,
    recorded_by_username VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_supplier_ledger_tenant_sup
    ON supplier_ledger_entries (tenant_id, supplier_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_purchase_invoices_payables_due
    ON purchase_invoices (tenant_id, supplier_id, payment_status, due_date);

-- Extend audit_logs CHECK constraint for SUPPLIER_PAYMENT_RECORDED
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
            'PLATFORM_OTP_DISPATCHED'
        ]::text[])
    );
