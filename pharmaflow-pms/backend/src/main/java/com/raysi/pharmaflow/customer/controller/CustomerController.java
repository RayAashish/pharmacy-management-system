package com.raysi.pharmaflow.customer.controller;

import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.service.CustomerService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    public List<CustomerDtos.CustomerDto> listCustomers(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable String sortBy,
            @RequestParam(required = false) @Nullable String sortDir,
            @RequestParam(required = false) @Nullable String filter
    ) {
        return customerService.listCustomers(q, sortBy, sortDir, filter);
    }

    @GetMapping("/deleted")
    public List<CustomerDtos.CustomerDto> listDeletedCustomers(@RequestParam(required = false) @Nullable String q) {
        return customerService.listDeletedCustomers(q);
    }

    @GetMapping("/{id}")
    public CustomerDtos.CustomerDto getCustomer(@PathVariable Long id) {
        return customerService.getCustomer(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerDtos.CustomerDto createCustomer(@Valid @RequestBody CustomerDtos.UpsertCustomerRequest request) {
        return customerService.createCustomer(request);
    }

    @PutMapping("/{id}")
    public CustomerDtos.CustomerDto updateCustomer(
            @PathVariable Long id,
            @Valid @RequestBody CustomerDtos.UpsertCustomerRequest request
    ) {
        return customerService.updateCustomer(id, request);
    }

    @DeleteMapping("/{id}")
    public CustomerDtos.CustomerDto deleteCustomer(
            @PathVariable Long id,
            @RequestParam(required = false) @Nullable String reason,
            @RequestParam(defaultValue = "false") boolean adminOverride,
            @RequestBody(required = false) CustomerDtos.@Nullable DeleteCustomerRequest body
    ) {
        CustomerDtos.DeleteCustomerRequest resolved = body != null
                ? body
                : new CustomerDtos.DeleteCustomerRequest(reason, adminOverride);
        return customerService.deleteCustomer(id, resolved);
    }

    @PostMapping("/{id}/restore")
    public CustomerDtos.CustomerDto restoreCustomer(@PathVariable Long id) {
        return customerService.restoreCustomer(id);
    }

    @GetMapping("/{id}/history")
    public List<CustomerDtos.CustomerRevisionDto> getCustomerHistory(@PathVariable Long id) {
        return customerService.getCustomerHistory(id);
    }

    @GetMapping("/{id}/repayments")
    public List<CustomerDtos.CustomerCreditPaymentDto> listRepayments(@PathVariable Long id) {
        return customerService.listRepayments(id);
    }

    @PostMapping("/{id}/repayments")
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerDtos.CustomerCreditPaymentDto recordRepayment(
            @PathVariable Long id,
            @Valid @RequestBody CustomerDtos.RecordCreditRepaymentRequest request
    ) {
        return customerService.recordCreditRepayment(id, request);
    }

    @GetMapping("/refills/due")
    public List<CustomerDtos.RefillAlertDto> listRefillAlerts(
            @RequestParam(defaultValue = "3") int windowDays,
            @RequestParam(defaultValue = "7") int overdueDays
    ) {
        return customerService.listRefillAlerts(windowDays, overdueDays);
    }

    @PostMapping("/refills/{billItemId}/remind")
    public CustomerDtos.RefillReminderResultDto recordRefillReminder(
            @PathVariable Long billItemId,
            @RequestBody(required = false) @Valid CustomerDtos.@Nullable RecordRefillReminderRequest request
    ) {
        return customerService.recordRefillReminder(billItemId, request);
    }

    @GetMapping("/refills/channels")
    public List<CustomerDtos.RefillChannelDto> listRefillChannels() {
        return customerService.listRefillChannels();
    }
}
