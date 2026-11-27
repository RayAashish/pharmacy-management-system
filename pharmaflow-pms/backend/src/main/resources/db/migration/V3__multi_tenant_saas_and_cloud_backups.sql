-- PharmaFlow Phase 2 Incremental Upgrade: Multi-Tenant SaaS & Multi-Cloud Encrypted Backups

-- 1. Tenants Master Table
CREATE TABLE tenants (
    id                UUID PRIMARY KEY,
    tenant_slug       VARCHAR(80)  NOT NULL UNIQUE,
    pharmacy_name     VARCHAR(160) NOT NULL,
    legal_entity_name VARCHAR(200) NOT NULL DEFAULT '',
    drug_license_no   VARCHAR(100) NOT NULL DEFAULT '',
    tax_id            VARCHAR(100) NOT NULL DEFAULT '',
    address           TEXT         NOT NULL DEFAULT '',
    phone             VARCHAR(40)  NOT NULL DEFAULT '',
    email             VARCHAR(160) NOT NULL UNIQUE,
    subscription_tier VARCHAR(30)  NOT NULL DEFAULT 'TRIAL',
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Seed Platform Root Tenant (hosts SUPER_ADMIN) + Tenant #1 (migrated from store_settings) + Tenant #2 (Everest Care)
INSERT INTO tenants (
    id, tenant_slug, pharmacy_name, legal_entity_name, drug_license_no, tax_id,
    address, phone, email, subscription_tier, status
) VALUES (
    '00000000-0000-4000-8000-000000000000',
    'pharmaflow-platform',
    'PharmaFlow Cloud Control Plane',
    'PharmaFlow SaaS Platform',
    'PLATFORM-ROOT',
    'PLATFORM-ROOT',
    'Control Plane',
    '+0000000000',
    'superadmin@pharmaflow.io',
    'PLATFORM',
    'ACTIVE'
);

INSERT INTO tenants (
    id, tenant_slug, pharmacy_name, legal_entity_name, drug_license_no, tax_id,
    address, phone, email, subscription_tier, status
)
SELECT
    '11111111-1111-4111-8111-111111111111'::uuid,
    'kenish-medico',
    s.store_name,
    s.legal_name,
    s.license_number,
    s.tax_registration_no,
    s.address,
    s.phone,
    COALESCE(NULLIF(TRIM(s.email), ''), 'admin@kenishmedico.local'),
    'PRO',
    'ACTIVE'
FROM store_settings s
WHERE s.id = 1;

INSERT INTO tenants (
    id, tenant_slug, pharmacy_name, legal_entity_name, drug_license_no, tax_id,
    address, phone, email, subscription_tier, status
) VALUES (
    '22222222-2222-4222-8222-222222222222',
    'everest-care',
    'Everest Care Pharmacy',
    'Everest Care Wellness Pvt. Ltd.',
    'ECP-REG-2026-1092',
    'PAN-609182311',
    '14 Lakeside Medical Arcade, Pokhara',
    '+977 9801122334',
    'admin@everestcare.local',
    'STANDARD',
    'ACTIVE'
);

-- 2. Migrate store_settings -> tenant_settings (tenant-scoped)
CREATE TABLE tenant_settings (
    tenant_id           UUID PRIMARY KEY REFERENCES tenants (id),
    store_name          VARCHAR(160) NOT NULL,
    legal_name          VARCHAR(200) NOT NULL,
    tagline             VARCHAR(200) NOT NULL DEFAULT '',
    logo_url            VARCHAR(500) NOT NULL DEFAULT '/logo.svg',
    license_number      VARCHAR(100) NOT NULL,
    tax_registration_no VARCHAR(100) NOT NULL,
    address             VARCHAR(300) NOT NULL,
    phone               VARCHAR(60)  NOT NULL,
    email               VARCHAR(120) NOT NULL DEFAULT '',
    receipt_footer      VARCHAR(400) NOT NULL,
    receipt_paper_size  VARCHAR(16)  NOT NULL CHECK (receipt_paper_size IN ('80MM', '58MM', 'A4')),
    calendar_mode       VARCHAR(16)  NOT NULL CHECK (calendar_mode IN ('AD_ONLY', 'BS_AND_AD')),
    fiscal_year_code    VARCHAR(24)  NOT NULL,
    currency_symbol     VARCHAR(12)  NOT NULL DEFAULT '$',
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

INSERT INTO tenant_settings (
    tenant_id, store_name, legal_name, tagline, logo_url, license_number,
    tax_registration_no, address, phone, email, receipt_footer,
    receipt_paper_size, calendar_mode, fiscal_year_code, currency_symbol, updated_at
)
SELECT
    '11111111-1111-4111-8111-111111111111'::uuid,
    store_name, legal_name, tagline, logo_url, license_number,
    tax_registration_no, address, phone, email, receipt_footer,
    receipt_paper_size, calendar_mode, fiscal_year_code, currency_symbol, updated_at
FROM store_settings
WHERE id = 1;

INSERT INTO tenant_settings (
    tenant_id, store_name, legal_name, tagline, logo_url, license_number,
    tax_registration_no, address, phone, email, receipt_footer,
    receipt_paper_size, calendar_mode, fiscal_year_code, currency_symbol
) VALUES (
    '22222222-2222-4222-8222-222222222222',
    'Everest Care Pharmacy',
    'Everest Care Wellness Pvt. Ltd.',
    '24/7 Clinical Care & Genuine Dispensing',
    '/logo.svg',
    'ECP-REG-2026-1092',
    'PAN-609182311',
    '14 Lakeside Medical Arcade, Pokhara',
    '+977 9801122334',
    'admin@everestcare.local',
    'Thank you for trusting Everest Care Pharmacy. Verify batch & expiry before use.',
    '80MM',
    'BS_AND_AD',
    '2026-27',
    'Rs'
);

DROP TABLE store_settings;

-- 3. Per-tenant Sequential Invoice Counter
CREATE TABLE tenant_invoice_sequences (
    tenant_id UUID PRIMARY KEY REFERENCES tenants (id),
    last_val  BIGINT NOT NULL DEFAULT 0
);

INSERT INTO tenant_invoice_sequences (tenant_id, last_val)
VALUES (
    '11111111-1111-4111-8111-111111111111',
    COALESCE((SELECT last_value FROM sales_invoice_seq), 5)
);

-- 4. Add tenant_id UUID to all domain tables, backfill existing rows to Tenant #1, then enforce NOT NULL

ALTER TABLE users ADD COLUMN tenant_id UUID REFERENCES tenants (id);
ALTER TABLE users ADD COLUMN email VARCHAR(160);
UPDATE users SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE users ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_username_key;
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'PHARMACIST', 'CASHIER'));
ALTER TABLE users ADD CONSTRAINT uq_users_tenant_username UNIQUE (tenant_id, username);
CREATE INDEX idx_users_tenant_username ON users (tenant_id, LOWER(username));

