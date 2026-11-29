-- V9: Strict non-negative inventory constraints & covering FEFO allocation index

ALTER TABLE stock_batches
    DROP CONSTRAINT IF EXISTS chk_batches_non_negative_stock;

ALTER TABLE stock_batches
    ADD CONSTRAINT chk_batches_non_negative_stock CHECK (base_units_available >= 0);

CREATE INDEX IF NOT EXISTS idx_stock_batches_fefo_available
    ON stock_batches (tenant_id, item_id, expiry_date ASC, id ASC)
    WHERE base_units_available > 0;
