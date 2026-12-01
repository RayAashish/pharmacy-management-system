package com.raysi.pharmaflow.inventory.dto;

import com.raysi.pharmaflow.inventory.model.AdjustmentType;
import com.raysi.pharmaflow.inventory.model.ExpiryStatus;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class InventoryDtos {

    private InventoryDtos() {}

    public record SupplierDto(
            Long id,
            String name,
            String contactPerson,
            String phone,
            String taxId,
            String address,
            boolean active,
            Instant createdAt,
            BigDecimal payableBalance,
            int defaultCreditDays,
            @Nullable String gstVatNumber,
            @Nullable String bankOrUpiDetails,
            BigDecimal overdueAmount,
            long invoiceCount
    ) {
        public SupplierDto(
                Long id,
                String name,
                String contactPerson,
                String phone,
                String taxId,
                String address,
                boolean active,
                Instant createdAt
        ) {
            this(id, name, contactPerson, phone, taxId, address, active, createdAt,
                    BigDecimal.ZERO, 30, null, null, BigDecimal.ZERO, 0L);
        }
    }

    public record CreateSupplierRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 120) String contactPerson,
            @Size(max = 60) String phone,
            @Size(max = 80) String taxId,
            @Size(max = 250) String address,
            @Nullable Integer defaultCreditDays,
            @Nullable @Size(max = 60) String gstVatNumber,
            @Nullable @Size(max = 255) String bankOrUpiDetails
    ) {
        public CreateSupplierRequest(
                String name,
                String contactPerson,
                String phone,
                String taxId,
                String address
        ) {
            this(name, contactPerson, phone, taxId, address, null, null, null);
        }
    }

    public record UpdateSupplierRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 120) String contactPerson,
            @Size(max = 60) String phone,
            @Size(max = 80) String taxId,
            @Size(max = 250) String address,
            @Min(0) int defaultCreditDays,
            @Nullable @Size(max = 60) String gstVatNumber,
            @Nullable @Size(max = 255) String bankOrUpiDetails,
            boolean active,
            @Nullable @Size(max = 300) String reason
    ) {}

    public record UpdateBatchRequest(
            @NotBlank @Size(max = 64) String batchNumber,
            @NotNull LocalDate expiryDate,
            @NotNull @DecimalMin("0.00") BigDecimal mrpPerPack,
            @NotNull @DecimalMin("0.00") BigDecimal purchaseRatePerPack,
            @Nullable @Size(max = 300) String reason
    ) {}

    public record UpdatePurchaseMetadataRequest(
            @NotBlank @Size(max = 80) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            @Min(0) int creditDays,
            @Nullable LocalDate dueDate,
            @Size(max = 400) String notes,
            @Nullable @Size(max = 300) String reason
    ) {}

    public record StockBatchDto(
            Long id,
            Long itemId,
            String batchNumber,
            LocalDate expiryDate,
            ExpiryStatus expiryStatus,
            long daysToExpiry,
            BigDecimal mrpPerPack,
            BigDecimal purchaseRatePerPack,
            long baseUnitsAvailable,
            long initialBaseUnits,
            int unitsPerPackSnapshot,
            String formattedRemaining,
            long version
    ) {}

    public record InventoryItemSummaryDto(
            CatalogDtos.MedicineItemDto item,
            long totalAvailableBaseUnits,
            long totalExpiredBaseUnits,
            boolean lowStock,
            int nearExpiryBatchCount,
            int expiredBatchCount,
            String formattedAvailable,
            @Nullable LocalDate earliestValidExpiry,
            @Nullable BigDecimal earliestValidMrpPerPack,
            List<StockBatchDto> batches
    ) {}

    public record PosSearchItemDto(
            CatalogDtos.MedicineItemDto item,
            long totalAvailableBaseUnits,
            String formattedAvailable,
            boolean nearExpiryWarning,
            List<StockBatchDto> validBatches,
            @Nullable BigDecimal estimatedMarginPercent
    ) {
        public PosSearchItemDto(
                CatalogDtos.MedicineItemDto item,
                long totalAvailableBaseUnits,
                String formattedAvailable,
                boolean nearExpiryWarning,
                List<StockBatchDto> validBatches
        ) {
            this(item, totalAvailableBaseUnits, formattedAvailable, nearExpiryWarning, validBatches, null);
        }
    }

    public record BatchAllocationRequest(
            int requestIndex,
            Long itemId,
            @Nullable Long requestedBatchId,
            SellUnitMode sellUnitMode,
            int quantity
    ) {}

    public record AllocatedBatchSlice(
            int requestIndex,
            Long itemId,
            Long batchId,
            @Nullable Long requestedBatchId,
            String batchNumber,
            LocalDate expiryDate,
            long baseUnitsDeducted,
            int unitsPerPackSnapshot,
            BigDecimal mrpPerPack,
            SellUnitMode effectiveSellMode,
            int effectiveQuantity
    ) {}

    public record BatchRestoreRequest(
            Long batchId,
            long baseUnitsToRestore
    ) {}

    public record CreatePurchaseLineRequest(
            @NotNull Long itemId,
            @NotBlank @Size(max = 64) String batchNumber,
            @NotNull LocalDate expiryDate,
            @Min(0) int packsQuantity,
            @Min(0) int freePacksQuantity,
            @NotNull @DecimalMin("0.00") BigDecimal purchaseRatePerPack,
            @NotNull @DecimalMin("0.00") BigDecimal mrpPerPack
    ) {}

    public record PurchasePaymentSplitRequest(
            @NotBlank @Size(max = 32) String paymentMode,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @Nullable @Size(max = 120) String referenceNumber,
            @Nullable LocalDate chequeDate,
            @Nullable @Size(max = 400) String notes
    ) {}

    public record PurchasePaymentSplitDto(
            UUID id,
            String paymentMode,
            BigDecimal amount,
            @Nullable String referenceNumber,
            @Nullable LocalDate chequeDate,
            @Nullable String notes,
            Instant paidAt,
            String recordedByUsername
    ) {}

    public record CreatePurchaseInvoiceRequest(
            @NotNull Long supplierId,
            @NotBlank @Size(max = 80) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            @Size(max = 400) String notes,
            @NotEmpty List<@Valid CreatePurchaseLineRequest> items,
            @Nullable @Size(max = 30) String paymentMode,
            @Nullable @DecimalMin("0.00") BigDecimal amountPaid,
            @Nullable Integer creditDays,
            @Nullable LocalDate dueDate,
            @Nullable @Size(max = 100) String paymentReference,
            @Nullable List<@Valid PurchasePaymentSplitRequest> paymentSplits
    ) {
        public CreatePurchaseInvoiceRequest(
                Long supplierId,
                String invoiceNumber,
                LocalDate invoiceDate,
                String notes,
                List<CreatePurchaseLineRequest> items
        ) {
            this(supplierId, invoiceNumber, invoiceDate, notes, items,
                    null, null, null, null, null, null);
        }

        public CreatePurchaseInvoiceRequest(
                Long supplierId,
                String invoiceNumber,
                LocalDate invoiceDate,
                String notes,
                List<CreatePurchaseLineRequest> items,
                @Nullable String paymentMode,
                @Nullable BigDecimal amountPaid,
                @Nullable Integer creditDays,
                @Nullable LocalDate dueDate,
                @Nullable String paymentReference
        ) {
            this(supplierId, invoiceNumber, invoiceDate, notes, items,
                    paymentMode, amountPaid, creditDays, dueDate, paymentReference, null);
        }
    }

    public record PurchaseItemDto(
            Long id,
            Long itemId,
            String itemBrandName,
            String genericSalt,
            Long batchId,
            String batchNumber,
            LocalDate expiryDate,
            int packsQuantity,
            int freePacksQuantity,
            int unitsPerPack,
            long baseUnitsAdded,
            BigDecimal purchaseRatePerPack,
            BigDecimal mrpPerPack,
            BigDecimal taxRatePercent,
            BigDecimal lineTotal
    ) {}

    public record PurchaseInvoiceDto(
            Long id,
            Long supplierId,
            String supplierName,
            String invoiceNumber,
            LocalDate invoiceDate,
            String terminalCode,
            String enteredByUsername,
            String notes,
            BigDecimal subtotal,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            Instant createdAt,
            List<PurchaseItemDto> items,
            String paymentStatus,
            @Nullable String paymentMode,
            BigDecimal amountPaid,
            BigDecimal balancePayable,
            int creditDays,
            @Nullable LocalDate dueDate,
            @Nullable String paymentReference,
            List<PurchasePaymentSplitDto> paymentSplits
    ) {
        public PurchaseInvoiceDto(
                Long id,
                Long supplierId,
                String supplierName,
                String invoiceNumber,
                LocalDate invoiceDate,
                String terminalCode,
                String enteredByUsername,
                String notes,
                BigDecimal subtotal,
                BigDecimal taxAmount,
                BigDecimal totalAmount,
                Instant createdAt,
                List<PurchaseItemDto> items
        ) {
            this(id, supplierId, supplierName, invoiceNumber, invoiceDate, terminalCode, enteredByUsername,
                    notes, subtotal, taxAmount, totalAmount, createdAt, items,
                    "UNPAID_CREDIT", "CREDIT", BigDecimal.ZERO, totalAmount, 30, null, null, List.of());
        }

        public PurchaseInvoiceDto(
                Long id,
                Long supplierId,
                String supplierName,
                String invoiceNumber,
                LocalDate invoiceDate,
                String terminalCode,
                String enteredByUsername,
                String notes,
                BigDecimal subtotal,
                BigDecimal taxAmount,
                BigDecimal totalAmount,
                Instant createdAt,
                List<PurchaseItemDto> items,
                String paymentStatus,
                @Nullable String paymentMode,
                BigDecimal amountPaid,
                BigDecimal balancePayable,
                int creditDays,
                @Nullable LocalDate dueDate,
                @Nullable String paymentReference
        ) {
            this(id, supplierId, supplierName, invoiceNumber, invoiceDate, terminalCode, enteredByUsername,
                    notes, subtotal, taxAmount, totalAmount, createdAt, items,
                    paymentStatus, paymentMode, amountPaid, balancePayable, creditDays, dueDate, paymentReference, List.of());
        }
    }

    public record StockAdjustmentRequest(
            @NotNull Long batchId,
            long deltaBaseUnits,
            @NotNull AdjustmentType adjustmentType,
            @NotBlank @Size(min = 3, max = 400) String reason
    ) {}

    public record StockAdjustmentDto(
            Long id,
            Long batchId,
            Long itemId,
            String itemBrandName,
            String batchNumber,
            long deltaBaseUnits,
            long previousBaseUnits,
            long newBaseUnits,
            AdjustmentType adjustmentType,
            String reason,
            String adjustedBy,
            String terminalCode,
            Instant createdAt
    ) {}

    public record StockBatchSnapshotDto(
            Long batchId,
            Long itemId,
            String batchNumber,
            LocalDate expiryDate,
            BigDecimal mrpPerPack,
            BigDecimal purchaseRatePerPack,
            int unitsPerPackSnapshot,
            long baseUnitsAvailable
    ) {}

    public record QuarantineStockLogDto(
            Long id,
            Long itemId,
            String brandName,
            String genericSalt,
            Long batchId,
            String batchNumber,
            LocalDate expiryDate,
            BigDecimal purchaseRatePerPack,
            int unitsPerPack,
            String sourceType,
            @Nullable Long sourceRefId,
            long baseUnits,
            String unitsDisplay,
            String reason,
            String status,
            Instant createdAt
    ) {}

    public record CreateQuarantineRequest(
            @NotNull Long batchId,
            @NotBlank String sourceType,
            @Min(1) long baseUnits,
            @NotBlank @Size(min = 3, max = 400) String reason
    ) {}

    public record CreateSupplierReturnLineRequest(
            @NotNull Long batchId,
            @Nullable Long quarantineLogId,
            @Min(1) long baseUnitsReturned,
            @Nullable @Size(max = 200) String reason
    ) {}

    public record CreateSupplierReturnRequest(
            @NotNull Long supplierId,
            @NotNull LocalDate returnDate,
            @Nullable @Size(max = 400) String notes,
            @NotEmpty List<@Valid CreateSupplierReturnLineRequest> items,
            @Nullable Boolean adjustAgainstPayable
    ) {
        public CreateSupplierReturnRequest(
                Long supplierId,
                LocalDate returnDate,
                String notes,
                List<CreateSupplierReturnLineRequest> items
        ) {
            this(supplierId, returnDate, notes, items, Boolean.FALSE);
        }
    }

    public record SupplierReturnItemDto(
            Long id,
            @Nullable Long quarantineLogId,
            Long itemId,
            String itemBrandName,
            String genericSalt,
            Long batchId,
            String batchNumber,
            LocalDate expiryDate,
            long baseUnitsReturned,
            String unitsDisplay,
            int unitsPerPack,
            BigDecimal purchaseRatePerPack,
            BigDecimal taxRatePercent,
            BigDecimal lineTotal,
            String reason
    ) {}

    public record SupplierReturnDto(
            Long id,
            String debitNoteNumber,
            Long supplierId,
            String supplierName,
            String supplierTaxId,
            String supplierPhone,
            @Nullable Long terminalId,
            String terminalCode,
            String terminalDisplayName,
            String createdBy,
            LocalDate returnDate,
            BigDecimal subtotal,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            String notes,
            Instant createdAt,
            List<SupplierReturnItemDto> items,
            TenantDtos.StoreSettingsDto storeSettings,
            boolean adjustAgainstPayable,
            BigDecimal creditOffsetApplied
    ) {
        public SupplierReturnDto(
                Long id,
                String debitNoteNumber,
                Long supplierId,
                String supplierName,
                String supplierTaxId,
                String supplierPhone,
                Long terminalId,
                String terminalCode,
                String terminalDisplayName,
                String createdBy,
                LocalDate returnDate,
                BigDecimal subtotal,
                BigDecimal taxAmount,
                BigDecimal totalAmount,
                String notes,
                Instant createdAt,
                List<SupplierReturnItemDto> items,
                TenantDtos.StoreSettingsDto storeSettings
        ) {
            this(id, debitNoteNumber, supplierId, supplierName, supplierTaxId, supplierPhone,
                    terminalId, terminalCode, terminalDisplayName, createdBy, returnDate,
                    subtotal, taxAmount, totalAmount, notes, createdAt, items, storeSettings,
                    false, BigDecimal.ZERO);
        }
    }

    public record RecordSupplierPaymentRequest(
            @Nullable @DecimalMin("0.01") BigDecimal amount,
            @Nullable @Size(max = 30) String paymentMode,
            @Nullable @Size(max = 100) String referenceNumber,
            @Nullable @Size(max = 400) String notes,
            @Nullable Long targetPurchaseId,
            @Nullable List<@Valid PurchasePaymentSplitRequest> paymentSplits
    ) {
        public RecordSupplierPaymentRequest(
                BigDecimal amount,
                String paymentMode,
                @Nullable String referenceNumber,
                @Nullable String notes,
                @Nullable Long targetPurchaseId
        ) {
            this(amount, paymentMode, referenceNumber, notes, targetPurchaseId, null);
        }
    }

    public record SupplierLedgerEntryDto(
            UUID id,
            Long supplierId,
            @Nullable Long purchaseInvoiceId,
            @Nullable Long supplierReturnId,
            String entryType,
            String referenceNumber,
            @Nullable String paymentMode,
            BigDecimal amount,
            BigDecimal runningPayableBalance,
            @Nullable String notes,
            String recordedByUsername,
            Instant createdAt
    ) {}

    public record SupplierLedgerPageDto(
            SupplierDto supplier,
            List<PurchaseInvoiceDto> purchases,
            int purchasesPage,
            int purchasesTotalPages,
            long purchasesTotalElements,
            List<SupplierLedgerEntryDto> entries,
            int entriesPage,
            int entriesTotalPages,
            long entriesTotalElements
    ) {}

    public record RecordSupplierPaymentResponse(
            SupplierDto supplier,
            SupplierLedgerEntryDto ledgerEntry,
            List<Long> settledPurchaseIds,
            List<PurchasePaymentSplitDto> paymentSplits,
            List<SupplierLedgerEntryDto> ledgerEntries
    ) {
        public RecordSupplierPaymentResponse(
                SupplierDto supplier,
                SupplierLedgerEntryDto ledgerEntry,
                List<Long> settledPurchaseIds
        ) {
            this(supplier, ledgerEntry, settledPurchaseIds, List.of(), List.of(ledgerEntry));
        }
    }
}
