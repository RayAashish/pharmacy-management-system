package com.raysi.pharmaflow.customer.controller;

import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.service.CustomerService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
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
}