ALTER TABLE terminals ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE terminals SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE terminals ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE terminals DROP CONSTRAINT IF EXISTS terminals_code_key;
ALTER TABLE terminals ADD CONSTRAINT uq_terminals_tenant_code UNIQUE (tenant_id, code);
CREATE INDEX idx_terminals_tenant_code ON terminals (tenant_id, code);

ALTER TABLE catalog_items ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE catalog_items SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE catalog_items ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE catalog_items DROP CONSTRAINT IF EXISTS catalog_items_sku_key;
ALTER TABLE catalog_items DROP CONSTRAINT IF EXISTS catalog_items_barcode_key;
ALTER TABLE catalog_items ADD CONSTRAINT uq_catalog_tenant_sku UNIQUE (tenant_id, sku);
CREATE UNIQUE INDEX uq_catalog_tenant_barcode ON catalog_items (tenant_id, barcode) WHERE barcode IS NOT NULL;
CREATE INDEX idx_catalog_tenant_brand ON catalog_items (tenant_id, LOWER(brand_name));
CREATE INDEX idx_catalog_tenant_generic ON catalog_items (tenant_id, LOWER(generic_salt));

ALTER TABLE suppliers ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE suppliers SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE suppliers ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE suppliers DROP CONSTRAINT IF EXISTS suppliers_name_key;
ALTER TABLE suppliers ADD CONSTRAINT uq_suppliers_tenant_name UNIQUE (tenant_id, name);
CREATE INDEX idx_suppliers_tenant ON suppliers (tenant_id, name);

