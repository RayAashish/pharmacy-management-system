package com.raysi.pharmaflow.inventory.ocr;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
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

public final class InvoiceOcrDtos {

    private InvoiceOcrDtos() {}

    public enum RowConfidenceStatus {
        READY_GREEN,
        NEEDS_REVIEW_AMBER,
        BLOCKED_RED
    }

    public record AiScannerSettingsDto(
            boolean aiScannerEnabled,
            boolean hasCustomKey,
            @Nullable String maskedKeyHint,
            boolean usingEnvFallback,
            String preferredVisionModel,
            int monthlyScanCount,
            boolean platformEnabled,
            Instant updatedAt
    ) {}

    public record UpdateAiScannerSettingsRequest(
            boolean aiScannerEnabled,
            @Nullable @Size(max = 256) String geminiApiKey,
            @Nullable Boolean clearCustomKey,
            @NotBlank @Size(max = 80) String preferredVisionModel
    ) {}

    public record AiScannerTestResponse(
            boolean ok,
            String source,
            String model,
            String message
    ) {}

    public record ScannerStatusDto(
            boolean available,
            boolean aiScannerEnabled,
            boolean platformEnabled,
            boolean hasGeminiKey,
            String preferredVisionModel,
            int monthlyScanCount
    ) {}

    public record GeminiExtractedLine(
            String rawMedicineName,
            @Nullable String genericSaltGuess,
            @Nullable String dosageFormGuess,
            @Nullable String batchNumber,
            @Nullable String expiryDate,
            int packQuantity,
            int freePackQuantity,
            int unitsPerPack,
            @Nullable BigDecimal mrpPerPack,
            @Nullable BigDecimal purchaseRatePerPack,
            @Nullable BigDecimal discountPercent,
            @Nullable BigDecimal taxRatePercent,
            @Nullable BigDecimal printedLineTotal,
            @Nullable String manufacturerGuess
    ) {
        public GeminiExtractedLine(
                String rawMedicineName,
                @Nullable String genericSaltGuess,
                @Nullable String dosageFormGuess,
                @Nullable String batchNumber,
                @Nullable String expiryDate,
                int packQuantity,
                int freePackQuantity,
                int unitsPerPack,
                @Nullable BigDecimal mrpPerPack,
                @Nullable BigDecimal purchaseRatePerPack,
                @Nullable BigDecimal discountPercent,
                @Nullable BigDecimal taxRatePercent,
                @Nullable BigDecimal printedLineTotal
        ) {
            this(rawMedicineName, genericSaltGuess, dosageFormGuess, batchNumber, expiryDate,
                    packQuantity, freePackQuantity, unitsPerPack, mrpPerPack, purchaseRatePerPack,
                    discountPercent, taxRatePercent, printedLineTotal, null);
        }
    }

    public record GeminiExtractedInvoice(
            @Nullable String supplierName,
            @Nullable String supplierInvoiceNumber,
            @Nullable String invoiceDate,
            @Nullable BigDecimal printedGrandTotal,
            List<GeminiExtractedLine> lineItems
    ) {}

    public record CatalogMatchSuggestion(
            Long id,
            String sku,
            String brandName,
            String genericSalt,
            DosageForm dosageForm,
            UnitType unitType,
            int unitsPerPack,
            BigDecimal taxRatePercent,
            double score
    ) {}

    public record ScannedInvoiceLineDto(
            String rowKey,
            String rawMedicineName,
            String genericSaltGuess,
            DosageForm dosageFormGuess,
            UnitType unitTypeGuess,
            int unitsPerPack,
            String batchNumber,
            @Nullable LocalDate expiryDate,
            int packQuantity,
            int freePackQuantity,
            BigDecimal mrpPerPack,
            BigDecimal purchaseRatePerPack,
            BigDecimal discountPercent,
            BigDecimal taxRatePercent,
            @Nullable BigDecimal printedLineTotal,
            BigDecimal expectedLineTotal,
            RowConfidenceStatus confidenceStatus,
            String matchReason,
            @Nullable Long matchedMedicineId,
            double matchConfidence,
            boolean createNewCatalogItem,
            List<CatalogMatchSuggestion> suggestedMedicines,
            @Nullable String manufacturerGuess
    ) {
        public ScannedInvoiceLineDto(
                String rowKey,
                String rawMedicineName,
                String genericSaltGuess,
                DosageForm dosageFormGuess,
                UnitType unitTypeGuess,
                String batchNumber,
                @Nullable LocalDate expiryDate,
                int packQuantity,
                int freePackQuantity,
                int unitsPerPack,
                BigDecimal mrpPerPack,
                BigDecimal purchaseRatePerPack,
                BigDecimal discountPercent,
                BigDecimal taxRatePercent,
                @Nullable BigDecimal printedLineTotal,
                BigDecimal expectedLineTotal,
                RowConfidenceStatus confidenceStatus,
                String matchReason,
                @Nullable Long matchedMedicineId,
                double matchConfidence,
                boolean createNewCatalogItem,
                List<CatalogMatchSuggestion> suggestedMedicines
        ) {
            this(rowKey, rawMedicineName, genericSaltGuess, dosageFormGuess, unitTypeGuess,
                    unitsPerPack, batchNumber, expiryDate, packQuantity, freePackQuantity,
                    mrpPerPack, purchaseRatePerPack, discountPercent, taxRatePercent,
                    printedLineTotal, expectedLineTotal, confidenceStatus, matchReason,
                    matchedMedicineId, matchConfidence, createNewCatalogItem, suggestedMedicines, null);
        }
    }

