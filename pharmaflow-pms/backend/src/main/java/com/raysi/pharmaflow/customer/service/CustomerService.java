package com.raysi.pharmaflow.customer.service;

import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CustomerService {

    List<CustomerDtos.CustomerDto> listCustomers(@Nullable String q);

    List<CustomerDtos.CustomerDto> listCustomers(
            @Nullable String q,
            @Nullable String sortBy,
            @Nullable String sortDir,
            @Nullable String filter
    );

    CustomerDtos.CustomerDto getCustomer(Long id);

    CustomerDtos.CustomerDto createCustomer(CustomerDtos.UpsertCustomerRequest request);

    CustomerDtos.CustomerDto updateCustomer(Long id, CustomerDtos.UpsertCustomerRequest request);

    @Nullable Long resolveOrCreateCustomer(
            @Nullable Long customerId,
            @Nullable String customerName,
            @Nullable String customerPhone
    );

    void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount);

    void applyCreditNoteRefund(Long customerId, BigDecimal refundCreditAmount);

    CustomerDtos.CustomerCreditPaymentDto recordCreditRepayment(
            Long customerId,
            CustomerDtos.RecordCreditRepaymentRequest request
    );

    List<CustomerDtos.CustomerCreditPaymentDto> listRepayments(Long customerId);

    BigDecimal sumCashRepaymentsForTerminalBetween(
            UUID tenantId,
            Long terminalId,
            String terminalCode,
            Instant start,
            Instant end
    );
}
