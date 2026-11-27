-- PharmaFlow Phase 1 Realistic Seed Data (Region-Neutral)

-- 1. White-label store settings
INSERT INTO store_settings (
    id, store_name, legal_name, tagline, logo_url, license_number,
    tax_registration_no, address, phone, email, receipt_footer,
    receipt_paper_size, calendar_mode, fiscal_year_code, currency_symbol
) VALUES (
    1,
    'PharmaFlow Retail Pharmacy',
    'PharmaFlow Clinical Dispensary LLC',
    'Precision Clinical Dispensing & Inventory Care',
    '/logo.svg',
    'PH-REG-2026-8841',
    'TAX-304918273',
    '420 Meridian Medical Plaza, Suite 104',
    '+1 (555) 234-8910',
    'care@pharmaflow.local',
    'Verify batch and expiry before administration. Keep medicines out of reach of children. Thank you for choosing PharmaFlow.',
    '80MM',
    'AD_ONLY',
    '2026-27',
    '$'
);

-- 2. Demo RBAC users (admin/admin123 PIN 1111, pharmacist/pharma123 PIN 2222, cashier/cash123 PIN 3333)
INSERT INTO users (id, username, full_name, password_hash, pin_hash, role, active) VALUES
(1, 'admin',      'Dr. Elena Vance (Admin)',       '$2a$10$rT2qlvOQI1TxDavNO0imWOwgGWDKYn3Y7/Wese6W9nF6GFIMCu2Ke', '$2a$10$YKDTZM8lopFUM0jbUI/a2uXtMjrham8bvaXEDFTPz6sFGZFZ0BxY2', 'ADMIN',      TRUE),
(2, 'pharmacist', 'Marcus Chen, RPh (Pharmacist)', '$2a$10$usGcvuN8U8eUlVvLo0QNluVy6X5nVXPCSOevCuu4JymFtr55BYyGG', '$2a$10$YTUsl15YN.K6Zw.k84DKBeiKpt13GX83s6v4VZVju4Gkl5z/WECL6', 'PHARMACIST', TRUE),
(3, 'cashier',    'Sora Patel (POS Cashier)',      '$2a$10$bW//N/YZPKAVjwWNXABvz.hTT0gZRaXDRlN7RI2BnyPF/JT/1uecq', '$2a$10$Ze9P9yQSl1mMsLAMvd68a.anQARBZ8O4m2yXXrFeACOPt5FnSaUzi', 'CASHIER',    TRUE);

-- 3. Multi-counter terminal registry
INSERT INTO terminals (id, code, name, terminal_type, active) VALUES
(1, 'Counter-1',    'Front POS Counter 1',     'POS_COUNTER', TRUE),
(2, 'Counter-2',    'Express POS Counter 2',   'POS_COUNTER', TRUE),
(3, 'Data-Entry-1', 'Backoffice Stock Desk 1', 'DATA_ENTRY',  TRUE);

-- 4. Suppliers
INSERT INTO suppliers (id, name, contact_person, phone, tax_id, address, active) VALUES
(1, 'Apex MedSupply Distributors',  'Rohan Verma',    '+1 (555) 301-4400', 'SUP-TAX-90122', '18 Logistics Park East',     TRUE),
(2, 'Vanguard Pharma Wholesale',    'Claire Bennett', '+1 (555) 302-7780', 'SUP-TAX-44510', '940 Harbor Medical Way',     TRUE),
(3, 'NovaCare Surgical & OTC',      'David Kim',      '+1 (555) 303-1125', 'SUP-TAX-77821', '77 Commerce Blvd, Unit 4',   TRUE),
(4, 'Helix Clinical Therapeutics',  'Nadia Al-Mansoor','+1 (555) 304-9902','SUP-TAX-66204', '310 BioTech Crescent',       TRUE);

