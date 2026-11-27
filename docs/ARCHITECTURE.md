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
- `backup.port`: `CloudBackupPort`
- `backup.adapter`: `LocalSnapshotBackupAdapter`, `S3BackupAdapter`
- `common`: `event` (`AuditLogEvent`), `exception` (`GlobalExceptionHandler`), `security` (`AuthenticatedUser`, `SecurityUtils`), `web` (`HealthController`)

### Cross-Module Boundary Rules
- **No cross-module repository injection**: For example, `billing.service.BillingServiceImpl` interacts strictly with `CatalogService`, `InventoryService`, `ComplianceService`, and `TenantService` interfaces—never `StockBatchRepository` or `MedicineItemRepository`.
- **Transactional Audit Events**: Critical mutations (`BILL_FINALIZED`, `BILL_VOIDED`, `STOCK_ADJUSTED`, `PURCHASE_ADDED`, `SETTINGS_UPDATED`) publish `AuditLogEvent` via `ApplicationEventPublisher`, handled synchronously inside the caller's transaction by `ComplianceServiceImpl.onAuditLogEvent` so audit trails never diverge from business state.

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

### Controlled Drug Gate & Void Restoration
- When any line item is `CONTROLLED_PSYCHOTROPIC` or `CONTROLLED_NARCOTIC`, `ComplianceService.validateControlledDetailsIfRequired` requires full patient and prescriber metadata before stock deduction.
- Voiding a `FINALIZED` bill (`ADMIN` or `PHARMACIST` only) requires a `voidReason`, restores `base_units_deducted` to each original `stock_batches` record, marks linked `controlled_drug_entries` as `VOIDED`, and logs full `before_state` / `after_state` JSONB snapshots.

---

## 3. Backup Architecture

`CloudBackupPort` decouples snapshot persistence from storage transport:
- `LocalSnapshotBackupAdapter` (default when `pharmaflow.backup.provider=local`): runs `pg_dump --format=plain --no-owner --no-acl` against the active PostgreSQL database into `./backups/` (with automatic JDBC logical JSON fallback if `pg_dump` is absent), computes a 64-character SHA-256 digest, and persists metadata in `backup_history`.
- `S3BackupAdapter` (`pharmaflow.backup.provider=s3`): ready for Phase 2 AWS S3 bucket credentials (`PHARMAFLOW_S3_BUCKET`, `PHARMAFLOW_S3_REGION`, `PHARMAFLOW_S3_PREFIX`).
