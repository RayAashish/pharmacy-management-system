package com.raysi.pharmaflow.common.event;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

public record AuditLogEvent(
        UUID tenantId,
        AuditActionType actionType,
        String entityType,
        String entityId,
        String actorUsername,
        String terminalCode,
        String summary,
        @Nullable Object beforeState,
        @Nullable Object afterState
) {
    public enum AuditActionType {
        BILL_FINALIZED,
        BILL_VOIDED,
        STOCK_ADJUSTED,
        PURCHASE_ADDED,
        PURCHASE_UPDATED,
        SUPPLIER_UPDATED,
        BATCH_UPDATED,
        MEDICINE_CREATED,
        MEDICINE_UPDATED,
        EXCHANGE_RATE_UPDATED,
        SETTINGS_UPDATED,
        STORE_PROFILE_UPDATED,
        BACKUP_CREATED,
        BACKUP_RESTORED,
        TERMINAL_UPDATED,
        SALES_RETURN,
        QUARANTINE_LOGGED,
        SUPPLIER_RETURN,
        SUPPLIER_PAYMENT_RECORDED,
        CUSTOMER_CREDIT_REPAYMENT,
        CUSTOMER_UPDATED,
        CUSTOMER_SOFT_DELETED,
        CUSTOMER_RESTORED,
        REFILL_REMINDER_LOGGED,
        SHIFT_OPENED,
        SHIFT_CLOSED,
        AI_INVOICE_COMMITTED,
        STAFF_CREATED,
        STAFF_UPDATED,
        STAFF_PASSWORD_RESET_BY_ADMIN,
        PASSWORD_CHANGED,
        ADMIN_CREDENTIAL_RECOVERY,
        TENANT_SUSPENDED,
        TENANT_ACTIVATED,
        TIER_CHANGED,
        QUOTA_UPDATED,
        PLATFORM_OTP_DISPATCHED,
        PLATFORM_2FA_LOGIN
    }
}
