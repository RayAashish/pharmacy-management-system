# Backend & System Architecture

## 1. Modular Monolith Design

The backend (`com.raysi.pharmaflow`) is built with **Java 25**, **Spring Boot 4.1.3**, **Virtual Threads** (`spring.threads.virtual.enabled=true`), **Spring Data JPA / Hibernate 7**, **Flyway**, **PostgreSQL 16**, **Jackson 3**, and **JSpecify `@NullMarked`** package contracts.

Every business module is isolated into clean behavioral subpackages:

```text
<module>/
├── controller/   # REST controllers & request/response bindings
├── service/      # Public service interfaces & @Transactional implementations
├── repository/   # Spring Data JPA repositories (injected only by own module's service)
├── model/        # JPA entities, enums, converters
└── dto/          # Validation-annotated request/response Java records
```

Additional module-specific packages:
- `tenant.security`: `SecurityConfig`, `JwtAuthenticationFilter`, `JwtService`
- `backup.config`: `BackupCloudProperties`
- `backup.crypto`: `SnapshotCryptoService`
- `backup.port`: `CloudBackupPort`
- `backup.adapter`: `LocalSnapshotBackupAdapter`, `S3CompatibleCloudSyncAdapter`
- `common.security`: `AuthenticatedUser`, `SecurityUtils`, `TenantContext`, `HibernateTenantIdentifierResolver`
- `common.event`: `AuditLogEvent`
- `common.exception`: `GlobalExceptionHandler`
- `common.web`: `HealthController`

### Multi-Tenant SaaS Isolation (`V3` + `V4`)
- All pharmacy domain tables (`users`, `terminals`, `customers`, `customer_credit_payments`, `catalog_items`, `suppliers`, `stock_batches`, `purchase_invoices`, `purchase_items`, `stock_adjustments`, `quarantine_stock_logs`, `supplier_returns`, `supplier_return_items`, `sales_bills`, `sales_bill_items`, `bill_payments`, `sales_returns`, `sales_return_items`, `counter_shifts`, `controlled_drug_entries`, `audit_logs`, `backup_history`) carry a non-null `tenant_id` foreign key referencing `tenants(id)`, with composite indexes and tenant-scoped unique constraints.
- Authenticated JWTs embed `tid` (tenant UUID), `tslug`, `uid`, and `role`. `JwtAuthenticationFilter` populates `TenantContext` (alongside optional `X-Terminal-Id` and `X-Terminal-Code` counter headers) on the request thread and clears it in a `finally` block.
- Hibernate `@TenantId` + `HibernateTenantIdentifierResolver` combine with explicit `tenantId` query scoping across services and repositories so cross-tenant reads, modifications, or restores are prevented at both service and ORM layers.
- `SUPER_ADMIN` accounts authenticate on the `platform` system tenant and only access aggregate metrics on `/api/v1/platform/**` without viewing patient or prescription logs.

### Cross-Module Boundary Rules
- **No cross-module repository injection**: For example, `billing.service.BillingServiceImpl` interacts strictly with `CatalogService`, `InventoryService`, `ComplianceService`, `CustomerService`, and `TenantService` interfaces—never `StockBatchRepository` or `MedicineItemRepository`.
- **Transactional Audit Events**: Critical mutations (`BILL_FINALIZED`, `BILL_VOIDED`, `STOCK_ADJUSTED`, `PURCHASE_ADDED`, `SETTINGS_UPDATED`, `TERMINAL_UPDATED`, `SALES_RETURN`, `QUARANTINE_LOGGED`, `SUPPLIER_RETURN`, `CUSTOMER_CREDIT_REPAYMENT`, `SHIFT_OPENED`, `SHIFT_CLOSED`) publish `AuditLogEvent` via `ApplicationEventPublisher`, handled synchronously inside the caller's transaction by `ComplianceServiceImpl.onAuditLogEvent` so audit trails never diverge from business state.

---

## 2. Core Pharmacy & POS Invariants

### Base-Unit Stock Storage & Unit Conversion
- Every batch in `stock_batches` tracks `base_units_available` strictly in the **smallest sellable unit** (e.g., individual tablet, capsule, bottle, or piece).
- Selling `PACK` deducts `quantity * units_per_pack` base units at `mrp_per_pack * quantity`.
- Selling `BASE_UNIT` deducts `quantity` base units using exact `BigDecimal` pro-rata arithmetic (`mrpPerPack * quantity / unitsPerPack`, `RoundingMode.HALF_UP` at scale `2`).
- Bill-level discounts are distributed proportionally across line slices with last-line remainder reconciliation so `taxableAmount + taxAmount == grandTotal` down to the exact cent.