ALTER TABLE stock_batches ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE stock_batches SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE stock_batches ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE stock_batches DROP CONSTRAINT IF EXISTS uq_stock_batch_item_number;
ALTER TABLE stock_batches ADD CONSTRAINT uq_stock_batch_tenant_item_number UNIQUE (tenant_id, item_id, batch_number);
CREATE INDEX idx_stock_batches_tenant_fefo ON stock_batches (tenant_id, item_id, expiry_date ASC, id ASC);

ALTER TABLE purchase_invoices ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE purchase_invoices SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE purchase_invoices ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE purchase_invoices DROP CONSTRAINT IF EXISTS uq_supplier_invoice;
ALTER TABLE purchase_invoices ADD CONSTRAINT uq_purchase_tenant_supplier_invoice UNIQUE (tenant_id, supplier_id, invoice_number);
CREATE INDEX idx_purchase_invoices_tenant ON purchase_invoices (tenant_id, created_at DESC);

ALTER TABLE purchase_items ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE purchase_items SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE purchase_items ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_purchase_items_tenant ON purchase_items (tenant_id, purchase_invoice_id);

ALTER TABLE stock_adjustments ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE stock_adjustments SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE stock_adjustments ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_stock_adjustments_tenant ON stock_adjustments (tenant_id, created_at DESC);

ALTER TABLE sales_bills ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE sales_bills SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE sales_bills ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE sales_bills DROP CONSTRAINT IF EXISTS sales_bills_invoice_number_key;
ALTER TABLE sales_bills ADD CONSTRAINT uq_sales_bills_tenant_invoice UNIQUE (tenant_id, invoice_number);
CREATE INDEX idx_sales_bills_tenant_status ON sales_bills (tenant_id, status, created_at DESC);

ALTER TABLE sales_bill_items ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE sales_bill_items SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE sales_bill_items ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_sales_bill_items_tenant ON sales_bill_items (tenant_id, bill_id);

ALTER TABLE bill_payments ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE bill_payments SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE bill_payments ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_bill_payments_tenant ON bill_payments (tenant_id, bill_id);

ALTER TABLE controlled_drug_entries ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE controlled_drug_entries SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE controlled_drug_entries ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_controlled_tenant_dispensed ON controlled_drug_entries (tenant_id, dispensed_at DESC);

ALTER TABLE audit_logs ADD COLUMN tenant_id UUID REFERENCES tenants (id);
UPDATE audit_logs SET tenant_id = '11111111-1111-4111-8111-111111111111' WHERE tenant_id IS NULL;
ALTER TABLE audit_logs ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_type_check;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_action_type_check CHECK (
    action_type IN (
        'BILL_FINALIZED', 'BILL_VOIDED', 'STOCK_ADJUSTED',
        'PURCHASE_ADDED', 'SETTINGS_UPDATED', 'BACKUP_CREATED', 'BACKUP_RESTORED'
    )
);
CREATE INDEX idx_audit_logs_tenant_created ON audit_logs (tenant_id, created_at DESC);

-- 5. Multi-Cloud Encrypted Backup Records Upgrade
ALTER TABLE backup_history ADD COLUMN tenant_id UUID REFERENCES tenants (id);
ALTER TABLE backup_history ADD COLUMN encryption_algorithm VARCHAR(40) NOT NULL DEFAULT 'AES-256-GCM';
ALTER TABLE backup_history ADD COLUMN snapshot_format VARCHAR(32) NOT NULL DEFAULT 'PFBACKUP_AES256';
ALTER TABLE backup_history ADD COLUMN local_status VARCHAR(40) NOT NULL DEFAULT 'LOCAL_SAVED';
ALTER TABLE backup_history ADD COLUMN r2_status VARCHAR(40) NOT NULL DEFAULT 'SKIPPED_NOT_CONFIGURED';
ALTER TABLE backup_history ADD COLUMN r2_object_key VARCHAR(400);
ALTER TABLE backup_history ADD COLUMN b2_status VARCHAR(40) NOT NULL DEFAULT 'SKIPPED_NOT_CONFIGURED';
ALTER TABLE backup_history ADD COLUMN b2_object_key VARCHAR(400);
ALTER TABLE backup_history ADD COLUMN s3_status VARCHAR(40) NOT NULL DEFAULT 'SKIPPED_NOT_CONFIGURED';
ALTER TABLE backup_history ADD COLUMN s3_object_key VARCHAR(400);

