-- V11: Customer country code (+91 / +977), ID Document KYC, Khata Debit ledger entries, and Deleted Vault partial index

-- 1. Customer phone country code & KYC document fields
ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS phone_country_code VARCHAR(10) NOT NULL DEFAULT '+977',
    ADD COLUMN IF NOT EXISTS id_document_type VARCHAR(40) NULL,
    ADD COLUMN IF NOT EXISTS id_document_number VARCHAR(80) NULL;

-- Partial index for fast 90-day Deleted Vault lookups
CREATE INDEX IF NOT EXISTS idx_customers_tenant_deleted_vault
    ON customers (tenant_id, deleted_at DESC)
    WHERE deleted_at IS NOT NULL;

-- Normalize unique active customer index to include phone_country_code + phone pairs while preserving existing behavior
DROP INDEX IF EXISTS uq_customers_tenant_phone;
CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_tenant_phone
    ON customers (tenant_id, phone_country_code, phone)
    WHERE phone::text <> ''::text AND deleted_at IS NULL;

-- 2. Extend customer_credit_payments to support immutable KHATA_DEBIT entries alongside REPAYMENT entries
ALTER TABLE customer_credit_payments
    ADD COLUMN IF NOT EXISTS transaction_type VARCHAR(30) NOT NULL DEFAULT 'REPAYMENT';

ALTER TABLE customer_credit_payments
    DROP CONSTRAINT IF EXISTS customer_credit_payments_payment_mode_check;

ALTER TABLE customer_credit_payments
    ADD CONSTRAINT customer_credit_payments_payment_mode_check
        CHECK (payment_mode IN ('CASH', 'QR_DIGITAL', 'CARD', 'KHATA_DEBIT'));

ALTER TABLE customer_credit_payments
    DROP CONSTRAINT IF EXISTS customer_credit_payments_transaction_type_check;

ALTER TABLE customer_credit_payments
    ADD CONSTRAINT customer_credit_payments_transaction_type_check
        CHECK (transaction_type IN ('REPAYMENT', 'KHATA_DEBIT'));

CREATE INDEX IF NOT EXISTS idx_sales_bills_tenant_customer_status_finalized
    ON sales_bills (tenant_id, customer_id, status, finalized_at DESC);
