# REST API & RBAC Reference

Base URL: `/api/v1` (proxied automatically via Vite on `:5173` to `:8080`).  
Authenticated requests require `Authorization: Bearer <token>` and optionally `X-Terminal-Code: <terminal>` + `X-Terminal-Id: <terminalId>`.

---

## Public & Health Endpoints

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Public | Database connectivity (`UP`/`DOWN`) and Virtual Thread status |
| `GET` | `/api/v1/settings/public` | Public | Store display profile (`?tenantSlug=` optional, defaults to `kenish-medico`) |
| `GET` | `/api/v1/terminals/public` | Public | Active registered terminals for a tenant (`?tenantSlug=` optional) |
| `POST` | `/api/v1/auth/login` | Public | Authenticate via `username`/`email` + (`password` or `pin`), optional `tenantSlug` & `terminalCode` |
| `POST` | `/api/v1/auth/register-pharmacy` | Public | Self-serve pharmacy onboarding; creates tenant, settings, admin user, `Counter-1`, returns JWT session |

---

## Platform SaaS Control Plane (`SUPER_ADMIN`)

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/platform/tenants` | `SUPER_ADMIN` | List onboarded pharmacy workspaces with aggregate terminal, staff, invoice & backup counts |
| `PATCH` | `/api/v1/platform/tenants/{id}/status` | `SUPER_ADMIN` | Activate or suspend a pharmacy tenant (`ACTIVE` / `SUSPENDED`) |
| `PATCH` | `/api/v1/platform/tenants/{id}/tier` | `SUPER_ADMIN` | Update subscription tier (`TRIAL`, `STANDARD`, `PRO`, `ENTERPRISE`) |

---

## Tenant, Settings, Terminals & Users

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/auth/me` | Any authenticated | Current authenticated user & terminal context |
| `GET` | `/api/v1/settings` | Any authenticated | Full white-label store configuration |
| `PUT` | `/api/v1/settings` | `ADMIN` | Update store profile, paper size (`80MM`/`58MM`/`A4`), calendar mode (`AD_ONLY`/`BS_AND_AD`) |
| `GET` | `/api/v1/terminals` | Any authenticated | List terminals (`?activeOnly=true` optional) |
| `POST` | `/api/v1/terminals` | `ADMIN` | Register a new custom-named counter (`displayName`, auto/custom `code`, `terminalType`, optional `receiptPaperSize`) |
| `PUT` | `/api/v1/terminals/{id}` | `ADMIN` | Rename or update terminal `displayName`, `terminalType`, or `receiptPaperSize` |
| `PATCH` | `/api/v1/terminals/{id}/status` | `ADMIN` | Activate or deactivate a counter (`{"active": true|false}`) without affecting historical records |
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
| `GET` | `/api/v1/inventory/substitutes` | Any authenticated | Find active alternative brands sharing the same `genericSalt` (`?itemId=`) |
| `GET` | `/api/v1/inventory` | Any authenticated | Inventory stock summary (`filter`: `ALL`, `LOW_STOCK`, `NEAR_EXPIRY`, `EXPIRED`) |
| `GET` | `/api/v1/inventory/quarantine` | Any authenticated | List damaged/expired quarantine stock logs (`?status=PENDING_SUPPLIER_RETURN\|RETURNED_TO_SUPPLIER`) |
| `POST` | `/api/v1/inventory/quarantine` | `ADMIN`, `PHARMACIST` | Manually quarantine shelf stock from a batch |
| `GET` | `/api/v1/inventory/adjustments` | `ADMIN`, `PHARMACIST` | List recent stock adjustments |
| `POST` | `/api/v1/inventory/adjustments` | `ADMIN`, `PHARMACIST` | Record stock adjustment with mandatory audit reason |
| `GET` | `/api/v1/suppliers` | Any authenticated | List suppliers |
| `POST` | `/api/v1/suppliers` | `ADMIN`, `PHARMACIST` | Register a supplier |
| `GET` | `/api/v1/purchases` | Any authenticated | List recent purchase invoices |
| `POST` | `/api/v1/purchases` | `ADMIN`, `PHARMACIST` | Record supplier invoice & increment/create stock batches concurrently |
| `GET` | `/api/v1/purchases/returns` | Any authenticated | List supplier purchase return debit notes (`PRN-<FY>-000001`) |
| `POST` | `/api/v1/purchases/returns` | `ADMIN`, `PHARMACIST` | Issue supplier debit note from quarantined stock or expired/shelf batches |

