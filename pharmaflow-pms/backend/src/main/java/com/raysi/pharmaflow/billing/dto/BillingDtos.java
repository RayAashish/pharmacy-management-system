package com.raysi.pharmaflow.billing.dto;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.PaymentMode;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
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

public final class BillingDtos {

    private BillingDtos() {}

    public record BillLineRequest(
            @NotNull Long itemId,
            @Nullable Long requestedBatchId,
            @NotNull SellUnitMode sellUnitMode,
            @Min(1) int quantity,
            @Nullable @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal discountPercent,
            @Nullable @Min(1) Integer courseDays
    ) {
        public BillLineRequest(
                Long itemId,
                @Nullable Long requestedBatchId,
                SellUnitMode sellUnitMode,
                int quantity,
                @Nullable BigDecimal discountPercent
        ) {
            this(itemId, requestedBatchId, sellUnitMode, quantity, discountPercent, null);
        }
    }

    public record PaymentSplitRequest(
            @NotNull PaymentMode paymentMode,
            @NotNull @DecimalMin("0.00") BigDecimal amount,
            @Nullable @Size(max = 80) String referenceNo,
            @Nullable @Size(max = 8) String tenderCurrency,
            @Nullable @DecimalMin("0.00") BigDecimal tenderAmount,
            @Nullable @DecimalMin("0.0001") BigDecimal exchangeRateApplied
    ) {
        public PaymentSplitRequest(
                PaymentMode paymentMode,
                BigDecimal amount,
                @Nullable String referenceNo
        ) {
            this(paymentMode, amount, referenceNo, null, null, null);
        }
    }

    public record HoldBillRequest(
            @Nullable Long heldBillId,
            @Nullable @Size(max = 160) String customerName,
            @Nullable @Size(max = 40) String customerPhone,
            @Nullable @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal billDiscountPercent,
            @Nullable @Size(max = 120) String holdLabel,
            @Nullable @Size(max = 400) String notes,
            ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
            @NotEmpty List<@Valid BillLineRequest> items,
            @Nullable Long customerId
    ) {
        public HoldBillRequest(
                @Nullable Long heldBillId,
                @Nullable String customerName,
                @Nullable String customerPhone,
                @Nullable BigDecimal billDiscountPercent,
                @Nullable String holdLabel,
                @Nullable String notes,
                ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
                List<BillLineRequest> items
        ) {
            this(heldBillId, customerName, customerPhone, billDiscountPercent, holdLabel, notes, controlledPatientDetails, items, null);
        }
    }

    public record FinalizeBillRequest(
            @Nullable Long heldBillId,
            @Nullable @Size(max = 160) String customerName,
            @Nullable @Size(max = 40) String customerPhone,
            @Nullable @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal billDiscountPercent,
            @Nullable @Size(max = 400) String notes,
            ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
            @NotEmpty List<@Valid BillLineRequest> items,
            @NotEmpty List<@Valid PaymentSplitRequest> payments,
            @Nullable Long customerId,
            @Nullable @Size(max = 8) String changeCurrency
    ) {
        public FinalizeBillRequest(
                @Nullable Long heldBillId,
                @Nullable String customerName,
                @Nullable String customerPhone,
                @Nullable BigDecimal billDiscountPercent,
                @Nullable String notes,
                ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
                List<BillLineRequest> items,
                List<PaymentSplitRequest> payments
        ) {
            this(heldBillId, customerName, customerPhone, billDiscountPercent, notes, controlledPatientDetails, items, payments, null, null);
        }

        public FinalizeBillRequest(
                @Nullable Long heldBillId,
                @Nullable String customerName,
                @Nullable String customerPhone,
                @Nullable BigDecimal billDiscountPercent,
                @Nullable String notes,
                ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
                List<BillLineRequest> items,
                List<PaymentSplitRequest> payments,
                @Nullable Long customerId
        ) {
            this(heldBillId, customerName, customerPhone, billDiscountPercent, notes, controlledPatientDetails, items, payments, customerId, null);
        }
    }

