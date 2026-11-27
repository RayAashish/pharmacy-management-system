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
        SETTINGS_UPDATED,
        BACKUP_CREATED,
        BACKUP_RESTORED,
        TERMINAL_UPDATED,
        SALES_RETURN,
        QUARANTINE_LOGGED,
        SUPPLIER_RETURN,
        CUSTOMER_CREDIT_REPAYMENT,
        SHIFT_OPENED,
        SHIFT_CLOSED
    }
}
