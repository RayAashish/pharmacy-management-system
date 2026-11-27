package com.raysi.pharmaflow.billing.dto;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;

public final class ShiftDtos {

    private ShiftDtos() {}

    public record OpenShiftRequest(
            @NotNull @DecimalMin("0.00") BigDecimal openingCashFloat,
            @Nullable @Size(max = 400) String notes
    ) {}

    public record CloseShiftRequest(
            @NotNull @DecimalMin("0.00") BigDecimal countedCash,
            @Nullable @Size(max = 400) String notes
    ) {}

    public record CounterShiftDto(
            Long id,
            String shiftNumber,
            Long terminalId,
            String terminalCode,
            String terminalDisplayName,
            String openedByUsername,
            @Nullable String closedByUsername,
            String status,
            BigDecimal openingCashFloat,
            BigDecimal expectedCash,
            @Nullable BigDecimal countedCash,
            @Nullable BigDecimal cashVariance,
            BigDecimal cashSalesTotal,
            BigDecimal qrSalesTotal,
            BigDecimal cardSalesTotal,
            BigDecimal creditSalesTotal,
            BigDecimal cashRefundsTotal,
            BigDecimal creditRepaymentsCashTotal,
            String notes,
            Instant openedAt,
            @Nullable Instant closedAt,
            TenantDtos.StoreSettingsDto storeSettings
    ) {}

    public record ActiveShiftStatusDto(
            boolean hasOpenShift,
            @Nullable CounterShiftDto activeShift,
            TenantDtos.TerminalDto currentTerminal,
            TenantDtos.StoreSettingsDto storeSettings
    ) {}
}
