package com.raysi.pharmaflow.customer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;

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
            @Nullable Instant lastTransactionAt
    ) {}

    public record UpsertCustomerRequest(
            @NotBlank @Size(max = 160) String name,
            @Nullable @Size(max = 40) String phone,
            @Nullable @Size(max = 300) String address,
            @Nullable @DecimalMin("0.00") BigDecimal creditLimit,
            @Nullable @Size(max = 1000) String chronicNotes
    ) {}

    public record RecordCreditRepaymentRequest(
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotBlank String paymentMode,
            @Nullable @Size(max = 80) String referenceNo,
            @Nullable @Size(max = 300) String notes
    ) {}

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
            Instant createdAt
    ) {}
}