    public record InvoiceScanResponse(
            UUID scanId,
            String fileName,
            InvoiceScanLog.ExtractionEngine extractionEngine,
            @Nullable Long matchedSupplierId,
            @Nullable String supplierName,
            @Nullable String supplierInvoiceNumber,
            @Nullable LocalDate invoiceDate,
            @Nullable BigDecimal printedGrandTotal,
            BigDecimal computedGrandTotal,
            BigDecimal discrepancy,
            int itemsDetected,
            List<ScannedInvoiceLineDto> lineItems
    ) {}

    public record InvoiceScanLogDto(
            UUID id,
            String fileName,
            InvoiceScanLog.ExtractionEngine extractionEngine,
            int itemsDetected,
            InvoiceScanLog.ScanStatus status,
            @Nullable Long committedPurchaseId,
            String uploadedByUsername,
            @Nullable String errorMessage,
            Instant createdAt
    ) {}

    public record CommitScannedLineRequest(
            @Nullable Long existingMedicineId,
            boolean createNewCatalogItem,
            @Nullable @Size(max = 40) String sku,
            @Nullable @Size(max = 160) String brandName,
            @Nullable @Size(max = 200) String genericSalt,
            @Nullable @Size(max = 140) String manufacturer,
            @Nullable DosageForm dosageForm,
            @Nullable UnitType unitType,
            @Min(1) Integer unitsPerPack,
            @Nullable @DecimalMin("0.00") BigDecimal taxRatePercent,
            @Nullable DrugSchedule drugSchedule,
            @NotBlank @Size(max = 64) String batchNumber,
            @NotNull LocalDate expiryDate,
            @Min(0) int packQuantity,
            @Min(0) int freePackQuantity,
            @NotNull @DecimalMin("0.00") BigDecimal purchaseRatePerPack,
            @NotNull @DecimalMin("0.00") BigDecimal mrpPerPack
    ) {}

    public record CommitScannedPurchaseRequest(
            @Nullable UUID scanId,
            @Nullable Long supplierId,
            @Nullable @Size(max = 160) String createNewSupplierName,
            @NotBlank @Size(max = 80) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            @Nullable @Size(max = 400) String notes,
            @NotEmpty List<@Valid CommitScannedLineRequest> items,
            @Nullable @Size(max = 30) String paymentMode,
            @Nullable BigDecimal amountPaid,
            @Nullable Integer creditDays,
            @Nullable LocalDate dueDate,
            @Nullable @Size(max = 100) String paymentReference,
            @Nullable List<InventoryDtos.@Valid PurchasePaymentSplitRequest> paymentSplits
    ) {
        public CommitScannedPurchaseRequest(
                UUID scanId,
                Long supplierId,
                String createNewSupplierName,
                String invoiceNumber,
                LocalDate invoiceDate,
                String notes,
                List<CommitScannedLineRequest> items
        ) {
            this(scanId, supplierId, createNewSupplierName, invoiceNumber, invoiceDate, notes, items,
                    null, null, null, null, null, null);
        }

        public CommitScannedPurchaseRequest(
                @Nullable UUID scanId,
                @Nullable Long supplierId,
                @Nullable String createNewSupplierName,
                String invoiceNumber,
                LocalDate invoiceDate,
                @Nullable String notes,
                List<CommitScannedLineRequest> items,
                @Nullable String paymentMode,
                @Nullable BigDecimal amountPaid,
                @Nullable Integer creditDays,
                @Nullable LocalDate dueDate,
                @Nullable String paymentReference
        ) {
            this(scanId, supplierId, createNewSupplierName, invoiceNumber, invoiceDate, notes, items,
                    paymentMode, amountPaid, creditDays, dueDate, paymentReference, null);
        }
    }
}