    public record VoidBillRequest(
            @NotBlank @Size(min = 3, max = 400) String voidReason
    ) {}

    public record SalesBillItemDto(
            Long id,
            Long itemId,
            @Nullable Long batchId,
            @Nullable Long requestedBatchId,
            String itemBrandName,
            String itemGenericSalt,
            DosageForm dosageForm,
            UnitType unitType,
            DrugSchedule drugSchedule,
            @Nullable String batchNumber,
            @Nullable LocalDate expiryDate,
            SellUnitMode sellUnitMode,
            int quantity,
            int unitsPerPack,
            long baseUnitsDeducted,
            long returnedBaseUnits,
            long remainingReturnableBaseUnits,
            BigDecimal unitMrpPerPack,
            BigDecimal lineGrossAmount,
            BigDecimal discountPercent,
            BigDecimal discountAmount,
            BigDecimal taxableAmount,
            BigDecimal taxRatePercent,
            BigDecimal taxAmount,
            BigDecimal lineTotal,
            @Nullable Integer courseDays,
            @Nullable LocalDate expectedRefillDate,
            @Nullable Instant lastRemindedAt
    ) {
        public SalesBillItemDto(
                Long id,
                Long itemId,
                @Nullable Long batchId,
                @Nullable Long requestedBatchId,
                String itemBrandName,
                String itemGenericSalt,
                DosageForm dosageForm,
                UnitType unitType,
                DrugSchedule drugSchedule,
                @Nullable String batchNumber,
                @Nullable LocalDate expiryDate,
                SellUnitMode sellUnitMode,
                int quantity,
                int unitsPerPack,
                long baseUnitsDeducted,
                long returnedBaseUnits,
                long remainingReturnableBaseUnits,
                BigDecimal unitMrpPerPack,
                BigDecimal lineGrossAmount,
                BigDecimal discountPercent,
                BigDecimal discountAmount,
                BigDecimal taxableAmount,
                BigDecimal taxRatePercent,
                BigDecimal taxAmount,
                BigDecimal lineTotal
        ) {
            this(
                    id, itemId, batchId, requestedBatchId, itemBrandName, itemGenericSalt,
                    dosageForm, unitType, drugSchedule, batchNumber, expiryDate, sellUnitMode,
                    quantity, unitsPerPack, baseUnitsDeducted, returnedBaseUnits,
                    remainingReturnableBaseUnits, unitMrpPerPack, lineGrossAmount,
                    discountPercent, discountAmount, taxableAmount, taxRatePercent, taxAmount,
                    lineTotal, null, null, null
            );
        }
    }

    public record BillPaymentDto(
            Long id,
            PaymentMode paymentMode,
            BigDecimal amount,
            String referenceNo,
            String tenderCurrency,
            BigDecimal tenderAmount,
            BigDecimal exchangeRateApplied,
            BigDecimal changeGivenAmount,
            String changeGivenCurrency
    ) {
        public BillPaymentDto(
                Long id,
                PaymentMode paymentMode,
                BigDecimal amount,
                String referenceNo
        ) {
            this(id, paymentMode, amount, referenceNo, "NPR", amount, BigDecimal.ONE, BigDecimal.ZERO, "NPR");
        }
    }