-- 5. 25 Realistic Pharmacy Catalog Items (Tax-exempt 0% vs Taxable 13%, General + 3 Controlled)
INSERT INTO catalog_items (
    id, sku, barcode, brand_name, generic_salt, manufacturer,
    dosage_form, unit_type, units_per_pack, hsn_or_category_code,
    tax_rate_percent, drug_schedule, reorder_level_base_units, active
) VALUES
(1,  'PF-TAB-001', '8901001000011', 'Dolo 650',              'Paracetamol 650 mg',                          'Micro Labs',       'TABLET',    'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 60, TRUE),
(2,  'PF-TAB-002', '8901001000028', 'Augmentin 625 Duo',     'Amoxicillin 500 mg + Clavulanic Acid 125 mg', 'GSK Pharma',       'TABLET',    'STRIP',  10, 'HSN-3004', 0.00,  'GENERAL',                 40, TRUE),
(3,  'PF-TAB-003', '8901001000035', 'Azithral 500',          'Azithromycin 500 mg',                         'Alembic Pharma',   'TABLET',    'STRIP',   5, 'HSN-3004', 0.00,  'GENERAL',                 25, TRUE),
(4,  'PF-CAP-004', '8901001000042', 'Pantop-D SR',           'Pantoprazole 40 mg + Domperidone 30 mg SR',   'Aristo Pharma',    'CAPSULE',   'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 45, TRUE),
(5,  'PF-TAB-005', '8901001000059', 'Glycomet 500 SR',       'Metformin HCl 500 mg Sustained Release',      'USV Clinical',     'TABLET',    'STRIP',  20, 'HSN-3004', 0.00,  'GENERAL',                 80, TRUE),
(6,  'PF-TAB-006', '8901001000066', 'Telma 40',              'Telmisartan 40 mg',                           'Glenmark',         'TABLET',    'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 45, TRUE),
(7,  'PF-TAB-007', '8901001000073', 'Atorva 20',             'Atorvastatin 20 mg',                          'Zydus Lifesciences','TABLET',   'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 30, TRUE),
(8,  'PF-TAB-008', '8901001000080', 'Montair LC',            'Montelukast 10 mg + Levocetirizine 5 mg',     'Cipla Ltd',        'TABLET',    'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 30, TRUE),
(9,  'PF-TAB-009', '8901001000097', 'Cetrizine 10',          'Cetirizine Hydrochloride 10 mg',              'Dr. Reddys',       'TABLET',    'STRIP',  10, 'HSN-3004', 0.00,  'GENERAL',                 40, TRUE),
(10, 'PF-CAP-010', '8901001000103', 'Mox 500',               'Amoxicillin Trihydrate 500 mg',               'Sun Pharma',       'CAPSULE',   'STRIP',  15, 'HSN-3004', 0.00,  'GENERAL',                 30, TRUE),
(11, 'PF-CAP-011', '8901001000110', 'Omez 20',               'Omeprazole 20 mg',                            'Dr. Reddys',       'CAPSULE',   'STRIP',  20, 'HSN-3004', 0.00,  'GENERAL',                 40, TRUE),
(12, 'PF-CAP-012', '8901001000127', 'Becosules Z',           'Vitamin B-Complex + Vitamin C + Zinc',        'Pfizer Clinical',  'CAPSULE',   'STRIP',  20, 'HSN-3004', 0.00,  'GENERAL',                 40, TRUE),
(13, 'PF-SYR-013', '8901001000134', 'Ascoril LS Syrup 100ml','Levosalbutamol + Ambroxol + Guaiphenesin',    'Glenmark',         'SYRUP',     'BOTTLE',  1, 'HSN-3004', 0.00,  'GENERAL',                 10, TRUE),
(14, 'PF-SYR-014', '8901001000141', 'Benadryl Cough 150ml',  'Diphenhydramine + Ammonium Chloride',         'Johnson & Co',     'SYRUP',     'BOTTLE',  1, 'HSN-3004', 0.00,  'GENERAL',                 12, TRUE),
(15, 'PF-SYR-015', '8901001000158', 'Digene Antacid 200ml',  'Magnesium Hydroxide + Simethicone',           'Abbott Clinical',  'SYRUP',     'BOTTLE',  1, 'HSN-3004', 0.00,  'GENERAL',                  8, TRUE),
(16, 'PF-INJ-016', '8901001000165', 'Monocef 1g IV',         'Ceftriaxone Sodium 1 g Sterile Powder',       'Aristo Pharma',    'INJECTION', 'PIECE',   1, 'HSN-3004', 0.00,  'GENERAL',                 15, TRUE),
(17, 'PF-INJ-017', '8901001000172', 'Pan-IV 40mg',           'Pantoprazole Sodium 40 mg Lyophilized',       'Alkem Labs',       'INJECTION', 'PIECE',   1, 'HSN-3004', 0.00,  'GENERAL',                 12, TRUE),
(18, 'PF-INJ-018', '8901001000189', 'Human Mixtard 30/70',   'Biphasic Isophane Insulin 40 IU/ml Vial',     'Novo Nordisk',     'INJECTION', 'PIECE',   1, 'HSN-3004', 0.00,  'GENERAL',                  6, TRUE),
(19, 'PF-SRG-019', '8901001000196', 'Nitrile Exam Gloves M', 'Powder-Free Nitrile Examination Gloves (100s)','NovaCare Med',     'SURGICAL',  'BOX',     1, 'HSN-4015', 13.00, 'GENERAL',                  8, TRUE),
(20, 'PF-SRG-020', '8901001000202', 'Sterile Syringe 5ml',   '3-Part Luer Lock Syringe w/ 23G Needle',      'Dispovan Care',    'SURGICAL',  'PIECE',   1, 'HSN-9018', 13.00, 'GENERAL',                 40, TRUE),
(21, 'PF-SRG-021', '8901001000219', 'Micropore Tape 1-inch', 'Hypoallergenic Surgical Paper Tape 9.1m',     '3M Health',        'SURGICAL',  'PIECE',   1, 'HSN-3005', 13.00, 'GENERAL',                 15, TRUE),
(22, 'PF-OTC-022', '8901001000226', 'Cetaphil Gentle 250ml', 'Mild Soap-Free Lipid Skin Cleanser',          'Galderma',         'OTC',       'BOTTLE',  1, 'HSN-3304', 13.00, 'GENERAL',                  6, TRUE),
(23, 'PF-CTR-023', '8901001000233', 'Alpramed 0.5',          'Alprazolam 0.5 mg',                           'Helix Clinical',   'TABLET',    'STRIP',  10, 'HSN-3004', 0.00,  'CONTROLLED_PSYCHOTROPIC', 20, TRUE),
(24, 'PF-CTR-024', '8901001000240', 'Clonazep 0.5',          'Clonazepam 0.5 mg',                           'Helix Clinical',   'TABLET',    'STRIP',  10, 'HSN-3004', 0.00,  'CONTROLLED_PSYCHOTROPIC', 20, TRUE),
(25, 'PF-CTR-025', '8901001000257', 'Tramadex 50',           'Tramadol Hydrochloride 50 mg',                'Helix Clinical',   'CAPSULE',   'STRIP',  10, 'HSN-3004', 0.00,  'CONTROLLED_NARCOTIC',     20, TRUE);

-- 6. Batch-Level Inventory (Multi-batch FEFO, Near-Expiry <30d, Expired blocked batches, and Low Stock)
INSERT INTO stock_batches (
    id, item_id, batch_number, expiry_date, mrp_per_pack, purchase_rate_per_pack,
    base_units_available, initial_base_units, units_per_pack_snapshot, version
) VALUES
-- Dolo 650 (Item 1, 15 tabs/strip): 1 near-expiry batch + 1 fresh batch (FEFO picks near-expiry first!)
(1,  1,  'DL26A09', CURRENT_DATE + INTERVAL '18 days',  34.50, 26.00, 36,  150, 15, 0),
(2,  1,  'DL26B41', CURRENT_DATE + INTERVAL '420 days', 36.00, 27.20, 180, 300, 15, 0),
-- Augmentin 625 Duo (Item 2, 10 tabs/strip): 1 expired batch (blocked!) + 2 valid batches for FEFO
(3,  2,  'AG24X01', CURRENT_DATE - INTERVAL '14 days', 195.00, 152.00, 20, 100, 10, 0),
(4,  2,  'AG26C12', CURRENT_DATE + INTERVAL '95 days', 210.00, 165.00, 45, 100, 10, 0),
(5,  2,  'AG27A04', CURRENT_DATE + INTERVAL '380 days',215.00, 168.00, 120, 150, 10, 0),
-- Azithral 500 (Item 3, 5 tabs/strip): 2 valid batches
(6,  3,  'AZ26M11', CURRENT_DATE + INTERVAL '24 days', 118.00, 90.00, 15, 50, 5, 0),
(7,  3,  'AZ27D08', CURRENT_DATE + INTERVAL '310 days',122.00, 92.50, 75, 100, 5, 0),
-- Pantop-D SR (Item 4, 15 caps/strip): 2 valid batches
(8,  4,  'PT26H19', CURRENT_DATE + INTERVAL '145 days',165.00, 122.00, 90, 150, 15, 0),
(9,  4,  'PT27B02', CURRENT_DATE + INTERVAL '450 days',168.00, 125.00, 150, 150, 15, 0),
-- Glycomet 500 SR (Item 5, 20 tabs/strip): Low stock alert (30 <= reorder 80)
(10, 5,  'GL26K05', CURRENT_DATE + INTERVAL '210 days', 48.00, 36.00, 30, 200, 20, 0),
-- Telma 40 (Item 6, 15 tabs/strip)
(11, 6,  'TL26E22', CURRENT_DATE + INTERVAL '260 days',185.00, 140.00, 105, 150, 15, 0),
-- Atorva 20 (Item 7, 15 tabs/strip)
(12, 7,  'AT26J14', CURRENT_DATE + INTERVAL '305 days',142.00, 108.00, 90, 150, 15, 0),
-- Montair LC (Item 8, 15 tabs/strip)
(13, 8,  'ML26P03', CURRENT_DATE + INTERVAL '190 days',198.00, 150.00, 75, 150, 15, 0),
-- Cetrizine 10 (Item 9, 10 tabs/strip)
(14, 9,  'CZ26N08', CURRENT_DATE + INTERVAL '390 days', 22.00, 15.00, 120, 200, 10, 0),
-- Mox 500 (Item 10, 15 caps/strip): Low stock (15 <= reorder 30)
(15, 10, 'MX26Q11', CURRENT_DATE + INTERVAL '160 days',112.00, 84.00, 15, 150, 15, 0),
-- Omez 20 (Item 11, 20 caps/strip)
(16, 11, 'OM26R07', CURRENT_DATE + INTERVAL '275 days', 56.00, 40.00, 140, 200, 20, 0),
-- Becosules Z (Item 12, 20 caps/strip)
(17, 12, 'BZ26S19', CURRENT_DATE + INTERVAL '340 days', 52.00, 39.00, 160, 200, 20, 0),
-- Ascoril LS Syrup (Item 13, 1 bottle/pack): 1 expired + 1 valid
(18, 13, 'AS24Z03', CURRENT_DATE - INTERVAL '32 days', 110.00, 82.00, 4, 24, 1, 0),
(19, 13, 'AS26T15', CURRENT_DATE + INTERVAL '230 days',118.00, 88.00, 18, 24, 1, 0),
-- Benadryl Cough (Item 14, 1 bottle/pack): Near expiry batch + normal batch
(20, 14, 'BN26U02', CURRENT_DATE + INTERVAL '12 days', 130.00, 96.00, 5, 20, 1, 0),
(21, 14, 'BN27A18', CURRENT_DATE + INTERVAL '290 days',134.00, 98.00, 22, 30, 1, 0),
-- Digene Antacid (Item 15, 1 bottle/pack): Low stock (4 <= reorder 8)
(22, 15, 'DG26V09', CURRENT_DATE + INTERVAL '175 days',145.00, 108.00, 4, 20, 1, 0),
-- Monocef 1g IV (Item 16, 1 piece/pack)
(23, 16, 'MC26W14', CURRENT_DATE + INTERVAL '280 days', 68.00, 49.00, 35, 50, 1, 0),
-- Pan-IV 40mg (Item 17, 1 piece/pack)
(24, 17, 'PI26X06', CURRENT_DATE + INTERVAL '330 days', 54.00, 38.00, 28, 40, 1, 0),
-- Human Mixtard (Item 18, 1 piece/pack)
(25, 18, 'HM26Y12', CURRENT_DATE + INTERVAL '140 days',240.00, 185.00, 12, 20, 1, 0),
-- Nitrile Exam Gloves M (Item 19, Box, 13% tax)
(26, 19, 'NV26G10', CURRENT_DATE + INTERVAL '720 days', 18.50, 12.00, 24, 30, 1, 0),
-- Sterile Syringe 5ml (Item 20, Piece, 13% tax)
(27, 20, 'SY26D25', CURRENT_DATE + INTERVAL '850 days',  1.20,  0.65, 180, 300, 1, 0),
-- Micropore Tape 1-inch (Item 21, Piece, 13% tax)
(28, 21, 'MP26E11', CURRENT_DATE + INTERVAL '640 days',  4.50,  2.80, 42, 60, 1, 0),
-- Cetaphil Gentle 250ml (Item 22, Bottle, 13% tax)
(29, 22, 'CT26C07', CURRENT_DATE + INTERVAL '410 days', 16.00, 11.20, 14, 20, 1, 0),
-- Alpramed 0.5 (Item 23, Controlled Psychotropic, 10 tabs/strip)
(30, 23, 'AL26C01', CURRENT_DATE + INTERVAL '240 days', 42.00, 30.00, 80, 100, 10, 0),
(31, 23, 'AL27A09', CURRENT_DATE + INTERVAL '480 days', 44.00, 31.50, 100, 100, 10, 0),
-- Clonazep 0.5 (Item 24, Controlled Psychotropic, 10 tabs/strip)
(32, 24, 'CL26D15', CURRENT_DATE + INTERVAL '260 days', 48.00, 34.00, 70, 100, 10, 0),
-- Tramadex 50 (Item 25, Controlled Narcotic, 10 caps/strip)
(33, 25, 'TR26F21', CURRENT_DATE + INTERVAL '315 days', 65.00, 46.00, 60, 100, 10, 0);

-- 7. Sample Purchase Invoices (2)
INSERT INTO purchase_invoices (
    id, supplier_id, invoice_number, invoice_date, terminal_code,
    entered_by_username, notes, subtotal, tax_amount, total_amount, created_at
) VALUES
(1, 1, 'APX-2026-4410', CURRENT_DATE - INTERVAL '6 days', 'Data-Entry-1', 'pharmacist', 'Monthly restock essential tablets', 980.00, 0.00, 980.00, NOW() - INTERVAL '6 days'),
(2, 3, 'NVC-2026-1192', CURRENT_DATE - INTERVAL '3 days', 'Data-Entry-1', 'admin',      'Surgical consumables & OTC skin care', 569.00, 73.97, 642.97, NOW() - INTERVAL '3 days');

INSERT INTO purchase_items (
    id, purchase_invoice_id, item_id, batch_id, batch_number, expiry_date,
    packs_quantity, free_packs_quantity, units_per_pack, base_units_added,
    purchase_rate_per_pack, mrp_per_pack, tax_rate_percent, line_total
) VALUES
(1, 1, 1,  2,  'DL26B41', CURRENT_DATE + INTERVAL '420 days', 20, 0, 15, 300, 27.20, 36.00, 0.00, 544.00),
(2, 1, 11, 16, 'OM26R07', CURRENT_DATE + INTERVAL '275 days', 10, 0, 20, 200, 40.00, 56.00, 0.00, 400.00),
(3, 1, 5,  10, 'GL26K05', CURRENT_DATE + INTERVAL '210 days',  1, 0, 20,  20, 36.00, 48.00, 0.00,  36.00),
(4, 2, 19, 26, 'NV26G10', CURRENT_DATE + INTERVAL '720 days', 25, 5,  1,  30, 12.00, 18.50, 13.00, 339.00),
(5, 2, 22, 29, 'CT26C07', CURRENT_DATE + INTERVAL '410 days', 20, 0,  1,  20, 11.20, 16.00, 13.00, 253.12);

-- 8. 5 Sample Historical Finalized Bills + 1 Held Bill
INSERT INTO sales_bills (
    id, invoice_number, status, terminal_code, cashier_username, customer_name, customer_phone,
    subtotal_amount, line_discount_total, bill_discount_percent, bill_discount_amount,
    taxable_amount, tax_amount, grand_total, paid_amount, change_amount,
    hold_label, notes, held_controlled_metadata, finalized_at, created_at, updated_at
) VALUES
(1, 'INV-2026-27-000001', 'FINALIZED', 'Counter-1', 'cashier', 'Liam Harrison', '+1-555-801-1200',
 53.00, 0.00, 0.00, 0.00, 53.00, 2.41, 55.41, 60.00, 4.59,
 NULL, 'OTC + surgical gloves', NULL, NOW() - INTERVAL '4 days', NOW() - INTERVAL '4 days', NOW() - INTERVAL '4 days'),

(2, 'INV-2026-27-000002', 'FINALIZED', 'Counter-1', 'cashier', 'Maya Lin', '+1-555-801-4431',
 273.00, 0.00, 0.00, 0.00, 273.00, 0.00, 273.00, 273.00, 0.00,
 NULL, 'Split cash + digital QR', NULL, NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days'),

(3, 'INV-2026-27-000003', 'FINALIZED', 'Counter-1', 'pharmacist', 'Arthur Pendelton', '+1-555-802-9914',
 42.00, 0.00, 0.00, 0.00, 42.00, 0.00, 42.00, 50.00, 8.00,
 NULL, 'Schedule H1 Rx #44912 verified',
 '{"patientName":"Arthur Pendelton","patientAge":58,"patientGender":"Male","patientPhone":"+1-555-802-9914","patientAddress":"88 Cedar Grove Ave, Apt 4B","prescriberName":"Dr. Kavita Rao","prescriberRegNo":"MED-REG-78214"}'::jsonb,
 NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),

(4, 'INV-2026-27-000004', 'FINALIZED', 'Counter-2', 'cashier', 'Sofia Alvarez', '+1-555-804-3112',
 295.00, 14.75, 0.00, 0.00, 280.25, 0.00, 280.25, 280.25, 0.00,
 NULL, '5% senior discount on syrup & PPI', NULL, NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day'),

(5, 'INV-2026-27-000005', 'FINALIZED', 'Counter-1', 'admin', 'Mercy Outpatient Ward', '+1-555-809-0010',
 151.00, 0.00, 5.00, 7.55, 143.45, 1.84, 145.29, 145.29, 0.00,
 NULL, 'Ward supply invoice', NULL, NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 hours'),

(6, NULL, 'HELD', 'Counter-2', 'cashier', 'Noah Vance', '+1-555-812-5590',
 164.00, 0.00, 0.00, 0.00, 164.00, 2.08, 166.08, 0.00, 0.00,
 'Noah Vance · Pending Rx Check', 'Customer stepped out for prescription verification', NULL, NULL, NOW() - INTERVAL '25 minutes', NOW() - INTERVAL '25 minutes');

INSERT INTO sales_bill_items (
    id, bill_id, item_id, batch_id, requested_batch_id, item_brand_name, item_generic_salt,
    dosage_form, unit_type, drug_schedule, batch_number, expiry_date,
    sell_unit_mode, quantity, units_per_pack, base_units_deducted, unit_mrp_per_pack,
    line_gross_amount, discount_percent, discount_amount, taxable_amount, tax_rate_percent, tax_amount, line_total
) VALUES
(1, 1, 1,  1,  NULL, 'Dolo 650', 'Paracetamol 650 mg', 'TABLET', 'STRIP', 'GENERAL', 'DL26A09', CURRENT_DATE + INTERVAL '18 days',
 'PACK', 1, 15, 15, 34.50, 34.50, 0.00, 0.00, 34.50, 0.00, 0.00, 34.50),
(2, 1, 19, 26, NULL, 'Nitrile Exam Gloves M', 'Powder-Free Nitrile Examination Gloves (100s)', 'SURGICAL', 'BOX', 'GENERAL', 'NV26G10', CURRENT_DATE + INTERVAL '720 days',
 'PACK', 1, 1, 1, 18.50, 18.50, 0.00, 0.00, 18.50, 13.00, 2.41, 20.91),

(3, 2, 2,  4,  NULL, 'Augmentin 625 Duo', 'Amoxicillin 500 mg + Clavulanic Acid 125 mg', 'TABLET', 'STRIP', 'GENERAL', 'AG26C12', CURRENT_DATE + INTERVAL '95 days',
 'PACK', 1, 10, 10, 210.00, 210.00, 0.00, 0.00, 210.00, 0.00, 0.00, 210.00),
(4, 2, 2,  4,  NULL, 'Augmentin 625 Duo', 'Amoxicillin 500 mg + Clavulanic Acid 125 mg', 'TABLET', 'STRIP', 'GENERAL', 'AG26C12', CURRENT_DATE + INTERVAL '95 days',
 'BASE_UNIT', 3, 10, 3, 210.00, 63.00, 0.00, 0.00, 63.00, 0.00, 0.00, 63.00),

(5, 3, 23, 30, NULL, 'Alpramed 0.5', 'Alprazolam 0.5 mg', 'TABLET', 'STRIP', 'CONTROLLED_PSYCHOTROPIC', 'AL26C01', CURRENT_DATE + INTERVAL '240 days',
 'PACK', 1, 10, 10, 42.00, 42.00, 0.00, 0.00, 42.00, 0.00, 0.00, 42.00),

(6, 4, 14, 20, NULL, 'Benadryl Cough 150ml', 'Diphenhydramine + Ammonium Chloride', 'SYRUP', 'BOTTLE', 'GENERAL', 'BN26U02', CURRENT_DATE + INTERVAL '12 days',
 'PACK', 1, 1, 1, 130.00, 130.00, 5.00, 6.50, 123.50, 0.00, 0.00, 123.50),
(7, 4, 4,  8,  NULL, 'Pantop-D SR', 'Pantoprazole 40 mg + Domperidone 30 mg SR', 'CAPSULE', 'STRIP', 'GENERAL', 'PT26H19', CURRENT_DATE + INTERVAL '145 days',
 'PACK', 1, 15, 15, 165.00, 165.00, 5.00, 8.25, 156.75, 0.00, 0.00, 156.75),

(8, 5, 16, 23, NULL, 'Monocef 1g IV', 'Ceftriaxone Sodium 1 g Sterile Powder', 'INJECTION', 'PIECE', 'GENERAL', 'MC26W14', CURRENT_DATE + INTERVAL '280 days',
 'PACK', 2, 1, 2, 68.00, 136.00, 0.00, 0.00, 129.20, 0.00, 0.00, 129.20),
(9, 5, 20, 27, NULL, 'Sterile Syringe 5ml', '3-Part Luer Lock Syringe w/ 23G Needle', 'SURGICAL', 'PIECE', 'GENERAL', 'SY26D25', CURRENT_DATE + INTERVAL '850 days',
 'PACK', 10, 1, 10, 1.20, 12.00, 0.00, 0.00, 11.40, 13.00, 1.48, 12.88),
(10,5, 21, 28, NULL, 'Micropore Tape 1-inch', 'Hypoallergenic Surgical Paper Tape 9.1m', 'SURGICAL', 'PIECE', 'GENERAL', 'MP26E11', CURRENT_DATE + INTERVAL '640 days',
 'PACK', 1, 1, 1, 3.00, 3.00, 0.00, 0.00, 2.85, 13.00, 0.36, 3.21),

-- Held bill lines (no stock deducted yet)
(11, 6, 15, 22, NULL, 'Digene Antacid 200ml', 'Magnesium Hydroxide + Simethicone', 'SYRUP', 'BOTTLE', 'GENERAL', 'DG26V09', CURRENT_DATE + INTERVAL '175 days',
 'PACK', 1, 1, 0, 145.00, 145.00, 0.00, 0.00, 145.00, 0.00, 0.00, 145.00),
(12, 6, 22, 29, NULL, 'Cetaphil Gentle 250ml', 'Mild Soap-Free Lipid Skin Cleanser', 'OTC', 'BOTTLE', 'GENERAL', 'CT26C07', CURRENT_DATE + INTERVAL '410 days',
 'PACK', 1, 1, 0, 16.00, 16.00, 0.00, 0.00, 16.00, 13.00, 2.08, 18.08);

INSERT INTO bill_payments (id, bill_id, payment_mode, amount, reference_no) VALUES
(1, 1, 'CASH',           60.00, ''),
(2, 2, 'CASH',          173.00, ''),
(3, 2, 'QR_DIGITAL',    100.00, 'QR-994021'),
(4, 3, 'CASH',           50.00, ''),
(5, 4, 'CARD',          280.25, 'POS-441809'),
(6, 5, 'CREDIT_ACCOUNT',145.29, 'WARD-ACCT-02');

-- 9. Controlled Drug Register entry for Bill 3
INSERT INTO controlled_drug_entries (
    id, bill_id, invoice_number, item_id, brand_name, generic_salt, drug_schedule,
    batch_number, expiry_date, quantity_dispensed_base_units, units_display,
    patient_name, patient_age, patient_gender, patient_phone, patient_address,
    prescriber_name, prescriber_reg_no, dispensed_by, terminal_code, status, dispensed_at
) VALUES (
    1, 3, 'INV-2026-27-000003', 23, 'Alpramed 0.5', 'Alprazolam 0.5 mg', 'CONTROLLED_PSYCHOTROPIC',
    'AL26C01', CURRENT_DATE + INTERVAL '240 days', 10, '1 Strip',
    'Arthur Pendelton', 58, 'Male', '+1-555-802-9914', '88 Cedar Grove Ave, Apt 4B',
    'Dr. Kavita Rao', 'MED-REG-78214', 'pharmacist', 'Counter-1', 'DISPENSED', NOW() - INTERVAL '2 days'
);

-- 10. Seed Audit Logs
INSERT INTO audit_logs (
    id, action_type, entity_type, entity_id, actor_username, terminal_code, summary, before_state, after_state, created_at
) VALUES
(1, 'PURCHASE_ADDED', 'PurchaseInvoice', '1', 'pharmacist', 'Data-Entry-1', 'Recorded purchase invoice APX-2026-4410 from Apex MedSupply Distributors (total 980.00)', NULL, '{"invoiceNumber":"APX-2026-4410","totalAmount":980.00}'::jsonb, NOW() - INTERVAL '6 days'),
(2, 'BILL_FINALIZED', 'SalesBill', '1', 'cashier', 'Counter-1', 'Finalized invoice INV-2026-27-000001 (2 items, grand total 55.41)', NULL, '{"invoiceNumber":"INV-2026-27-000001","grandTotal":55.41}'::jsonb, NOW() - INTERVAL '4 days'),
(3, 'BILL_FINALIZED', 'SalesBill', '2', 'cashier', 'Counter-1', 'Finalized invoice INV-2026-27-000002 (2 items, grand total 273.00)', NULL, '{"invoiceNumber":"INV-2026-27-000002","grandTotal":273.00}'::jsonb, NOW() - INTERVAL '3 days'),
(4, 'BILL_FINALIZED', 'SalesBill', '3', 'pharmacist', 'Counter-1', 'Finalized invoice INV-2026-27-000003 (1 controlled item, grand total 42.00)', NULL, '{"invoiceNumber":"INV-2026-27-000003","grandTotal":42.00}'::jsonb, NOW() - INTERVAL '2 days'),
(5, 'BILL_FINALIZED', 'SalesBill', '4', 'cashier', 'Counter-2', 'Finalized invoice INV-2026-27-000004 (2 items, grand total 280.25)', NULL, '{"invoiceNumber":"INV-2026-27-000004","grandTotal":280.25}'::jsonb, NOW() - INTERVAL '1 day'),
(6, 'BILL_FINALIZED', 'SalesBill', '5', 'admin', 'Counter-1', 'Finalized invoice INV-2026-27-000005 (3 items, grand total 145.29)', NULL, '{"invoiceNumber":"INV-2026-27-000005","grandTotal":145.29}'::jsonb, NOW() - INTERVAL '6 hours');

-- 11. Advance all sequences safely past seeded IDs
SELECT setval('sales_invoice_seq', 5, true);
SELECT setval(pg_get_serial_sequence('users', 'id'), (SELECT COALESCE(MAX(id), 1) FROM users), true);
SELECT setval(pg_get_serial_sequence('terminals', 'id'), (SELECT COALESCE(MAX(id), 1) FROM terminals), true);
SELECT setval(pg_get_serial_sequence('catalog_items', 'id'), (SELECT COALESCE(MAX(id), 1) FROM catalog_items), true);
SELECT setval(pg_get_serial_sequence('suppliers', 'id'), (SELECT COALESCE(MAX(id), 1) FROM suppliers), true);
SELECT setval(pg_get_serial_sequence('stock_batches', 'id'), (SELECT COALESCE(MAX(id), 1) FROM stock_batches), true);
SELECT setval(pg_get_serial_sequence('purchase_invoices', 'id'), (SELECT COALESCE(MAX(id), 1) FROM purchase_invoices), true);
SELECT setval(pg_get_serial_sequence('purchase_items', 'id'), (SELECT COALESCE(MAX(id), 1) FROM purchase_items), true);
SELECT setval(pg_get_serial_sequence('sales_bills', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sales_bills), true);
SELECT setval(pg_get_serial_sequence('sales_bill_items', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sales_bill_items), true);
SELECT setval(pg_get_serial_sequence('bill_payments', 'id'), (SELECT COALESCE(MAX(id), 1) FROM bill_payments), true);
SELECT setval(pg_get_serial_sequence('controlled_drug_entries', 'id'), (SELECT COALESCE(MAX(id), 1) FROM controlled_drug_entries), true);
SELECT setval(pg_get_serial_sequence('audit_logs', 'id'), (SELECT COALESCE(MAX(id), 1) FROM audit_logs), true);
