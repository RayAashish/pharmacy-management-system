package com.raysi.pharmaflow.billing.controller;

import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.billing.service.BillingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerLedgerController {

    private final BillingService billingService;

    public CustomerLedgerController(BillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/{id}/ledger")
    public BillingDtos.CustomerLedgerDto getCustomerLedger(@PathVariable Long id) {
        return billingService.getCustomerLedger(id);
    }

    @GetMapping("/{id}/last-rx")
    public BillingDtos.LastCustomerRxDto getLastCustomerRx(@PathVariable Long id) {
        return billingService.getLastCustomerRx(id);
    }
}
