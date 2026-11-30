-- V12: Widen KYC & Country Code columns + add idempotent offline/peer sync columns & receipts log

ALTER TABLE customers
    ALTER COLUMN phone_country_code TYPE VARCHAR(16),
    ALTER COLUMN id_document_type TYPE VARCHAR(80),
    ALTER COLUMN id_document_number TYPE VARCHAR(100);

ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS client_mutation_id VARCHAR(120) NULL;

ALTER TABLE customer_credit_payments
    ADD COLUMN IF NOT EXISTS client_mutation_id VARCHAR(120) NULL;

ALTER TABLE sales_bills
    ADD COLUMN IF NOT EXISTS client_mutation_id VARCHAR(120) NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_customers_tenant_client_mutation
    ON customers (tenant_id, client_mutation_id)
    WHERE client_mutation_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_credit_payments_tenant_client_mutation
    ON customer_credit_payments (tenant_id, client_mutation_id)
    WHERE client_mutation_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_sales_bills_tenant_client_mutation
    ON sales_bills (tenant_id, client_mutation_id)
    WHERE client_mutation_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS sync_outbox_receipts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    client_mutation_id VARCHAR(120) NOT NULL,
    operation_type VARCHAR(48) NOT NULL,
    entity_id VARCHAR(80) NOT NULL,
    response_json TEXT NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_sync_outbox_tenant_mutation UNIQUE (tenant_id, client_mutation_id)
);

CREATE INDEX IF NOT EXISTS idx_sync_outbox_tenant_processed
    ON sync_outbox_receipts (tenant_id, processed_at DESC);
