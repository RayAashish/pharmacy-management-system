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

    List<CustomerDtos.CustomerDto> listDeletedCustomers(@Nullable String q);

    CustomerDtos.CustomerDto getCustomer(Long id);

    CustomerDtos.CustomerDto createCustomer(CustomerDtos.UpsertCustomerRequest request);

    CustomerDtos.CustomerDto updateCustomer(Long id, CustomerDtos.UpsertCustomerRequest request);

    CustomerDtos.CustomerDto deleteCustomer(Long id, CustomerDtos.@Nullable DeleteCustomerRequest request);

    CustomerDtos.CustomerDto restoreCustomer(Long id);

    List<CustomerDtos.CustomerRevisionDto> getCustomerHistory(Long id);

    int purgeExpiredSoftDeletedCustomers();

    @Nullable Long resolveOrCreateCustomer(
            @Nullable Long customerId,
            @Nullable String customerName,
            @Nullable String customerPhone
    );

    void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount);

    void applyCreditSaleCharge(Long customerId, BigDecimal creditAmount, @Nullable String invoiceNumber);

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

    List<CustomerDtos.RefillAlertDto> listRefillAlerts(int windowDays, int overdueDays);

    CustomerDtos.RefillReminderResultDto recordRefillReminder(
            Long billItemId,
            CustomerDtos.@Nullable RecordRefillReminderRequest request
    );

    List<CustomerDtos.RefillChannelDto> listRefillChannels();
}
