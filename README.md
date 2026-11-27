# PharmaFlow — Clinical Pharmacy Management System

PharmaFlow is a region-neutral, local-first, multi-terminal **Pharmacy Management System (Phase 1 Web MVP)** engineered with strict modular boundaries on the backend and clean platform-adapter isolation on the frontend so the same application core scales across **Web, macOS, Windows, Linux, Android, and iOS** (via Tauri v2).

---

## Key Capabilities

- **Keyboard-First POS Billing**: Sub-50ms instant catalog search (`/` or `F2`), barcode scan-and-add, batch selector with automatic **FEFO (First-Expired, First-Out)** allocation, manual batch override, instant Pack vs. Loose Base-Unit toggle with exact `BigDecimal` pro-rata pricing, line & bill discounts, and split/multi-mode payments (`CASH`, `QR_DIGITAL`, `CARD`, `CREDIT_ACCOUNT`).
- **Hold / Park & Resume Queue**: Pause in-progress customer carts (`F4`) without deducting batch stock and resume (`F9`) from any counter terminal.
- **Controlled & Narcotic Drug Compliance**: Automatically enforces patient identification (`name`, `age`, `gender`, `phone`, `address`) and prescriber registration (`prescriberName`, `prescriberRegNo`) before completing checkout on `CONTROLLED_PSYCHOTROPIC` or `CONTROLLED_NARCOTIC` items, persisted to a searchable, CSV-exportable **Controlled Drug Register**.
- **Parallel Wholesale Purchase Entry & Stock Control**: Data-entry terminals can receive supplier purchase invoices and increment or create stock batches concurrently while front counters bill, protected by `@Version` optimistic locking and transactional retries.
- **Expiry & Inventory Control**: Blocks expired batches (`expiry_date <= CURRENT_DATE`), flags near-expiry batches (`<= 30 days`), highlights low-stock items, and records audit-logged stock adjustments.
- **Immutable Audit Trail & Voiding**: Invoices are never hard-deleted; supervisor voiding (`ADMIN` / `PHARMACIST`) restores batch stock transactionally, updates controlled register entries to `VOIDED`, and appends JSONB `before_state` / `after_state` snapshots to `audit_logs`.
- **White-Label Store & Dual Calendar Receipts**: Live configurable store name, legal name, license/tax IDs, receipt footer, thermal (`80MM`, `58MM`) or `A4` invoice layouts, optional dual `BS_AND_AD` date formatting, and one-click `pg_dump` snapshot backups with SHA-256 checksums.

---

## Repository Structure

```text
pharmacy-management-system/
├── pom.xml                         # Root aggregator Maven POM
├── README.md
├── docs/
│   ├── ARCHITECTURE.md             # Backend modular monolith & domain invariants
│   ├── MULTI_PLATFORM.md           # Web, macOS, Windows, Linux, Android & iOS separation
│   └── API_REFERENCE.md            # Complete REST API & RBAC reference
└── pharmaflow-pms/
    ├── backend/                    # Java 25 + Spring Boot 4.1.3 modular monolith
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/raysi/pharmaflow/
    │       │   ├── common/         # Events, exceptions, security context, /health
    │       │   ├── tenant/         # Store settings, RBAC users, terminals, JWT security
    │       │   ├── catalog/        # Medicines, dosage forms, drug schedules, tax rates
    │       │   ├── inventory/      # Batch stock, FEFO engine, suppliers, purchases, adjustments
    │       │   ├── billing/        # POS checkout, held bills, voiding, payments
    │       │   ├── compliance/     # Controlled Drug Register & immutable audit log
    │       │   └── backup/         # CloudBackupPort, LocalSnapshotBackupAdapter, S3 stub
    │       ├── main/resources/
    │       │   └── db/migration/   # Flyway V1__init_schema.sql & V2__seed_demo_data.sql
    │       └── src/test/java/      # Concurrency, FEFO, compliance & API integration tests
    ├── frontend/                   # React 19 + TypeScript + Vite + Tailwind CSS v4
    │   ├── public/                 # logo.svg & favicon.svg
    │   └── src/
    │       ├── platform/           # Separated platform contracts & target runtimes
    │       │   ├── adapters/web/       # Browser storage, DOM print, anchor blob download
    │       │   ├── adapters/desktop/   # Separate macos, windows, linux adapter modules
    │       │   └── adapters/mobile/    # Separate android, ios adapter modules
    │       ├── components/         # POS, Purchase, Inventory, Sales & Compliance, Admin UI
    │       ├── services/           # Typed REST service facade
    │       └── utils/              # AD/BS dual calendar converter & tabular formatters
    └── backups/                    # Local database snapshot output directory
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

| Role | Username | Password | Quick PIN | Default Terminal |
| :--- | :--- | :--- | :--- | :--- |
| **Admin** | `admin` | `admin123` | `1111` | `Counter-1` |
| **Pharmacist** | `pharmacist` | `pharma123` | `2222` | `Data-Entry-1` |
| **Cashier** | `cashier` | `cash123` | `3333` | `Counter-2` |

---

## Running Verification Tests & Builds

```bash
# Backend unit + multi-threaded concurrency + API integration tests
cd pharmaflow-pms/backend
JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw clean test

# Frontend TypeScript check + production bundle
cd ../frontend
pnpm build
```

---

## Documentation

- [System Architecture & Domain Invariants](docs/ARCHITECTURE.md)
- [Multi-Platform Target Separation (Web, Mobile, macOS, Windows, Linux)](docs/MULTI_PLATFORM.md)
- [REST API & RBAC Reference](docs/API_REFERENCE.md)
