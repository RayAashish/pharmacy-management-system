# REST API & RBAC Reference

Base URL: `/api/v1` (proxied automatically via Vite on `:5173` to `:8080`).  
Authenticated requests require `Authorization: Bearer <token>` and optionally `X-Terminal-Code: <terminal>`.

---

## Public & Health Endpoints

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Public | Database connectivity (`UP`/`DOWN`) and Virtual Thread status |
| `GET` | `/api/v1/settings/public` | Public | Store display name, tagline, logo URL, calendar mode, currency |
| `GET` | `/api/v1/terminals/public` | Public | Active registered terminals (`Counter-1`, `Counter-2`, `Data-Entry-1`) |
| `POST` | `/api/v1/auth/login` | Public | Authenticate via `username` + (`password` or `pin`) and `terminalCode` |

---

## Tenant, Settings, Terminals & Users

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/auth/me` | Any authenticated | Current authenticated user & terminal context |
| `GET` | `/api/v1/settings` | Any authenticated | Full white-label store configuration |
| `PUT` | `/api/v1/settings` | `ADMIN` | Update store profile, paper size (`80MM`/`58MM`/`A4`), calendar mode (`AD_ONLY`/`BS_AND_AD`) |
| `GET` | `/api/v1/terminals` | Any authenticated | List all terminals |
| `POST` | `/api/v1/terminals` | `ADMIN` | Register a new counter/data-entry terminal |
| `PATCH` | `/api/v1/terminals/{id}/toggle` | `ADMIN` | Enable or disable a terminal |
| `POST` | `/api/v1/terminals/{code}/heartbeat` | Any authenticated | Update terminal `lastSeenAt` timestamp |
| `GET` | `/api/v1/users` | `ADMIN` | List staff accounts |
| `POST` | `/api/v1/users` | `ADMIN` | Create user with role (`ADMIN`, `PHARMACIST`, `CASHIER`) and optional PIN |
| `PUT` | `/api/v1/users/{id}` | `ADMIN` | Update staff role, active status, password, or PIN |

---

## Catalog, Inventory & Purchases

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/catalog` | Any authenticated | Search medicines (`q`, `dosageForm`, `schedule`, `includeInactive`) |
| `GET` | `/api/v1/catalog/{id}` | Any authenticated | Get single catalog item |
| `POST` | `/api/v1/catalog` | `ADMIN`, `PHARMACIST` | Create medicine or retail item |
| `PUT` | `/api/v1/catalog/{id}` | `ADMIN`, `PHARMACIST` | Update medicine details |
| `GET` | `/api/v1/inventory/pos-search` | Any authenticated | Fast POS search with FEFO-sorted non-expired batches |
| `GET` | `/api/v1/inventory` | Any authenticated | Inventory stock summary (`filter`: `ALL`, `LOW_STOCK`, `NEAR_EXPIRY`, `EXPIRED`) |
| `GET` | `/api/v1/inventory/adjustments` | `ADMIN`, `PHARMACIST` | List recent stock adjustments |
| `POST` | `/api/v1/inventory/adjustments` | `ADMIN`, `PHARMACIST` | Record stock adjustment with mandatory audit reason |
| `GET` | `/api/v1/suppliers` | Any authenticated | List suppliers |
| `POST` | `/api/v1/suppliers` | `ADMIN`, `PHARMACIST` | Register a supplier |
| `GET` | `/api/v1/purchases` | Any authenticated | List recent purchase invoices |
| `POST` | `/api/v1/purchases` | `ADMIN`, `PHARMACIST` | Record supplier invoice & increment/create stock batches concurrently |

---

## Billing, Compliance & Backups

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/bills/finalize` | Any authenticated | Atomic FEFO stock deduction, compliance check, and invoice finalization |
| `POST` | `/api/v1/bills/hold` | Any authenticated | Park/update a held cart without deducting stock |
| `GET` | `/api/v1/bills/held` | Any authenticated | List held bills |
| `DELETE` | `/api/v1/bills/held/{id}` | Any authenticated | Discard a parked held bill |
| `GET` | `/api/v1/bills` | Any authenticated | Search finalized & voided invoices |
| `GET` | `/api/v1/bills/{id}` | Any authenticated | Get full invoice payload (with store header for printing) |
| `POST` | `/api/v1/bills/{id}/void` | `ADMIN`, `PHARMACIST` | Void finalized invoice with reason and restore batch stock |
| `GET` | `/api/v1/compliance/controlled-register` | Any authenticated | Search Controlled Drug Register (`q`, `schedule`, `status`) |
| `GET` | `/api/v1/compliance/controlled-register/export` | Any authenticated | Download Controlled Drug Register as CSV |
| `GET` | `/api/v1/compliance/audit-logs` | `ADMIN`, `PHARMACIST` | Query immutable `audit_logs` (`actionType`, `q`) |
| `GET` | `/api/v1/backups` | Any authenticated | Backup overview & snapshot history |
| `POST` | `/api/v1/backups/trigger` | `ADMIN` | Execute on-demand snapshot backup (`LocalSnapshotBackupAdapter`) |
| `GET` | `/api/v1/backups/{id}/download` | `ADMIN` | Download snapshot file |
