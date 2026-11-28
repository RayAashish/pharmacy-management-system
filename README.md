# PharmaFlow — Multi-Tenant Clinical Pharmacy SaaS

PharmaFlow is a region-neutral, multi-tenant **Pharmacy Management System** engineered with strict Hibernate tenant isolation on the backend, a Multi-Cloud AES-256-GCM Backup Engine (Local Vault + Cloudflare R2 + Backblaze B2 + AWS S3), and clean platform-adapter isolation on the frontend so the same application core scales across **Web, macOS, Windows, Linux, Android, and iOS** (via Tauri v2).

---

## Key Capabilities

- **Multi-Tenant SaaS Isolation & Self-Serve Onboarding**: Strict `tenant_id` scoping (`@TenantId` + `TenantContext` + JWT `tid`/`tslug` claims), instant self-serve pharmacy onboarding (`POST /api/v1/auth/register-pharmacy`), and a zero-trust **Platform Super Admin** control plane (`/api/v1/platform/tenants`).
- **Unlimited Custom-Named Terminals & Multi-Monitor Isolation**: Create, rename (`PUT /api/v1/terminals/{id}`), toggle active status (`PATCH /api/v1/terminals/{id}/status`), and configure per-counter paper size (`80MM`, `58MM`, `A4`); each browser window isolates its active counter (`TERMINAL_ID` + `TERMINAL_CODE`) in `sessionStorage` while historical invoices, returns, and Z-reports preserve exact counter snapshots.
- **Keyboard-First POS Billing & Generic Substitutes**: Sub-50ms instant catalog search (`/` or `F2`), barcode scan-and-add, batch selector with automatic **FEFO (First-Expired, First-Out)** allocation, instant Pack vs. Loose Base-Unit toggle with exact `BigDecimal` pro-rata pricing, **Generic Salt Substitute Finder** (`GET /api/v1/inventory/substitutes`), **1-Click Refill Last Rx**, line & bill discounts, and split/multi-mode payments (`CASH`, `QR_DIGITAL`, `CARD`, `CREDIT_ACCOUNT`).
- **Partial & Multi-Stage Sales Returns Engine**: Return packs or loose base units across multiple stages (`returned_base_units <= billed_base_units`) with cumulative `BigDecimal` pro-rata line discount + bill discount + tax reversal down to the cent, route returned stock to resellable FEFO batch stock or `quarantine_stock_logs` (`QUARANTINE_DAMAGED`, `QUARANTINE_EXPIRED`), enforce supervisor PIN & reverse compliance logging (`RETURNED`) for controlled drugs, and print `SRN-<FY>-000001` Credit Notes.
- **Customer Khata, Supplier Debit Notes (PRN) & Drawer Z-Reports**: Enforce Khata credit limits and record repayments, settle quarantined or expired batches to suppliers (`PRN-<FY>-000001`), and manage counter cash drawer shifts (`SHF-<FY>-000001`) with live expected cash reconciliation and printable Z-Reports.
- **Hold / Park & Resume Queue**: Pause in-progress customer carts (`F4`) without deducting batch stock and resume (`F9`) from any counter terminal.
- **Controlled & Narcotic Drug Compliance**: Automatically enforces patient identification (`name`, `age`, `gender`, `phone`, `address`) and prescriber registration (`prescriberName`, `prescriberRegNo`) before completing checkout on `CONTROLLED_PSYCHOTROPIC` or `CONTROLLED_NARCOTIC` items, persisted to a searchable, CSV-exportable **Controlled Drug Register** (`DISPENSED`, `VOIDED`, `RETURNED`).
- **Parallel Wholesale Purchase Entry & Stock Control**: Data-entry terminals receive supplier invoices and increment/create stock batches concurrently while front counters bill, protected by `@Version` optimistic locking and transactional retries.
- **Multi-Cloud AES-256-GCM Encrypted Backups & Restore**: Exports tenant-isolated `.pfbackup.enc` snapshots (GZIP + AES-256-GCM + SHA-256) to `./backups/<tenant-slug>/`, asynchronously fans out via Java 25 Virtual Threads to **Cloudflare R2**, **Backblaze B2**, and **AWS S3**, supports encrypted & decrypted downloads, and transactionally restores snapshots scoped strictly to the tenant.
- **White-Label Store & Dual Calendar Receipts**: Live configurable store name, legal name, license/tax IDs, receipt footer, thermal (`80MM`, `58MM`) or `A4` invoice layouts, and optional dual `BS_AND_AD` date formatting.

---

## Repository Structure