UPDATE backup_history
SET tenant_id = '11111111-1111-4111-8111-111111111111',
    encryption_algorithm = 'NONE_LEGACY',
    snapshot_format = 'LEGACY_SQL',
    local_status = 'LOCAL_SAVED'
WHERE tenant_id IS NULL;
ALTER TABLE backup_history ALTER COLUMN tenant_id SET NOT NULL;
CREATE INDEX idx_backup_history_tenant ON backup_history (tenant_id, created_at DESC);

-- 6. Seed SUPER_ADMIN + Demo Tenant #2 (Everest Care Pharmacy) safely without ID collisions
DO $$
DECLARE
    t_platform UUID := '00000000-0000-4000-8000-000000000000';
    t_everest  UUID := '22222222-2222-4222-8222-222222222222';
    v_sup_id   BIGINT;
    v_med1_id  BIGINT;
    v_med2_id  BIGINT;
    v_med3_id  BIGINT;
    v_batch1   BIGINT;
    v_batch2   BIGINT;
    v_batch3   BIGINT;
    v_po_id    BIGINT;
    v_bill_id  BIGINT;
BEGIN
    -- SUPER_ADMIN account (superadmin@pharmaflow.io / Super@123)
    INSERT INTO users (tenant_id, username, email, full_name, password_hash, pin_hash, role, active)
    VALUES (
        t_platform,
        'superadmin@pharmaflow.io',
        'superadmin@pharmaflow.io',
        'PharmaFlow Platform Super Admin',
        '$2a$10$/v2DcyNDkhjC14NupCzAIu3r9C3lxKWG532S7l9E3MBl32TaOZTsO',
        NULL,
        'SUPER_ADMIN',
        TRUE
    );

    -- Everest Care Terminals
    INSERT INTO terminals (tenant_id, code, name, terminal_type, active) VALUES
    (t_everest, 'Counter-1',    'Everest Main Counter 1', 'POS_COUNTER', TRUE),
    (t_everest, 'Data-Entry-1', 'Everest Backoffice Desk', 'DATA_ENTRY', TRUE);

    -- Everest Care Users (everest_admin / admin123 PIN 4444, everest_cashier / cash123 PIN 5555)
    INSERT INTO users (tenant_id, username, email, full_name, password_hash, pin_hash, role, active) VALUES
    (t_everest, 'everest_admin', 'admin@everestcare.local', 'Kiran Gurung (Everest Admin)',
     '$2a$10$rT2qlvOQI1TxDavNO0imWOwgGWDKYn3Y7/Wese6W9nF6GFIMCu2Ke',
     '$2a$10$TyKTlLohJCCPWKbJB1k/7OG31kcWH2/1bMPqcbLi4waSNO7Wqt80G', 'ADMIN', TRUE),
    (t_everest, 'everest_cashier', 'cashier@everestcare.local', 'Nisha Thapa (Everest Cashier)',
     '$2a$10$bW//N/YZPKAVjwWNXABvz.hTT0gZRaXDRlN7RI2BnyPF/JT/1uecq',
     '$2a$10$g/FwxvR3fqK/ZtxpwmbSwunCksgy7eASkwkR4vN2pdM58aGUAPtpq', 'CASHIER', TRUE);

    -- Everest Care Supplier
    INSERT INTO suppliers (tenant_id, name, contact_person, phone, tax_id, address, active)
    VALUES (t_everest, 'Himalayan MedWholesale', 'Bikash Adhikari', '+977 9856001122', 'PAN-772190441', 'Prithvi Chowk, Pokhara', TRUE)
    RETURNING id INTO v_sup_id;

    -- Everest Care Catalog Items (scoped SKU/barcode independent of Tenant #1)
    INSERT INTO catalog_items (
        tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
        dosage_form, unit_type, units_per_pack, hsn_or_category_code,
        tax_rate_percent, drug_schedule, reorder_level_base_units, active
    ) VALUES (
        t_everest, 'EC-TAB-001', '8902001000018', 'Niko 500', 'Paracetamol 500 mg', 'Deurali-Janta',
        'TABLET', 'STRIP', 10, 'HSN-3004', 0.00, 'GENERAL', 30, TRUE
    ) RETURNING id INTO v_med1_id;

    INSERT INTO catalog_items (
        tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
        dosage_form, unit_type, units_per_pack, hsn_or_category_code,
        tax_rate_percent, drug_schedule, reorder_level_base_units, active
    ) VALUES (
        t_everest, 'EC-SRG-002', '8902001000025', 'Sterile Gauze Roll', 'Absorbent Cotton Gauze 10cm x 5m', 'Everest Surgicals',
        'SURGICAL', 'PIECE', 1, 'HSN-3005', 13.00, 'GENERAL', 15, TRUE
    ) RETURNING id INTO v_med2_id;

    INSERT INTO catalog_items (
        tenant_id, sku, barcode, brand_name, generic_salt, manufacturer,
        dosage_form, unit_type, units_per_pack, hsn_or_category_code,
        tax_rate_percent, drug_schedule, reorder_level_base_units, active
    ) VALUES (
        t_everest, 'EC-CTR-003', '8902001000032', 'Lorazep-1', 'Lorazepam 1 mg', 'Quest Pharmaceuticals',
        'TABLET', 'STRIP', 10, 'HSN-3004', 0.00, 'CONTROLLED_PSYCHOTROPIC', 20, TRUE
    ) RETURNING id INTO v_med3_id;

    -- Everest Care Batches
    INSERT INTO stock_batches (
        tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
        base_units_available, initial_base_units, units_per_pack_snapshot, version
    ) VALUES (
        t_everest, v_med1_id, 'NK26A10', CURRENT_DATE + INTERVAL '220 days', 25.00, 18.00, 120, 120, 10, 0
    ) RETURNING id INTO v_batch1;

    INSERT INTO stock_batches (
        tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
        base_units_available, initial_base_units, units_per_pack_snapshot, version
    ) VALUES (
        t_everest, v_med2_id, 'GZ26M02', CURRENT_DATE + INTERVAL '540 days', 80.00, 52.00, 40, 40, 1, 0
    ) RETURNING id INTO v_batch2;

    INSERT INTO stock_batches (
        tenant_id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
        base_units_available, initial_base_units, units_per_pack_snapshot, version
    ) VALUES (
        t_everest, v_med3_id, 'LZ26P07', CURRENT_DATE + INTERVAL '260 days', 55.00, 39.00, 90, 100, 10, 0
    ) RETURNING id INTO v_batch3;

    -- Everest Care Purchase Invoice
    INSERT INTO purchase_invoices (
        tenant_id, supplier_id, invoice_number, invoice_date, terminal_code,
        entered_by_username, notes, subtotal, tax_amount, total_amount
    ) VALUES (
        t_everest, v_sup_id, 'HMW-2026-101', CURRENT_DATE - INTERVAL '2 days', 'Data-Entry-1',
        'everest_admin', 'Initial Everest stock', 424.00, 6.76, 430.76
    ) RETURNING id INTO v_po_id;

    INSERT INTO purchase_items (
        tenant_id, purchase_invoice_id, item_id, batch_id, batch_number, expiry_date,
        packs_quantity, free_packs_quantity, units_per_pack, base_units_added,
        purchase_rate_per_pack, mrp_per_pack, tax_rate_percent, line_total
    ) VALUES (
        t_everest, v_po_id, v_med3_id, v_batch3, 'LZ26P07', CURRENT_DATE + INTERVAL '260 days',
        10, 0, 10, 100, 39.00, 55.00, 0.00, 390.00
    );

    -- Everest Care Sample Finalized Bill (INV-2026-27-000001 scoped to everest-care!) + Controlled Entry
    INSERT INTO tenant_invoice_sequences (tenant_id, last_val) VALUES (t_everest, 1);

    INSERT INTO sales_bills (
        tenant_id, invoice_number, status, terminal_code, cashier_username, customer_name, customer_phone,
        subtotal_amount, line_discount_total, bill_discount_percent, bill_discount_amount,
        taxable_amount, tax_amount, grand_total, paid_amount, change_amount,
        notes, held_controlled_metadata, finalized_at
    ) VALUES (
        t_everest, 'INV-2026-27-000001', 'FINALIZED', 'Counter-1', 'everest_admin', 'Suman Sharma', '+977-9841009988',
        55.00, 0.00, 0.00, 0.00,
        55.00, 0.00, 55.00, 100.00, 45.00,
        'Everest Rx controlled sample',
        '{"patientName":"Suman Sharma","patientAge":46,"patientGender":"Male","patientPhone":"+977-9841009988","patientAddress":"Lakeside Ward 6, Pokhara","prescriberName":"Dr. Prakash Poudel","prescriberRegNo":"NMC-14820"}'::jsonb,
        NOW() - INTERVAL '3 hours'
    ) RETURNING id INTO v_bill_id;

    INSERT INTO sales_bill_items (
        tenant_id, bill_id, item_id, batch_id, item_brand_name, item_generic_salt,
        dosage_form, unit_type, drug_schedule, batch_number, expiry_date,
        sell_unit_mode, quantity, units_per_pack, base_units_deducted, unit_mrp_per_pack,
        line_gross_amount, discount_percent, discount_amount, taxable_amount, tax_rate_percent, tax_amount, line_total
    ) VALUES (
        t_everest, v_bill_id, v_med3_id, v_batch3, 'Lorazep-1', 'Lorazepam 1 mg',
        'TABLET', 'STRIP', 'CONTROLLED_PSYCHOTROPIC', 'LZ26P07', CURRENT_DATE + INTERVAL '260 days',
        'PACK', 1, 10, 10, 55.00,
        55.00, 0.00, 0.00, 55.00, 0.00, 0.00, 55.00
    );

    INSERT INTO bill_payments (tenant_id, bill_id, payment_mode, amount, reference_no)
    VALUES (t_everest, v_bill_id, 'CASH', 100.00, '');

    INSERT INTO controlled_drug_entries (
        tenant_id, bill_id, invoice_number, item_id, brand_name, generic_salt, drug_schedule,
        batch_number, expiry_date, quantity_dispensed_base_units, units_display,
        patient_name, patient_age, patient_gender, patient_phone, patient_address,
        prescriber_name, prescriber_reg_no, dispensed_by, terminal_code, status
    ) VALUES (
        t_everest, v_bill_id, 'INV-2026-27-000001', v_med3_id, 'Lorazep-1', 'Lorazepam 1 mg', 'CONTROLLED_PSYCHOTROPIC',
        'LZ26P07', CURRENT_DATE + INTERVAL '260 days', 10, '1 Strip',
        'Suman Sharma', 46, 'Male', '+977-9841009988', 'Lakeside Ward 6, Pokhara',
        'Dr. Prakash Poudel', 'NMC-14820', 'everest_admin', 'Counter-1', 'DISPENSED'
    );

    INSERT INTO audit_logs (
        tenant_id, action_type, entity_type, entity_id, actor_username, terminal_code, summary, after_state
    ) VALUES (
        t_everest, 'BILL_FINALIZED', 'SalesBill', v_bill_id::text, 'everest_admin', 'Counter-1',
        'Finalized invoice INV-2026-27-000001 (1 controlled item, grand total 55.00)',
        '{"invoiceNumber":"INV-2026-27-000001","grandTotal":55.00}'::jsonb
    );
END $$;
