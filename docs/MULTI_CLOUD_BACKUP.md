# Multi-Cloud AES-256 Backup & Disaster Recovery Guide

PharmaFlow includes a zero-config local encrypted backup vault paired with a Virtual-Thread asynchronous fan-out engine supporting **Cloudflare R2**, **Backblaze B2**, and **AWS S3**.

---

## 1. Encryption & Snapshot Format

1. **Tenant Scoping**: Queries export only rows matching the authenticated `tenant_id` (plus `tenants` and `tenant_settings` for that pharmacy).
2. **Compression & Cipher**: Serialized snapshot JSON is compressed with **GZIP** and encrypted with **AES-256-GCM** using a random 12-byte Initialization Vector prepended to the ciphertext.
3. **Integrity Checksum**: Every `.pfbackup.enc` file records a 64-character `SHA-256` checksum in `backup_history`.
4. **Master Key (`BACKUP_ENCRYPTION_MASTER_KEY`)**:
   - Production: Set a 32-byte key / base64 secret or strong passphrase in `.env`.
   - Local development: If unset, `SnapshotCryptoService` uses an explicit local dev fallback key and logs a startup warning so backups work out-of-the-box without blocking boot.

---

## 2. Storage Layout

- **Local Primary Vault**: Always written first to `./backups/<tenant-slug>/<tenant-slug>_<timestamp>.pfbackup.enc`.
- **Cloud Object Key Format**: Uploaded asynchronously to `tenants/<tenant-slug>/YYYY/MM/DD/<tenant-slug>_<timestamp>.pfbackup.enc` in each enabled S3-compatible provider.

---

## 3. Enabling Cloud Providers (`.env`)

Copy `.env.example` to `.env` in the repository root and configure whichever providers you want active:

```env
BACKUP_ENCRYPTION_MASTER_KEY=replace-with-strong-production-secret

# Cloudflare R2
R2_ENABLED=true
R2_ENDPOINT=https://<ACCOUNT_ID>.r2.cloudflarestorage.com
R2_REGION=auto
R2_BUCKET=pharmaflow-backups
R2_ACCESS_KEY=...
R2_SECRET_KEY=...

# Backblaze B2
B2_ENABLED=true
B2_ENDPOINT=https://s3.us-west-004.backblazeb2.com
B2_REGION=us-west-004
B2_BUCKET=pharmaflow-b2-backups
B2_ACCESS_KEY=...
B2_SECRET_KEY=...

# AWS S3
AWS_S3_ENABLED=true
AWS_S3_ENDPOINT=https://s3.ap-south-1.amazonaws.com
AWS_S3_REGION=ap-south-1
AWS_S3_BUCKET=pharmaflow-aws-backups
AWS_S3_ACCESS_KEY=...
AWS_S3_SECRET_KEY=...
```

Unconfigured providers remain in `READY_AWAITING_KEYS` status without throwing startup errors or blocking local backups.

---

## 4. Restore Pipeline

Admins can trigger a point-in-time restore directly from **Store & Backups** or via `POST /api/v1/backups/{id}/restore`:
1. Verifies ownership (`tenant_id` of backup record matches the caller's tenant).
2. Reads the local encrypted `.pfbackup.enc` file (or fetches from configured cloud storage if missing locally).
3. Decrypts via `AES-256-GCM`, decompresses GZIP, validates tenant match, and restores tenant-scoped tables inside a single database transaction.
4. Appends a `BACKUP_RESTORED` event to `audit_logs`.
