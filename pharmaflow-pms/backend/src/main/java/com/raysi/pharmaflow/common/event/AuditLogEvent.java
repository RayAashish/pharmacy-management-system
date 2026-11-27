package com.raysi.pharmaflow.common.event;

import org.jspecify.annotations.Nullable;

public record AuditLogEvent(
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
        SETTINGS_UPDATED
    }
}
