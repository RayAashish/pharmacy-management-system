package com.raysi.pharmaflow.common.sync;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class SyncDtos {

    private SyncDtos() {}

    public enum ReplayOperationType {
        CREATE_CUSTOMER,
        UPDATE_CUSTOMER,
        RECORD_REPAYMENT,
        HOLD_BILL,
        FINALIZE_SALE
    }

    public enum ReplayStatus {
        SYNCED,
        DUPLICATE_SKIPPED,
        FAILED
    }

    public record ReplayMutationItem(
            @NotBlank String clientMutationId,
            @NotNull ReplayOperationType operationType,
            @Nullable Long targetId,
            @Nullable Long tempCustomerId,
            @Nullable Instant createdAt,
            @NotNull JsonNode payload
    ) {}

    public record ReplayBatchRequest(
            @Nullable String terminalCode,
            @Valid @NotEmpty List<ReplayMutationItem> items
    ) {}

    public record ReplayItemResult(
            String clientMutationId,
            ReplayOperationType operationType,
            ReplayStatus status,
            @Nullable String entityId,
            @Nullable String message,
            @Nullable JsonNode response
    ) {}

    public record ReplayBatchResponse(
            int totalSubmitted,
            int syncedCount,
            int duplicateCount,
            int failedCount,
            List<ReplayItemResult> results
    ) {}

    public record PeerMedicineRecord(
            String sku,
            @Nullable String barcode,
            String brandName,
            String genericSalt,
            String saltComponentsJson,
            boolean saltNotApplicable,
            @Nullable Integer defaultCourseDays,
            String manufacturer,
            String dosageForm,
            String unitType,
            int unitsPerPack,
            String hsnOrCategoryCode,
            BigDecimal taxRatePercent,
            String drugSchedule,
            int reorderLevelBaseUnits,
            boolean active,
            Instant updatedAt
    ) {}

    public record PeerCustomerRecord(
            String syncKey,
            String name,
            String phone,
            String phoneCountryCode,
            @Nullable String idDocumentType,
            @Nullable String idDocumentNumber,
            String address,
            BigDecimal creditLimit,
            BigDecimal creditBalance,
            String chronicNotes,
            boolean active,
            @Nullable Instant deletedAt,
            Instant updatedAt
    ) {}

    public record PeerRepaymentRecord(
            String syncKey,
            @Nullable String customerSyncKey,
            String customerPhone,
            String customerName,
            BigDecimal amount,
            String paymentMode,
            String transactionType,
            String referenceNo,
            String notes,
            String receivedBy,
            String terminalCode,
            String terminalDisplayName,
            Instant createdAt
    ) {}

    public record PeerBillItemRecord(
            @Nullable String sku,
            String itemBrandName,
            String itemGenericSalt,
            String dosageForm,
            String unitType,
            String drugSchedule,
            @Nullable String batchNumber,
            @Nullable LocalDate expiryDate,
            String sellUnitMode,
            int quantity,
            int unitsPerPack,
            long baseUnitsDeducted,
            BigDecimal unitMrpPerPack,
            BigDecimal lineGrossAmount,
            BigDecimal discountPercent,
            BigDecimal discountAmount,
            BigDecimal taxableAmount,
            BigDecimal taxRatePercent,
            BigDecimal taxAmount,
            BigDecimal lineTotal,
            @Nullable Integer courseDays
    ) {}

    public record PeerBillPaymentRecord(
            String paymentMode,
            BigDecimal amount,
            String referenceNo
    ) {}

    public record PeerInvoiceRecord(
            String syncKey,
            String originInvoiceNumber,
            @Nullable String customerSyncKey,
            String customerPhone,
            String customerName,
            String terminalCode,
            String terminalDisplayName,
            String cashierUsername,
            BigDecimal subtotalAmount,
            BigDecimal lineDiscountTotal,
            BigDecimal billDiscountPercent,
            BigDecimal billDiscountAmount,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal grandTotal,
            BigDecimal paidAmount,
            BigDecimal changeAmount,
            String notes,
            @Nullable Instant finalizedAt,
            Instant createdAt,
            List<PeerBillItemRecord> items,
            List<PeerBillPaymentRecord> payments
    ) {}

    public record WorkspaceSnapshotDto(
            UUID tenantId,
            String tenantSlug,
            String storeName,
            Instant exportedAt,
            List<PeerMedicineRecord> medicines,
            List<PeerCustomerRecord> customers,
            List<PeerRepaymentRecord> repayments,
            List<PeerInvoiceRecord> invoices
    ) {}

    public record PeerReconcileRequest(
            @Nullable String sourceLabel,
            @Nullable WorkspaceSnapshotDto snapshot
    ) {}

    public record PeerReconcileResponse(
            String targetStoreName,
            int medicinesAdded,
            int customersAdded,
            int customersMerged,
            int invoicesImported,
            int repaymentsImported,
            int duplicatesSkipped,
            WorkspaceSnapshotDto latestSnapshot
    ) {}
}
