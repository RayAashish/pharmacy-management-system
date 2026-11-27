-- PharmaFlow Phase 3 Delta Upgrade:
-- 1. Unlimited Custom-Named Terminals & Per-Terminal Paper Override
-- 2. Partial & Multi-Stage Sales Returns + Quarantine Routing
-- 3. Customer Credit (Khata) & Chronic Patient Ledger + Repayments
-- 4. Supplier Purchase Returns & Expiry Debit Notes (PRN)
-- 5. Counter Cash Drawer Shift Management & Z-Report Reconciliation

-- 1. Enhance terminals for unlimited custom-named counters
ALTER TABLE terminals ADD COLUMN receipt_paper_size VARCHAR(20);
ALTER TABLE terminals ADD CONSTRAINT chk_terminals_paper
    CHECK (receipt_paper_size IS NULL OR receipt_paper_size IN ('80MM', '58MM', 'A4'));
ALTER TABLE terminals DROP CONSTRAINT IF EXISTS terminals_terminal_type_check;
ALTER TABLE terminals ADD CONSTRAINT terminals_terminal_type_check
    CHECK (terminal_type IN ('POS_COUNTER', 'DATA_ENTRY', 'SUPERVISOR', 'HYBRID'));
ALTER TABLE terminals ALTER COLUMN terminal_type SET DEFAULT 'HYBRID';

