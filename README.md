# PharmaFlow — Multi-Tenant Clinical Pharmacy SaaS

PharmaFlow is a region-neutral, multi-tenant **Pharmacy Management System** engineered with strict Hibernate tenant isolation on the backend, a Multi-Cloud AES-256-GCM Backup Engine (Local Vault + Cloudflare R2 + Backblaze B2 + AWS S3), and clean platform-adapter isolation on the frontend so the same application core scales across **Web, macOS, Windows, Linux, Android, and iOS** (via Tauri v2).

---

## Key Capabilities

- **Multi-Tenant SaaS Isolation & Self-Serve Onboarding**: Strict `tenant_id` scoping (`@TenantId` + `TenantContext` + JWT `tid`/`tslug` claims), instant self-serve pharmacy onboarding (`POST /api/v1/auth/register-pharmacy`), and a zero-trust **Platform Super Admin** control plane (`/api/v1/platform/tenants`).
- **Keyboard-First POS Billing**: Sub-50ms instant catalog search (`/` or `F2`), barcode scan-and-add, batch selector with automatic **FEFO (First-Expired, First-Out)** allocation, manual batch override, instant Pack vs. Loose Base-Unit toggle with exact `BigDecimal` pro-rata pricing, line & bill discounts, and split/multi-mode payments (`CASH`, `QR_DIGITAL`, `CARD`, `CREDIT_ACCOUNT`).
- **Hold / Park & Resume Queue**: Pause in-progress customer carts (`F4`) without deducting batch stock and resume (`F9`) from any counter terminal.
- **Controlled & Narcotic Drug Compliance**: Automatically enforces patient identification (`name`, `age`, `gender`, `phone`, `address`) and prescriber registration (`prescriberName`, `prescriberRegNo`) before completing checkout on `CONTROLLED_PSYCHOTROPIC` or `CONTROLLED_NARCOTIC` items, persisted to a searchable, CSV-exportable **Controlled Drug Register**.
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
    │       │   ├── tenant/         # Tenants, tenant settings, RBAC (incl. SUPER_ADMIN), onboarding, JWT
    │       │   ├── catalog/        # Tenant-scoped medicines, dosage forms, drug schedules, tax rates
    │       │   ├── inventory/      # Tenant-scoped batch stock, FEFO engine, suppliers, purchases
    │       │   ├── billing/        # POS checkout, per-tenant invoice sequences, held bills, voiding
    │       │   ├── compliance/     # Controlled Drug Register & immutable audit log
    │       │   └── backup/         # SnapshotCryptoService, LocalSnapshotBackupAdapter, S3CompatibleCloudSyncAdapter
    │       ├── main/resources/
    │       │   └── db/migration/   # Flyway V1, V2, V3 (multi-tenant SaaS & multi-cloud backups)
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

### 4. Expose via Cloudflare Tunnel (Optional Remote Browser Testing)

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
| **Platform SaaS** (`platform`) | **Super Admin** | `superadmin@pharmaflow.io` | `Super@123` | — | `Platform-Console` |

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