```text
pharmacy-management-system/
├── .env.example                    # Multi-cloud S3/R2/B2 & AES-256 master key config template
├── pom.xml                         # Root aggregator Maven POM
├── README.md
├── docs/
│   ├── ARCHITECTURE.md             # Modular monolith, @TenantId isolation & domain invariants
│   ├── MULTI_CLOUD_BACKUP.md       # Local AES-256 vault + Cloudflare R2, Backblaze B2 & AWS S3 setup
│   ├── MULTI_PLATFORM.md           # Web, macOS, Windows, Linux, Android & iOS separation
│   └── API_REFERENCE.md            # Complete REST API, onboarding & RBAC reference
└── pharmaflow-pms/
    ├── backend/                    # Java 25 + Spring Boot 4.1.3 modular monolith
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/raysi/pharmaflow/
    │       │   ├── common/         # Events, exceptions, TenantContext, HibernateTenantIdentifierResolver
    │       │   ├── tenant/         # Tenants, custom terminals, tenant settings, RBAC (incl. SUPER_ADMIN), onboarding, JWT
    │       │   ├── catalog/        # Tenant-scoped medicines, generic salt matching, dosage forms, drug schedules, tax rates
    │       │   ├── customer/       # Khata customers, credit limits, chronic notes & credit repayments
    │       │   ├── inventory/      # Batch stock, FEFO engine, generic substitutes, quarantine logs, suppliers, purchases & PRN debit notes
    │       │   ├── billing/        # POS checkout, partial/multi-stage sales returns (SRN), held bills, voiding, shifts & Z-reports
    │       │   ├── compliance/     # Controlled Drug Register (DISPENSED/VOIDED/RETURNED) & immutable audit log
    │       │   └── backup/         # SnapshotCryptoService, LocalSnapshotBackupAdapter, S3CompatibleCloudSyncAdapter
    │       ├── main/resources/
    │       │   └── db/migration/   # Flyway V1..V4 (core, seed, SaaS & cloud backups, terminals/returns/retail features)
    │       └── src/test/java/      # Multi-tenant isolation, concurrency, FEFO & API integration tests
    ├── frontend/                   # React 19 + TypeScript + Vite + Tailwind CSS v4
    │   ├── public/                 # logo.svg & favicon.svg
    │   └── src/
    │       ├── platform/           # Separated platform contracts & target runtimes
    │       │   ├── adapters/web/       # Browser storage, DOM print, anchor blob download
    │       │   ├── adapters/desktop/   # Separate macos, windows, linux adapter modules
    │       │   └── adapters/mobile/    # Separate android, ios adapter modules
    │       ├── components/         # POS, Purchase, Inventory, Sales & Compliance, Platform SaaS, Admin UI
    │       ├── services/           # Typed REST service facade
    │       └── utils/              # AD/BS dual calendar converter & tabular formatters
    └── backups/                    # Local encrypted snapshot output directory (gitignored except .gitkeep)
```

---

## Prerequisites

- **Java 25** (OpenJDK 25)
- **PostgreSQL 16+**
- **Node.js 22+** and **pnpm**

---

## Local Setup & Running

### 1. Bootstrap PostgreSQL Databases

Ensure PostgreSQL 16 is running (`brew services start postgresql@16`) and create both development and test databases:

```bash
createdb pharmaflow_dev
createdb pharmaflow_test
```

Update `pharmaflow-pms/backend/src/main/resources/application-dev.yml` and `pharmaflow-pms/backend/src/test/resources/application-test.yml` if your local PostgreSQL username differs. Flyway automatically applies `V1__init_schema.sql` and `V2__seed_demo_data.sql` on startup.

### 2. Start Backend (`http://localhost:8080`)

```bash
cd pharmaflow-pms/backend
JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw spring-boot:run
```

### 3. Start Frontend (`http://localhost:5173`)

```bash
cd pharmaflow-pms/frontend
pnpm install
pnpm dev
```

Vite proxies `/api/*` requests directly to `http://localhost:8080`.

### 4. Build Native Universal macOS Desktop App & DMG (Apple Silicon M1–M4+ & Intel)

```bash
cd pharmaflow-pms/frontend
pnpm build:macos
# Outputs:
# - src-tauri/target/universal-apple-darwin/release/bundle/macos/PharmaFlow.app
# - src-tauri/target/universal-apple-darwin/release/bundle/dmg/PharmaFlow_1.0.0_universal.dmg
```

Supports **Mode A (Main Server Mac)** with bundled Java 25 `jlink` JRE + auto-managed local PostgreSQL (`~/Library/Application Support/com.raysi.pharmaflow/pgdata`) and **Mode B (Secondary LAN Counter)** connecting over Wi-Fi/LAN.

### 5. Expose via Cloudflare Tunnel (Optional Remote Browser Testing)

```bash
cloudflared tunnel --url http://localhost:5173
```

---

## Demo Login Credentials

| Workspace / Scope | Role | Username / Email | Password | Quick PIN | Default Terminal |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Kenish Medico** (`kenish-medico`) | **Admin** | `admin` | `admin123` | `1111` | `Counter-1` |
| **Kenish Medico** (`kenish-medico`) | **Pharmacist** | `pharmacist` | `pharma123` | `2222` | `Data-Entry-1` |
| **Kenish Medico** (`kenish-medico`) | **Cashier** | `cashier` | `cash123` | `3333` | `Counter-2` |
| **Everest Care** (`everest-care`) | **Admin** | `everest_admin` | `admin123` | `4444` | `Counter-1` |
| **Everest Care** (`everest-care`) | **Cashier** | `everest_cashier` | `cash123` | `5555` | `Counter-1` |
| **Platform SaaS** (`pharmaflow-platform`) | **Super Admin** | `superadmin@pharmaflow.io` | `Super@123` | — | `Platform-Console` |

---

## Running Verification Tests & Builds

```bash
# Backend unit + multi-tenant isolation + concurrency + API integration tests
cd pharmaflow-pms/backend
JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw clean test

# Frontend TypeScript check + production bundle
cd ../frontend
pnpm build
```

---

## Documentation

- [System Architecture & Domain Invariants](docs/ARCHITECTURE.md)
- [Multi-Cloud S3 & Encrypted Backup Setup](docs/MULTI_CLOUD_BACKUP.md)
- [Multi-Platform Target Separation (Web, Mobile, macOS, Windows, Linux)](docs/MULTI_PLATFORM.md)
- [REST API & RBAC Reference](docs/API_REFERENCE.md)
