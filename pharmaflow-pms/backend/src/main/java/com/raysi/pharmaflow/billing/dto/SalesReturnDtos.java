package com.raysi.pharmaflow.billing.dto;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import jakarta.validation.Valid;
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

public final class SalesReturnDtos {

    private SalesReturnDtos() {}

    public record CreateSalesReturnLineRequest(
            @Nullable Long originalBillItemId,
            @NotNull Long itemId,
            @NotNull Long batchId,
            @Min(1) long returnedBaseUnits,
            @NotBlank String stockDisposition
    ) {}

    public record CreateSalesReturnRequest(
            @Nullable Long originalBillId,
            @Nullable Long customerId,
            @Nullable @Size(max = 160) String customerName,
            @Nullable @Size(max = 40) String customerPhone,
            @NotBlank String returnReason,
            @NotBlank String refundMode,
            @Nullable @Size(max = 20) String supervisorPin,
            @Nullable @Size(max = 500) String notes,
            @NotEmpty List<@Valid CreateSalesReturnLineRequest> items
    ) {}

    public record SalesReturnItemDto(
            Long id,
            @Nullable Long originalBillItemId,
            Long itemId,
            Long batchId,
            String brandName,
            String genericSalt,
            String batchNumber,
            @Nullable LocalDate expiryDate,
            int unitsPerPack,
            long returnedBaseUnits,
            String unitsDisplay,
            BigDecimal unitPriceAtSale,
            BigDecimal discountReversed,
            BigDecimal taxRatePercent,
            BigDecimal taxRefund,
            BigDecimal lineRefundAmount,
            String stockDisposition
    ) {}

    public record SalesReturnDto(
            Long id,
            String returnNumber,
            @Nullable Long originalBillId,
            @Nullable String originalInvoiceNumber,
            Long terminalId,
            String terminalCode,
            String terminalDisplayName,
            Long processedByUserId,
            String processedByUsername,
            @Nullable Long customerId,
            String customerName,
            String customerPhone,
            String returnReason,
            String refundMode,
            BigDecimal subtotalRefund,
            BigDecimal discountReversed,
            BigDecimal taxRefund,
            BigDecimal netRefundAmount,
            @Nullable String supervisorApprovedBy,
            String notes,
            Instant createdAt,
            List<SalesReturnItemDto> items,
            TenantDtos.StoreSettingsDto storeSettings
    ) {}
}
