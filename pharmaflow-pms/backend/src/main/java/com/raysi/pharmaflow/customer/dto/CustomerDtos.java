package com.raysi.pharmaflow.customer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CustomerDtos {

    private CustomerDtos() {}

    public record CustomerDto(
            Long id,
            String name,
            String phone,
            String address,
            BigDecimal creditBalance,
            BigDecimal creditLimit,
            String chronicNotes,
            boolean active,
            Instant createdAt,
            Instant updatedAt,
            @Nullable Instant lastTransactionAt,
            @Nullable Instant deletedAt,
            @Nullable Instant purgeAfter,
            @Nullable String deletedByUsername,
            @Nullable String deletionReason,
            @Nullable Long daysUntilPurge,
            String phoneCountryCode,
            @Nullable String idDocumentType,
            @Nullable String idDocumentNumber
    ) {
        public CustomerDto(
                Long id,
                String name,
                String phone,
                String address,
                BigDecimal creditBalance,
                BigDecimal creditLimit,
                String chronicNotes,
                boolean active,
                Instant createdAt,
                Instant updatedAt,
                @Nullable Instant lastTransactionAt
        ) {
            this(
                    id, name, phone, address, creditBalance, creditLimit, chronicNotes, active,
                    createdAt, updatedAt, lastTransactionAt, null, null, null, null, null,
                    "+977", null, null
            );
        }
    }

    public record UpsertCustomerRequest(
            @NotBlank @Size(max = 160) String name,
            @Nullable @Size(max = 40) String phone,
            @Nullable @Size(max = 300) String address,
            @Nullable @DecimalMin("0.00") BigDecimal creditLimit,
            @Nullable @Size(max = 1000) String chronicNotes,
            @Nullable @Size(max = 16) String phoneCountryCode,
            @Nullable @Size(max = 80) String idDocumentType,
            @Nullable @Size(max = 100) String idDocumentNumber
    ) {
        public UpsertCustomerRequest(
                String name,
                @Nullable String phone,
                @Nullable String address,
                @Nullable BigDecimal creditLimit,
                @Nullable String chronicNotes
        ) {
            this(name, phone, address, creditLimit, chronicNotes, "+977", null, null);
        }
    }

    public record DeleteCustomerRequest(
            @Nullable @Size(max = 300) String reason,
            boolean adminOverride,
            @Nullable @Size(max = 160) String currentPassword
    ) {
        public DeleteCustomerRequest(@Nullable String reason, boolean adminOverride) {
            this(reason, adminOverride, null);
        }
    }

    public record CustomerFieldDiffDto(
            String field,
            String label,
            String oldValue,
            String newValue
    ) {}

    public record CustomerRevisionDto(
            Long id,
            Long customerId,
            String actionType,
            @Nullable Long changedByUserId,
            String changedByUsername,
            Map<String, Object> previousSnapshot,
            @Nullable Map<String, Object> newSnapshot,
            List<CustomerFieldDiffDto> fieldDiffs,
            String changeSummary,
            Instant changedAt
    ) {}

    public record CustomerPaymentSplitItem(
            @NotBlank @Size(max = 32) String paymentMode,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @Nullable @Size(max = 120) String referenceNo,
            @Nullable LocalDate chequeDate,
            @Nullable @Size(max = 300) String notes
    ) {}

    public record RecordCreditRepaymentRequest(
            @Nullable @DecimalMin("0.01") BigDecimal amount,
            @Nullable String paymentMode,
            @Nullable @Size(max = 80) String referenceNo,
            @Nullable @Size(max = 300) String notes,
            @Nullable List<@jakarta.validation.Valid CustomerPaymentSplitItem> paymentSplits
    ) {
        public RecordCreditRepaymentRequest(
                BigDecimal amount,
                String paymentMode,
                @Nullable String referenceNo,
                @Nullable String notes
        ) {
            this(amount, paymentMode, referenceNo, notes, null);
        }
    }

    public record CustomerCreditPaymentDto(
            Long id,
            Long customerId,
            String customerName,
            BigDecimal amount,
            String paymentMode,
            String referenceNo,
            String notes,
            String receivedBy,
            @Nullable Long terminalId,
            String terminalCode,
            String terminalDisplayName,
            Instant createdAt,
            String transactionType,
            @Nullable UUID settlementGroupId,
            @Nullable LocalDate chequeDate,
            List<CustomerCreditPaymentDto> splitEntries
    ) {
        public CustomerCreditPaymentDto(
                Long id,
                Long customerId,
                String customerName,
                BigDecimal amount,
                String paymentMode,
                String referenceNo,
                String notes,
                String receivedBy,
                @Nullable Long terminalId,
                String terminalCode,
                String terminalDisplayName,
                Instant createdAt
        ) {
            this(id, customerId, customerName, amount, paymentMode, referenceNo, notes,
                    receivedBy, terminalId, terminalCode, terminalDisplayName, createdAt, "REPAYMENT",
                    null, null, List.of());
        }

        public CustomerCreditPaymentDto(
                Long id,
                Long customerId,
                String customerName,
                BigDecimal amount,
                String paymentMode,
                String referenceNo,
                String notes,
                String receivedBy,
                @Nullable Long terminalId,
                String terminalCode,
                String terminalDisplayName,
                Instant createdAt,
                String transactionType
        ) {
            this(id, customerId, customerName, amount, paymentMode, referenceNo, notes,
                    receivedBy, terminalId, terminalCode, terminalDisplayName, createdAt, transactionType,
                    null, null, List.of());
        }
    }

    public record RefillAlertDto(
            Long billItemId,
            Long billId,
            String invoiceNumber,
            LocalDate saleDate,
            @Nullable Long customerId,
            String customerName,
            String customerPhone,
            Long itemId,
            String medicineName,
            String quantityDisplay,
            int courseDays,
            LocalDate expectedRefillDate,
            long daysUntilDue,
            @Nullable Instant lastRemindedAt,
            boolean remindedToday,
            String defaultWhatsappMessage,
            @Nullable String whatsappUrl
    ) {}

    public record RecordRefillReminderRequest(
            @Nullable String channel,
            @Nullable @Size(max = 1000) String messageText
    ) {}

    public record RefillReminderResultDto(
            Long billItemId,
            String channel,
            String status,
            Instant remindedAt,
            @Nullable String whatsappUrl,
            String message
    ) {}

    public record RefillChannelDto(
            String channelCode,
            String displayName,
            boolean activeNow,
            boolean automated,
            String statusLabel,
            String description
    ) {}
}