---

## Sales Returns, Customer Khata & Cash Drawer Shifts

| Method | Endpoint | Roles | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/returns` | Any authenticated | Search sales returns & credit notes (`SRN-<FY>-000001`) |
| `GET` | `/api/v1/returns/{id}` | Any authenticated | Get single sales return payload with printable credit slip header |
| `GET` | `/api/v1/returns/bill/{billId}` | Any authenticated | List all partial/full returns against an invoice |
| `POST` | `/api/v1/returns` | Any authenticated | Process multi-stage partial/full/walk-in sales return (pro-rata discount & tax, resellable/quarantine routing, controlled drug supervisor PIN check) |
| `GET` | `/api/v1/customers` | Any authenticated | Search customer Khata & chronic patient profiles (`?q=`) |
| `GET` | `/api/v1/customers/{id}` | Any authenticated | Get single customer profile |
| `POST` | `/api/v1/customers` | Any authenticated | Create customer with Khata credit limit & chronic notes |
| `PUT` | `/api/v1/customers/{id}` | Any authenticated | Update customer details, limit & chronic notes |
| `GET` | `/api/v1/customers/{id}/ledger` | Any authenticated | Full Khata ledger (credit invoices, repayments & credit-note returns) |
| `GET` | `/api/v1/customers/{id}/last-rx` | Any authenticated | Retrieve last dispensed line items for 1-click **Refill Last Rx** |
| `GET` | `/api/v1/customers/{id}/repayments` | Any authenticated | List Khata repayments received |
| `POST` | `/api/v1/customers/{id}/repayments` | Any authenticated | Record Khata repayment (`CASH`, `QR_DIGITAL`, `CARD`) and reduce balance |
| `GET` | `/api/v1/shifts/active` | Any authenticated | Live active shift metrics & status for current terminal (`X-Terminal-Id` / `X-Terminal-Code`) |
| `GET` | `/api/v1/shifts` | Any authenticated | List counter shifts & closed Z-Reports |
| `GET` | `/api/v1/shifts/{id}` | Any authenticated | Fetch full shift Z-Report payload |
| `POST` | `/api/v1/shifts/open` | Any authenticated | Open cash drawer shift (`SHF-<FY>-000001`) on current counter with `openingCashFloat` |
| `POST` | `/api/v1/shifts/{id}/close` | Any authenticated | Close shift with `countedCash`, persisting expected cash, payment totals & variance |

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
| `GET` | `/api/v1/backups` | `ADMIN` | Tenant backup overview, storage target statuses (`LOCAL_VAULT`, `CLOUDFLARE_R2`, `BACKBLAZE_B2`, `AWS_S3`) & history |
| `POST` | `/api/v1/backups/trigger` | `ADMIN` | Export GZIP + AES-256-GCM snapshot locally & trigger async multi-cloud S3 fan-out |
| `GET` | `/api/v1/backups/{id}/download` | `ADMIN` | Download raw `.pfbackup.enc` encrypted snapshot |
| `GET` | `/api/v1/backups/{id}/download-decrypted` | `ADMIN` | Decrypt and download readable tenant snapshot JSON |
| `POST` | `/api/v1/backups/{id}/restore` | `ADMIN` | Decrypt and transactionally restore tenant-scoped workspace tables |