    public record SalesBillDto(
            Long id,
            @Nullable String invoiceNumber,
            BillStatus status,
            @Nullable Long terminalId,
            String terminalCode,
            String terminalDisplayName,
            String cashierUsername,
            @Nullable Long customerId,
            String customerName,
            String customerPhone,
            BigDecimal subtotalAmount,
            BigDecimal lineDiscountTotal,
            BigDecimal billDiscountPercent,
            BigDecimal billDiscountAmount,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal grandTotal,
            BigDecimal paidAmount,
            BigDecimal changeAmount,
            @Nullable String holdLabel,
            String notes,
            ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
            @Nullable String voidReason,
            @Nullable String voidedBy,
            @Nullable Instant voidedAt,
            @Nullable Instant finalizedAt,
            Instant createdAt,
            List<SalesBillItemDto> items,
            List<BillPaymentDto> payments,
            TenantDtos.StoreSettingsDto storeSettings,
            String changeGivenCurrency,
            BigDecimal changeGivenAmount
    ) {
        public SalesBillDto(
                Long id,
                @Nullable String invoiceNumber,
                BillStatus status,
                @Nullable Long terminalId,
                String terminalCode,
                String terminalDisplayName,
                String cashierUsername,
                @Nullable Long customerId,
                String customerName,
                String customerPhone,
                BigDecimal subtotalAmount,
                BigDecimal lineDiscountTotal,
                BigDecimal billDiscountPercent,
                BigDecimal billDiscountAmount,
                BigDecimal taxableAmount,
                BigDecimal taxAmount,
                BigDecimal grandTotal,
                BigDecimal paidAmount,
                BigDecimal changeAmount,
                @Nullable String holdLabel,
                String notes,
                ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
                @Nullable String voidReason,
                @Nullable String voidedBy,
                @Nullable Instant voidedAt,
                @Nullable Instant finalizedAt,
                Instant createdAt,
                List<SalesBillItemDto> items,
                List<BillPaymentDto> payments,
                TenantDtos.StoreSettingsDto storeSettings
        ) {
            this(id, invoiceNumber, status, terminalId, terminalCode, terminalDisplayName, cashierUsername,
                    customerId, customerName, customerPhone, subtotalAmount, lineDiscountTotal, billDiscountPercent,
                    billDiscountAmount, taxableAmount, taxAmount, grandTotal, paidAmount, changeAmount,
                    holdLabel, notes, controlledPatientDetails, voidReason, voidedBy, voidedAt, finalizedAt,
                    createdAt, items, payments, storeSettings, "NPR", changeAmount);
        }
    }

    public record HeldBillSummaryDto(
            Long id,
            String holdLabel,
            String customerName,
            String customerPhone,
            String terminalCode,
            String cashierUsername,
            int lineCount,
            BigDecimal estimatedTotal,
            Instant updatedAt
    ) {}

    public record CustomerInvoiceSummaryDto(
            Long invoiceId,
            @Nullable String invoiceNumber,
            @Nullable Instant billedAt,
            String itemSummary,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            BigDecimal balanceDue,
            String paymentStatus,
            String terminalDisplayName
    ) {}

    public record CustomerInvoicePageDto(
            List<CustomerInvoiceSummaryDto> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasNext
    ) {}

    public record CustomerLedgerDto(
            CustomerDtos.CustomerDto customer,
            List<SalesBillDto> invoices,
            List<CustomerDtos.CustomerCreditPaymentDto> repayments,
            List<SalesReturnDtos.SalesReturnDto> returns,
            long totalInvoiceCount
    ) {
        public CustomerLedgerDto(
                CustomerDtos.CustomerDto customer,
                List<SalesBillDto> invoices,
                List<CustomerDtos.CustomerCreditPaymentDto> repayments,
                List<SalesReturnDtos.SalesReturnDto> returns
        ) {
            this(customer, invoices, repayments, returns, invoices.size());
        }
    }

    public record LastRxLineDto(
            Long itemId,
            String brandName,
            String genericSalt,
            SellUnitMode sellUnitMode,
            int quantity,
            long requestedBaseUnits
    ) {}

    public record LastCustomerRxDto(
            Long customerId,
            String customerName,
            @Nullable String sourceInvoiceNumber,
            @Nullable Instant sourceFinalizedAt,
            ComplianceDtos.@Nullable ControlledPatientDetails controlledPatientDetails,
            List<LastRxLineDto> lines
    ) {}
}
