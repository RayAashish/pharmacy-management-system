-- PharmaFlow Phase 1 Schema (PostgreSQL 16)

CREATE TABLE store_settings (
    id                  BIGINT PRIMARY KEY,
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

CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(64)  NOT NULL UNIQUE,
    full_name     VARCHAR(120) NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    pin_hash      VARCHAR(200),
    role          VARCHAR(24)  NOT NULL CHECK (role IN ('ADMIN', 'PHARMACIST', 'CASHIER')),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE terminals (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(40)  NOT NULL UNIQUE,
    name          VARCHAR(100) NOT NULL,
    terminal_type VARCHAR(24)  NOT NULL CHECK (terminal_type IN ('POS_COUNTER', 'DATA_ENTRY', 'SUPERVISOR')),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    last_seen_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE catalog_items (
    id                       BIGSERIAL PRIMARY KEY,
    sku                      VARCHAR(40)    NOT NULL UNIQUE,
    barcode                  VARCHAR(64)    UNIQUE,
    brand_name               VARCHAR(160)   NOT NULL,
    generic_salt             VARCHAR(200)   NOT NULL,
    manufacturer             VARCHAR(140)   NOT NULL,
    dosage_form              VARCHAR(24)    NOT NULL CHECK (dosage_form IN ('TABLET', 'CAPSULE', 'SYRUP', 'INJECTION', 'SURGICAL', 'OTC')),
    unit_type                VARCHAR(24)    NOT NULL CHECK (unit_type IN ('STRIP', 'BOTTLE', 'BOX', 'PIECE')),
    units_per_pack           INT            NOT NULL CHECK (units_per_pack >= 1),
    hsn_or_category_code     VARCHAR(40)    NOT NULL DEFAULT '',
    tax_rate_percent         NUMERIC(5, 2)  NOT NULL DEFAULT 0.00 CHECK (tax_rate_percent >= 0),
    drug_schedule            VARCHAR(32)    NOT NULL CHECK (drug_schedule IN ('GENERAL', 'CONTROLLED_PSYCHOTROPIC', 'CONTROLLED_NARCOTIC')),
    reorder_level_base_units INT            NOT NULL DEFAULT 20 CHECK (reorder_level_base_units >= 0),
    active                   BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_catalog_brand ON catalog_items (LOWER(brand_name));
CREATE INDEX idx_catalog_generic ON catalog_items (LOWER(generic_salt));

CREATE TABLE suppliers (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(160) NOT NULL UNIQUE,
    contact_person VARCHAR(120) NOT NULL DEFAULT '',
    phone          VARCHAR(60)  NOT NULL DEFAULT '',
    tax_id         VARCHAR(80)  NOT NULL DEFAULT '',
    address        VARCHAR(250) NOT NULL DEFAULT '',
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE stock_batches (
    id                      BIGSERIAL PRIMARY KEY,
    item_id                 BIGINT         NOT NULL REFERENCES catalog_items (id),
    batch_number            VARCHAR(64)    NOT NULL,
    expiry_date             DATE           NOT NULL,
    mrp_per_pack            NUMERIC(12, 2) NOT NULL CHECK (mrp_per_pack >= 0),
    purchase_rate_per_pack  NUMERIC(12, 2) NOT NULL CHECK (purchase_rate_per_pack >= 0),
    base_units_available    BIGINT         NOT NULL CHECK (base_units_available >= 0),
    initial_base_units      BIGINT         NOT NULL CHECK (initial_base_units >= 0),
    units_per_pack_snapshot INT            NOT NULL CHECK (units_per_pack_snapshot >= 1),
    version                 BIGINT         NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_stock_batch_item_number UNIQUE (item_id, batch_number)
);

CREATE INDEX idx_stock_batches_fefo ON stock_batches (item_id, expiry_date ASC, id ASC);
CREATE INDEX idx_stock_batches_expiry ON stock_batches (expiry_date);

CREATE TABLE purchase_invoices (
    id                  BIGSERIAL PRIMARY KEY,
    supplier_id         BIGINT         NOT NULL REFERENCES suppliers (id),
    invoice_number      VARCHAR(80)    NOT NULL,
    invoice_date        DATE           NOT NULL,
    terminal_code       VARCHAR(40)    NOT NULL,
    entered_by_username VARCHAR(64)    NOT NULL,
    notes               VARCHAR(400)   NOT NULL DEFAULT '',
    subtotal            NUMERIC(12, 2) NOT NULL,
    tax_amount          NUMERIC(12, 2) NOT NULL,
    total_amount        NUMERIC(12, 2) NOT NULL,
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_supplier_invoice UNIQUE (supplier_id, invoice_number)
);

CREATE TABLE purchase_items (
    id                     BIGSERIAL PRIMARY KEY,
    purchase_invoice_id    BIGINT         NOT NULL REFERENCES purchase_invoices (id) ON DELETE CASCADE,
    item_id                BIGINT         NOT NULL REFERENCES catalog_items (id),
    batch_id               BIGINT         NOT NULL REFERENCES stock_batches (id),
    batch_number           VARCHAR(64)    NOT NULL,
    expiry_date            DATE           NOT NULL,
    packs_quantity         INT            NOT NULL CHECK (packs_quantity >= 0),
    free_packs_quantity    INT            NOT NULL DEFAULT 0 CHECK (free_packs_quantity >= 0),
    units_per_pack         INT            NOT NULL CHECK (units_per_pack >= 1),
    base_units_added       BIGINT         NOT NULL CHECK (base_units_added > 0),
    purchase_rate_per_pack NUMERIC(12, 2) NOT NULL,
    mrp_per_pack           NUMERIC(12, 2) NOT NULL,
    tax_rate_percent       NUMERIC(5, 2)  NOT NULL,
    line_total             NUMERIC(12, 2) NOT NULL
);

CREATE TABLE stock_adjustments (
    id                  BIGSERIAL PRIMARY KEY,
    batch_id            BIGINT       NOT NULL REFERENCES stock_batches (id),
    item_id             BIGINT       NOT NULL REFERENCES catalog_items (id),
    delta_base_units    BIGINT       NOT NULL,
    previous_base_units BIGINT       NOT NULL,
    new_base_units      BIGINT       NOT NULL CHECK (new_base_units >= 0),
    adjustment_type     VARCHAR(36)  NOT NULL CHECK (adjustment_type IN ('DAMAGED', 'EXPIRED_WRITE_OFF', 'STOCK_COUNT_CORRECTION', 'RETURN_TO_SUPPLIER')),
    reason              VARCHAR(400) NOT NULL,
    adjusted_by         VARCHAR(64)  NOT NULL,
    terminal_code       VARCHAR(40)  NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE SEQUENCE sales_invoice_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE sales_bills (
    id                       BIGSERIAL PRIMARY KEY,
    invoice_number           VARCHAR(48)    UNIQUE,
    status                   VARCHAR(20)    NOT NULL CHECK (status IN ('HELD', 'FINALIZED', 'VOIDED')),
    terminal_code            VARCHAR(40)    NOT NULL,
    cashier_username         VARCHAR(64)    NOT NULL,
    customer_name            VARCHAR(160)   NOT NULL DEFAULT 'Walk-in Customer',
    customer_phone           VARCHAR(40)    NOT NULL DEFAULT '',
    subtotal_amount          NUMERIC(12, 2) NOT NULL DEFAULT 0,
    line_discount_total      NUMERIC(12, 2) NOT NULL DEFAULT 0,
    bill_discount_percent    NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    bill_discount_amount     NUMERIC(12, 2) NOT NULL DEFAULT 0,
    taxable_amount           NUMERIC(12, 2) NOT NULL DEFAULT 0,
    tax_amount               NUMERIC(12, 2) NOT NULL DEFAULT 0,
    grand_total              NUMERIC(12, 2) NOT NULL DEFAULT 0,
    paid_amount              NUMERIC(12, 2) NOT NULL DEFAULT 0,
    change_amount            NUMERIC(12, 2) NOT NULL DEFAULT 0,
    hold_label               VARCHAR(120),
    notes                    VARCHAR(400)   NOT NULL DEFAULT '',
    held_controlled_metadata JSONB,
    void_reason              VARCHAR(400),
    voided_by                VARCHAR(64),
    voided_at                TIMESTAMPTZ,
    finalized_at             TIMESTAMPTZ,
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_sales_bills_status_created ON sales_bills (status, created_at DESC);

CREATE TABLE sales_bill_items (
    id                  BIGSERIAL PRIMARY KEY,
    bill_id             BIGINT         NOT NULL REFERENCES sales_bills (id) ON DELETE CASCADE,
    item_id             BIGINT         NOT NULL REFERENCES catalog_items (id),
    batch_id            BIGINT         REFERENCES stock_batches (id),
    requested_batch_id  BIGINT,
    item_brand_name     VARCHAR(160)   NOT NULL,
    item_generic_salt   VARCHAR(200)   NOT NULL,
    dosage_form         VARCHAR(24)    NOT NULL,
    unit_type           VARCHAR(24)    NOT NULL,
    drug_schedule       VARCHAR(32)    NOT NULL,
    batch_number        VARCHAR(64),
    expiry_date         DATE,
    sell_unit_mode      VARCHAR(16)    NOT NULL CHECK (sell_unit_mode IN ('PACK', 'BASE_UNIT')),
    quantity            INT            NOT NULL CHECK (quantity > 0),
    units_per_pack      INT            NOT NULL CHECK (units_per_pack >= 1),
    base_units_deducted BIGINT         NOT NULL DEFAULT 0,
    unit_mrp_per_pack   NUMERIC(12, 2) NOT NULL,
    line_gross_amount   NUMERIC(12, 2) NOT NULL,
    discount_percent    NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    discount_amount     NUMERIC(12, 2) NOT NULL DEFAULT 0,
    taxable_amount      NUMERIC(12, 2) NOT NULL DEFAULT 0,
    tax_rate_percent    NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    tax_amount          NUMERIC(12, 2) NOT NULL DEFAULT 0,
    line_total          NUMERIC(12, 2) NOT NULL DEFAULT 0
);

CREATE TABLE bill_payments (
    id           BIGSERIAL PRIMARY KEY,
    bill_id      BIGINT         NOT NULL REFERENCES sales_bills (id) ON DELETE CASCADE,
    payment_mode VARCHAR(24)    NOT NULL CHECK (payment_mode IN ('CASH', 'QR_DIGITAL', 'CARD', 'CREDIT_ACCOUNT')),
    amount       NUMERIC(12, 2) NOT NULL CHECK (amount >= 0),
    reference_no VARCHAR(80)    NOT NULL DEFAULT ''
);

CREATE TABLE controlled_drug_entries (
    id                           BIGSERIAL PRIMARY KEY,
    bill_id                      BIGINT       NOT NULL REFERENCES sales_bills (id),
    invoice_number               VARCHAR(48)  NOT NULL,
    item_id                      BIGINT       NOT NULL REFERENCES catalog_items (id),
    brand_name                   VARCHAR(160) NOT NULL,
    generic_salt                 VARCHAR(200) NOT NULL,
    drug_schedule                VARCHAR(32)  NOT NULL,
    batch_number                 VARCHAR(64)  NOT NULL,
    expiry_date                  DATE         NOT NULL,
    quantity_dispensed_base_units BIGINT      NOT NULL CHECK (quantity_dispensed_base_units > 0),
    units_display                VARCHAR(64)  NOT NULL,
    patient_name                 VARCHAR(160) NOT NULL,
    patient_age                  INT          NOT NULL CHECK (patient_age > 0),
    patient_gender               VARCHAR(24)  NOT NULL,
    patient_phone                VARCHAR(40)  NOT NULL,
    patient_address              VARCHAR(300) NOT NULL,
    prescriber_name              VARCHAR(160) NOT NULL,
    prescriber_reg_no            VARCHAR(80)  NOT NULL,
    dispensed_by                 VARCHAR(64)  NOT NULL,
    terminal_code                VARCHAR(40)  NOT NULL,
    status                       VARCHAR(20)  NOT NULL DEFAULT 'DISPENSED' CHECK (status IN ('DISPENSED', 'VOIDED')),
    dispensed_at                 TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_controlled_entries_dispensed ON controlled_drug_entries (dispensed_at DESC);

CREATE TABLE audit_logs (
    id             BIGSERIAL PRIMARY KEY,
    action_type    VARCHAR(40)  NOT NULL CHECK (action_type IN ('BILL_FINALIZED', 'BILL_VOIDED', 'STOCK_ADJUSTED', 'PURCHASE_ADDED', 'SETTINGS_UPDATED')),
    entity_type    VARCHAR(64)  NOT NULL,
    entity_id      VARCHAR(64)  NOT NULL,
    actor_username VARCHAR(64)  NOT NULL,
    terminal_code  VARCHAR(40)  NOT NULL,
    summary        VARCHAR(400) NOT NULL,
    before_state   JSONB,
    after_state    JSONB,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_created ON audit_logs (created_at DESC);
CREATE INDEX idx_audit_logs_action ON audit_logs (action_type, created_at DESC);

CREATE TABLE backup_history (
    id              BIGSERIAL PRIMARY KEY,
    filename        VARCHAR(200) NOT NULL,
    storage_path    VARCHAR(500) NOT NULL,
    adapter_type    VARCHAR(40)  NOT NULL,
    file_size_bytes BIGINT       NOT NULL,
    sha256_checksum VARCHAR(64)  NOT NULL,
    status          VARCHAR(24)  NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
    triggered_by    VARCHAR(64)  NOT NULL,
    notes           VARCHAR(300) NOT NULL DEFAULT '',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