### FEFO Allocation Engine
- Expired batches (`expiry_date <= CURRENT_DATE`) are blocked in both automatic **FEFO** selection and manual batch overrides.
- Valid batches are ordered `ORDER BY expiry_date ASC, id ASC`.
- When a single earliest batch lacks enough base units for a requested quantity, `InventoryService.allocateForSale` splits the allocation across consecutive valid batches and creates one `sales_bill_items` slice per batch so every receipt line reflects exact batch number and expiry date.
- Batches expiring within `30` days (`expiry_date > CURRENT_DATE AND expiry_date <= CURRENT_DATE + 30 days`) are flagged as `NEAR_EXPIRY`.

### Concurrency & Optimistic Locking
- `StockBatch` carries a `@Version` column (`version`).
- `BillingServiceImpl.finalizeBill` and `InventoryServiceImpl.recordPurchase` wrap database mutations inside `TransactionTemplate` retry loops (up to 5 attempts on `ObjectOptimisticLockingFailureException`) rather than wrapping the retry inside a single outer `@Transactional` method.
- Stock allocation flushes **before** calling `nextval('sales_invoice_seq')` so optimistic-locking retries do not skip sequential invoice numbers (`INV-<FY>-000001`).

### Controlled Drug Gate, Void Restoration & Multi-Stage Returns (`V4`)
- When any line item is `CONTROLLED_PSYCHOTROPIC` or `CONTROLLED_NARCOTIC`, `ComplianceService.validateControlledDetailsIfRequired` requires full patient and prescriber metadata before stock deduction.
- Voiding a `FINALIZED` bill (`ADMIN` or `PHARMACIST` only) requires a `voidReason`, restores `base_units_deducted` to each original `stock_batches` record, marks linked `controlled_drug_entries` as `VOIDED`, reverses `CREDIT_ACCOUNT` balances, and logs full `before_state` / `after_state` JSONB snapshots. Invoices with existing partial/full sales returns cannot be voided (`CANNOT_VOID_AFTER_RETURN`).
- **Multi-Stage Partial & Loose Sales Returns**: `SalesReturnServiceImpl` enforces `SUM(returned_base_units) <= billed_base_units` cumulatively, reverses line discounts, bill discounts, and GST/VAT pro-rata with `prorate(newTotal) - prorate(prevTotal)` so cumulative stages reconcile to `0.00` discrepancy, routes returned items cleanly to shelf FEFO batch stock (`RESELLABLE_TO_BATCH`) or `quarantine_stock_logs` (`QUARANTINE_DAMAGED` / `QUARANTINE_EXPIRED`), and requires a valid Admin/Pharmacist `supervisorPin` before logging a `RETURNED` compliance row on controlled medications.
- **Counter Cash Drawer Shifts & Z-Reports**: Opening a shift creates `SHF-<FY>-000001` locked per `(tenant_id, terminal_id)` (`uq_counter_shifts_open_terminal`); closing computes `expected_cash = opening_cash_float + net_cash_sales + cash_khata_repayments - cash_refunds` and persists `cash_variance`.
- **Multi-Monitor Counter Isolation**: Frontends store active `TERMINAL_ID` and `TERMINAL_CODE` in per-window `sessionStorage` so dual-screen counters on the same host never collide, while `sales_bills`, `sales_returns`, and `counter_shifts` snapshot `terminal_display_name` to preserve historical receipts after counter renames.

---

## 3. Multi-Cloud Encrypted Backup & Restore Architecture

`CloudBackupPort` and `SnapshotCryptoService` decouple tenant snapshot generation, encryption, local archival, and S3-compatible replication:
- **Export & Encryption Pipeline**: Exports a strict tenant-scoped JSON dataset across tenant tables, compresses with GZIP, and encrypts using `AES-256-GCM` with a random 12-byte IV prepended (configured via `BACKUP_ENCRYPTION_MASTER_KEY`, with automatic local dev fallback if unset).
- `LocalSnapshotBackupAdapter`: Always writes `<tenant-slug>_<timestamp>.pfbackup.enc` locally to `./backups/<tenant-slug>/`, computes a 64-character SHA-256 checksum, and persists per-provider replication tracking in `backup_history`.
- `S3CompatibleCloudSyncAdapter`: Uses AWS SDK v2 `S3Client` (`pathStyleAccessEnabled(true)`) via Java 25 Virtual Threads to asynchronously upload encrypted snapshots to every enabled S3-compatible provider (`CLOUDFLARE_R2`, `BACKBLAZE_B2`, `AWS_S3`) at `tenants/<tenant-slug>/YYYY/MM/DD/<filename>`.
- **Decryption & Restore**: Authorized tenant admins can download either raw encrypted `.pfbackup.enc` artifacts or decrypted JSON archives, and execute transactional tenant-isolated restores (`POST /api/v1/backups/{id}/restore`). See [MULTI_CLOUD_BACKUP.md](MULTI_CLOUD_BACKUP.md) for provider setup.
