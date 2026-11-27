package com.raysi.pharmaflow.billing.controller;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.billing.service.BillingService;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/bills")
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @PostMapping("/finalize")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingDtos.SalesBillDto finalizeBill(@Valid @RequestBody BillingDtos.FinalizeBillRequest request) {
        return billingService.finalizeBill(request);
    }

    @PostMapping("/hold")
    public BillingDtos.SalesBillDto holdBill(@Valid @RequestBody BillingDtos.HoldBillRequest request) {
        return billingService.holdBill(request);
    }

    @GetMapping("/held")
    public List<BillingDtos.HeldBillSummaryDto> listHeldBills() {
        return billingService.listHeldBills();
    }

    @DeleteMapping("/held/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discardHeldBill(@PathVariable Long id) {
        billingService.discardHeldBill(id);
    }

    @GetMapping
    public List<BillingDtos.SalesBillDto> searchBills(
            @RequestParam(required = false) @Nullable BillStatus status,
            @RequestParam(required = false) @Nullable String q
    ) {
        return billingService.searchBills(status, q);
    }

    @GetMapping("/{id}")
    public BillingDtos.SalesBillDto getBill(@PathVariable Long id) {
        return billingService.getBill(id);
    }

    @PostMapping("/{id}/void")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public BillingDtos.SalesBillDto voidBill(
            @PathVariable Long id,
            @Valid @RequestBody BillingDtos.VoidBillRequest request
    ) {
        return billingService.voidBill(id, request);
    }
}