-- 2. Customers (Khata Credit & Chronic Care Ledger)
CREATE TABLE customers (
    id             BIGSERIAL PRIMARY KEY,
    tenant_id      UUID           NOT NULL REFERENCES tenants (id),
    name           VARCHAR(160)   NOT NULL,
    phone          VARCHAR(40)    NOT NULL DEFAULT '',
    address        VARCHAR(300)   NOT NULL DEFAULT '',
    credit_balance NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    credit_limit   NUMERIC(12, 2) NOT NULL DEFAULT 5000.00 CHECK (credit_limit >= 0),
    chronic_notes  TEXT           NOT NULL DEFAULT '',
    active         BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_customers_tenant_name ON customers (tenant_id, LOWER(name));
CREATE UNIQUE INDEX uq_customers_tenant_phone ON customers (tenant_id, phone) WHERE phone <> '';

CREATE TABLE customer_credit_payments (
    id                    BIGSERIAL PRIMARY KEY,
    tenant_id             UUID           NOT NULL REFERENCES tenants (id),
    customer_id           BIGINT         NOT NULL REFERENCES customers (id),
    amount                NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    payment_mode          VARCHAR(30)    NOT NULL CHECK (payment_mode IN ('CASH', 'QR_DIGITAL', 'CARD')),
    reference_no          VARCHAR(80)    NOT NULL DEFAULT '',
    notes                 VARCHAR(300)   NOT NULL DEFAULT '',
    received_by           VARCHAR(64)    NOT NULL,
    terminal_id           BIGINT         REFERENCES terminals (id),
    terminal_code         VARCHAR(40)    NOT NULL,
    terminal_display_name VARCHAR(100)   NOT NULL DEFAULT '',
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_customer_credit_payments_tenant ON customer_credit_payments (tenant_id, customer_id, created_at DESC);

-- 3. Link sales_bills to historical terminal & customer references, and track returned units
ALTER TABLE sales_bills ADD COLUMN terminal_id BIGINT REFERENCES terminals (id);
ALTER TABLE sales_bills ADD COLUMN terminal_display_name VARCHAR(100) NOT NULL DEFAULT '';
ALTER TABLE sales_bills ADD COLUMN customer_id BIGINT REFERENCES customers (id);

UPDATE sales_bills b
SET terminal_id = t.id,
    terminal_display_name = t.name
FROM terminals t
WHERE b.tenant_id = t.tenant_id
  AND LOWER(b.terminal_code) = LOWER(t.code);

UPDATE sales_bills
SET terminal_display_name = terminal_code
WHERE terminal_display_name = '';

ALTER TABLE sales_bill_items ADD COLUMN returned_base_units BIGINT NOT NULL DEFAULT 0;
ALTER TABLE sales_bill_items ADD CONSTRAINT chk_sales_bill_items_returned
    CHECK (returned_base_units >= 0 AND returned_base_units <= base_units_deducted);

-- 4. Per-tenant return & shift numbering sequences
CREATE TABLE tenant_return_sequences (
    tenant_id           UUID PRIMARY KEY REFERENCES tenants (id),
    sales_return_val    BIGINT NOT NULL DEFAULT 0,
    purchase_return_val BIGINT NOT NULL DEFAULT 0,
    shift_val           BIGINT NOT NULL DEFAULT 0
);

INSERT INTO tenant_return_sequences (tenant_id, sales_return_val, purchase_return_val, shift_val)
SELECT id, 0, 0, 0
FROM tenants
WHERE tenant_slug <> 'pharmaflow-platform'
ON CONFLICT (tenant_id) DO NOTHING;

-- 5. Comprehensive Sales Returns & Quarantine Routing
CREATE TABLE sales_returns (
    id                       BIGSERIAL PRIMARY KEY,
    tenant_id                UUID           NOT NULL REFERENCES tenants (id),
    return_number            VARCHAR(40)    NOT NULL,
    original_bill_id         BIGINT         REFERENCES sales_bills (id),
    original_invoice_number  VARCHAR(48),
    terminal_id              BIGINT         NOT NULL REFERENCES terminals (id),
    terminal_code            VARCHAR(40)    NOT NULL,
    terminal_display_name    VARCHAR(100)   NOT NULL,
    processed_by_user_id     BIGINT         NOT NULL REFERENCES users (id),
    processed_by_username    VARCHAR(64)    NOT NULL,
    customer_id              BIGINT         REFERENCES customers (id),
    customer_name            VARCHAR(160)   NOT NULL DEFAULT 'Walk-in Customer',
    customer_phone           VARCHAR(40)    NOT NULL DEFAULT '',
    return_reason            VARCHAR(50)    NOT NULL CHECK (
        return_reason IN (
            'WRONG_MEDICINE', 'DOCTOR_CHANGED_RX', 'EXCESS_QUANTITY',
            'ADVERSE_REACTION', 'DAMAGED_DEFECTIVE', 'NEAR_EXPIRY_COMPLAINT', 'OTHER'
        )
    ),
    refund_mode              VARCHAR(40)    NOT NULL CHECK (
        refund_mode IN ('CASH', 'QR_DIGITAL', 'CUSTOMER_CREDIT_NOTE')
    ),
    subtotal_refund          NUMERIC(12, 2) NOT NULL DEFAULT 0,
    discount_reversed        NUMERIC(12, 2) NOT NULL DEFAULT 0,
    tax_refund               NUMERIC(12, 2) NOT NULL DEFAULT 0,
    net_refund_amount        NUMERIC(12, 2) NOT NULL DEFAULT 0,
    supervisor_approved_by   VARCHAR(64),
    notes                    TEXT           NOT NULL DEFAULT '',
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sales_returns_tenant_number UNIQUE (tenant_id, return_number)
);

CREATE INDEX idx_sales_returns_tenant_created ON sales_returns (tenant_id, created_at DESC);
CREATE INDEX idx_sales_returns_bill ON sales_returns (tenant_id, original_bill_id);

CREATE TABLE sales_return_items (
    id                    BIGSERIAL PRIMARY KEY,
    tenant_id             UUID           NOT NULL REFERENCES tenants (id),
    sales_return_id       BIGINT         NOT NULL REFERENCES sales_returns (id) ON DELETE CASCADE,
    original_bill_item_id BIGINT         REFERENCES sales_bill_items (id),
    item_id               BIGINT         NOT NULL REFERENCES catalog_items (id),
    batch_id              BIGINT         NOT NULL REFERENCES stock_batches (id),
    brand_name            VARCHAR(160)   NOT NULL,
    generic_salt          VARCHAR(200)   NOT NULL,
    batch_number          VARCHAR(64)    NOT NULL,
    expiry_date           DATE,
    units_per_pack        INT            NOT NULL,
    returned_base_units   BIGINT         NOT NULL CHECK (returned_base_units > 0),
    unit_price_at_sale    NUMERIC(12, 2) NOT NULL,
    discount_reversed     NUMERIC(12, 2) NOT NULL DEFAULT 0,
    tax_rate_percent      NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    tax_refund            NUMERIC(12, 2) NOT NULL DEFAULT 0,
    line_refund_amount    NUMERIC(12, 2) NOT NULL,
    stock_disposition     VARCHAR(30)    NOT NULL CHECK (
        stock_disposition IN ('RESELLABLE_TO_BATCH', 'QUARANTINE_DAMAGED', 'QUARANTINE_EXPIRED')
    )
);

CREATE INDEX idx_sales_return_items_tenant ON sales_return_items (tenant_id, sales_return_id);

CREATE TABLE quarantine_stock_logs (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     UUID        NOT NULL REFERENCES tenants (id),
    item_id       BIGINT      NOT NULL REFERENCES catalog_items (id),
    batch_id      BIGINT      NOT NULL REFERENCES stock_batches (id),
    source_type   VARCHAR(30) NOT NULL CHECK (source_type IN ('SALES_RETURN', 'SHELF_DAMAGE', 'EXPIRED')),
    source_ref_id BIGINT,
    base_units    BIGINT      NOT NULL CHECK (base_units > 0),
    reason        TEXT        NOT NULL DEFAULT '',
    status        VARCHAR(30) NOT NULL DEFAULT 'PENDING_SUPPLIER_RETURN' CHECK (
        status IN ('PENDING_SUPPLIER_RETURN', 'RETURNED_TO_SUPPLIER', 'DISPOSED')
    ),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_quarantine_stock_tenant_status ON quarantine_stock_logs (tenant_id, status, created_at DESC);

ALTER TABLE controlled_drug_entries ALTER COLUMN bill_id DROP NOT NULL;
ALTER TABLE controlled_drug_entries DROP CONSTRAINT IF EXISTS controlled_drug_entries_status_check;
ALTER TABLE controlled_drug_entries ADD CONSTRAINT controlled_drug_entries_status_check
    CHECK (status IN ('DISPENSED', 'VOIDED', 'RETURNED'));
ALTER TABLE controlled_drug_entries ADD COLUMN return_id BIGINT REFERENCES sales_returns (id);

-- 6. Supplier Purchase Returns & Expiry Debit Notes (PRN)
CREATE TABLE supplier_returns (
    id                    BIGSERIAL PRIMARY KEY,
    tenant_id             UUID           NOT NULL REFERENCES tenants (id),
    debit_note_number     VARCHAR(40)    NOT NULL,
    supplier_id           BIGINT         NOT NULL REFERENCES suppliers (id),
    terminal_id           BIGINT         REFERENCES terminals (id),
    terminal_code         VARCHAR(40)    NOT NULL,
    terminal_display_name VARCHAR(100)   NOT NULL,
    created_by            VARCHAR(64)    NOT NULL,
    return_date           DATE           NOT NULL,
    subtotal              NUMERIC(12, 2) NOT NULL,
    tax_amount            NUMERIC(12, 2) NOT NULL,
    total_amount          NUMERIC(12, 2) NOT NULL,
    notes                 VARCHAR(400)   NOT NULL DEFAULT '',
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_supplier_returns_tenant_number UNIQUE (tenant_id, debit_note_number)
);

CREATE INDEX idx_supplier_returns_tenant ON supplier_returns (tenant_id, created_at DESC);

CREATE TABLE supplier_return_items (
    id                     BIGSERIAL PRIMARY KEY,
    tenant_id              UUID           NOT NULL REFERENCES tenants (id),
    supplier_return_id     BIGINT         NOT NULL REFERENCES supplier_returns (id) ON DELETE CASCADE,
    quarantine_log_id      BIGINT         REFERENCES quarantine_stock_logs (id),
    item_id                BIGINT         NOT NULL REFERENCES catalog_items (id),
    batch_id               BIGINT         NOT NULL REFERENCES stock_batches (id),
    batch_number           VARCHAR(64)    NOT NULL,
    expiry_date            DATE           NOT NULL,
    base_units_returned    BIGINT         NOT NULL CHECK (base_units_returned > 0),
    units_per_pack         INT            NOT NULL,
    purchase_rate_per_pack NUMERIC(12, 2) NOT NULL,
    tax_rate_percent       NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    line_total             NUMERIC(12, 2) NOT NULL,
    reason                 VARCHAR(200)   NOT NULL DEFAULT ''
);

CREATE INDEX idx_supplier_return_items_tenant ON supplier_return_items (tenant_id, supplier_return_id);

-- 7. Counter Cash Drawer Shift Management & Z-Report
CREATE TABLE counter_shifts (
    id                           BIGSERIAL PRIMARY KEY,
    tenant_id                    UUID           NOT NULL REFERENCES tenants (id),
    shift_number                 VARCHAR(40)    NOT NULL,
    terminal_id                  BIGINT         NOT NULL REFERENCES terminals (id),
    terminal_code                VARCHAR(40)    NOT NULL,
    terminal_display_name        VARCHAR(100)   NOT NULL,
    opened_by_username           VARCHAR(64)    NOT NULL,
    closed_by_username           VARCHAR(64),
    status                       VARCHAR(20)    NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    opening_cash_float           NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (opening_cash_float >= 0),
    expected_cash                NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    counted_cash                 NUMERIC(12, 2),
    cash_variance                NUMERIC(12, 2),
    cash_sales_total             NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    qr_sales_total               NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    card_sales_total             NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    credit_sales_total           NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    cash_refunds_total           NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    credit_repayments_cash_total NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    notes                        VARCHAR(400)   NOT NULL DEFAULT '',
    opened_at                    TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    closed_at                    TIMESTAMPTZ,
    CONSTRAINT uq_counter_shifts_tenant_number UNIQUE (tenant_id, shift_number)
);

CREATE UNIQUE INDEX uq_counter_shifts_open_terminal ON counter_shifts (tenant_id, terminal_id) WHERE status = 'OPEN';
CREATE INDEX idx_counter_shifts_tenant_opened ON counter_shifts (tenant_id, opened_at DESC);

-- 8. Expand audit_logs allowed actions
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_type_check;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_action_type_check CHECK (
    action_type IN (
        'BILL_FINALIZED', 'BILL_VOIDED', 'STOCK_ADJUSTED', 'PURCHASE_ADDED',
        'SETTINGS_UPDATED', 'BACKUP_CREATED', 'BACKUP_RESTORED',
        'TERMINAL_UPDATED', 'SALES_RETURN', 'QUARANTINE_LOGGED',
        'SUPPLIER_RETURN', 'CUSTOMER_CREDIT_REPAYMENT', 'SHIFT_OPENED', 'SHIFT_CLOSED'
    )
);

-- 9. Seed Generic Salt Substitutes + Sample Chronic & Khata Customers for Kenish Medico
DO $$
DECLARE
    t_kenish   UUID := '11111111-1111-4111-8111-111111111111';
    v_med_sub1 BIGINT;
    v_med_sub2 BIGINT;
    v_med_sub3 BIGINT;
    v_cust_ward BIGINT;
    v_cust_ramesh BIGINT;
    v_term_id  BIGINT;
    v_bill_id  BIGINT;
    v_inv_seq  BIGINT;
BEGIN
    IF EXISTS (SELECT 1 FROM tenants WHERE id = t_kenish) THEN
        -- Substitute brands matching exact generic salts already present in Tenant #1
        INSERT INTO catalog_items (
            tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
            dosage_form, unit_type, units_per_pack, hsn_or_category_code,
            tax_rate_percent, drug_schedule, reorder_level_base_units, active
        ) VALUES (
            t_kenish, 'PF-SUB-101', '8901001001018', 'Calpol 650', 'Paracetamol 650 mg', 'GSK Clinical',
            'TABLET', 'STRIP', 15, 'HSN-3004', 0.00, 'GENERAL', 45, TRUE
        )
        ON CONFLICT (tenant_id, sku) DO NOTHING
        RETURNING id INTO v_med_sub1;

        IF v_med_sub1 IS NOT NULL THEN
            INSERT INTO stock_batches (
                tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
                base_units_available, initial_base_units, units_per_pack_snapshot, version
            ) VALUES (
                t_kenish, v_med_sub1, 'CP26A12', CURRENT_DATE + INTERVAL '320 days', 32.00, 23.50, 150, 150, 15, 0
            );
        END IF;

        INSERT INTO catalog_items (
            tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
            dosage_form, unit_type, units_per_pack, hsn_or_category_code,
            tax_rate_percent, drug_schedule, reorder_level_base_units, active
        ) VALUES (
            t_kenish, 'PF-SUB-102', '8901001001025', 'Clavam 625', 'Amoxicillin 500 mg + Clavulanic Acid 125 mg', 'Alkem Labs',
            'TABLET', 'STRIP', 10, 'HSN-3004', 0.00, 'GENERAL', 30, TRUE
        )
        ON CONFLICT (tenant_id, sku) DO NOTHING
        RETURNING id INTO v_med_sub2;

        IF v_med_sub2 IS NOT NULL THEN
            INSERT INTO stock_batches (
                tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
                base_units_available, initial_base_units, units_per_pack_snapshot, version
            ) VALUES (
                t_kenish, v_med_sub2, 'CL26M08', CURRENT_DATE + INTERVAL '290 days', 198.00, 154.00, 80, 80, 10, 0
            );
        END IF;

        INSERT INTO catalog_items (
            tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
            dosage_form, unit_type, units_per_pack, hsn_or_category_code,
            tax_rate_percent, drug_schedule, reorder_level_base_units, active
        ) VALUES (
            t_kenish, 'PF-SUB-103', '8901001001032', 'Aztor 20', 'Atorvastatin 20 mg', 'Sun Pharma',
            'TABLET', 'STRIP', 15, 'HSN-3004', 0.00, 'GENERAL', 30, TRUE
        )
        ON CONFLICT (tenant_id, sku) DO NOTHING
        RETURNING id INTO v_med_sub3;

        IF v_med_sub3 IS NOT NULL THEN
            INSERT INTO stock_batches (
                tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
                base_units_available, initial_base_units, units_per_pack_snapshot, version
            ) VALUES (
                t_kenish, v_med_sub3, 'AZT26P03', CURRENT_DATE + INTERVAL '410 days', 135.00, 99.00, 90, 90, 15, 0
            );
        END IF;

        -- Customers (Khata + Chronic Care)
        INSERT INTO customers (tenant_id, name, phone, address, credit_balance, credit_limit, chronic_notes)
        VALUES (
            t_kenish, 'Mercy Outpatient Ward', '+1-555-809-0010', 'Medical Complex Wing B',
            145.29, 25000.00, 'Institutional ward credit account'
        )
        ON CONFLICT (tenant_id, phone) WHERE phone <> '' DO NOTHING
        RETURNING id INTO v_cust_ward;

        IF v_cust_ward IS NOT NULL THEN
            UPDATE sales_bills
            SET customer_id = v_cust_ward
            WHERE tenant_id = t_kenish AND customer_phone = '+1-555-809-0010';
        END IF;

        INSERT INTO customers (tenant_id, name, phone, address, credit_balance, credit_limit, chronic_notes)
        VALUES (
            t_kenish, 'Ramesh Adhikari', '+977-9841552211', 'Ward 5, Main Road',
            0.00, 5000.00, 'Type-2 Diabetes & Hypertension · Monthly refill: Glycomet 500 SR + Telma 40'
        )
        ON CONFLICT (tenant_id, phone) WHERE phone <> '' DO NOTHING
        RETURNING id INTO v_cust_ramesh;

        -- Link a sample chronic refill invoice for Ramesh if Glycomet (id=5) and Telma (id=6) exist
        IF v_cust_ramesh IS NOT NULL AND EXISTS (SELECT 1 FROM catalog_items WHERE id = 5 AND tenant_id = t_kenish) THEN
            SELECT id INTO v_term_id FROM terminals WHERE tenant_id = t_kenish ORDER BY id ASC LIMIT 1;
            INSERT INTO tenant_invoice_sequences (tenant_id, last_val)
            VALUES (t_kenish, 1)
            ON CONFLICT (tenant_id) DO UPDATE SET last_val = tenant_invoice_sequences.last_val + 1
            RETURNING last_val INTO v_inv_seq;

            INSERT INTO sales_bills (
                tenant_id, invoice_number, status, terminal_id, terminal_code, terminal_display_name,
                cashier_username, customer_id, customer_name, customer_phone,
                subtotal_amount, line_discount_total, bill_discount_percent, bill_discount_amount,
                taxable_amount, tax_amount, grand_total, paid_amount, change_amount,
                notes, finalized_at, created_at, updated_at
            ) VALUES (
                t_kenish, 'INV-2026-27-' || LPAD(v_inv_seq::text, 6, '0'), 'FINALIZED',
                v_term_id, 'Counter-1', COALESCE((SELECT name FROM terminals WHERE id = v_term_id), 'Front POS Counter 1'),
                'pharmacist', v_cust_ramesh, 'Ramesh Adhikari', '+977-9841552211',
                168.00, 0.00, 0.00, 0.00, 168.00, 0.00, 168.00, 168.00, 0.00,
                'Monthly chronic refill', NOW() - INTERVAL '15 days', NOW() - INTERVAL '15 days', NOW() - INTERVAL '15 days'
            ) RETURNING id INTO v_bill_id;

            INSERT INTO sales_bill_items (
                tenant_id, bill_id, item_id, batch_id, item_brand_name, item_generic_salt,
                dosage_form, unit_type, drug_schedule, batch_number, expiry_date,
                sell_unit_mode, quantity, units_per_pack, base_units_deducted, unit_mrp_per_pack,
                line_gross_amount, discount_percent, discount_amount, taxable_amount, tax_rate_percent, tax_amount, line_total
            )
            SELECT
                t_kenish, v_bill_id, m.id, sb.id, m.brand_name, m.generic_salt,
                m.dosage_form, m.unit_type, m.drug_schedule, sb.batch_number, sb.expiry_date,
                'PACK', 1, m.units_per_pack, m.units_per_pack, sb.mrp_per_pack,
                sb.mrp_per_pack, 0.00, 0.00, sb.mrp_per_pack, m.tax_rate_percent, 0.00, sb.mrp_per_pack
            FROM catalog_items m
            JOIN LATERAL (
                SELECT * FROM stock_batches b
                WHERE b.item_id = m.id AND b.tenant_id = t_kenish AND b.expiry_date > CURRENT_DATE
                ORDER BY b.expiry_date ASC LIMIT 1
            ) sb ON TRUE
            WHERE m.id IN (5, 6) AND m.tenant_id = t_kenish;
        END IF;
    END IF;
END $$;
