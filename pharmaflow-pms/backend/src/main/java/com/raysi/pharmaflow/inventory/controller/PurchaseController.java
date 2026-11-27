package com.raysi.pharmaflow.inventory.controller;

import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.service.InventoryService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class PurchaseController {

    private final InventoryService inventoryService;

    public PurchaseController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/suppliers")
    public List<InventoryDtos.SupplierDto> listSuppliers() {
        return inventoryService.listSuppliers();
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.SupplierDto createSupplier(@Valid @RequestBody InventoryDtos.CreateSupplierRequest request) {
        return inventoryService.createSupplier(request);
    }

    @GetMapping("/purchases")
    public List<InventoryDtos.PurchaseInvoiceDto> listPurchases() {
        return inventoryService.listPurchaseInvoices();
    }

    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.PurchaseInvoiceDto recordPurchase(
            @Valid @RequestBody InventoryDtos.CreatePurchaseInvoiceRequest request
    ) {
        return inventoryService.recordPurchase(request);
    }

    @GetMapping("/purchases/returns")
    public List<InventoryDtos.SupplierReturnDto> listSupplierReturns() {
        return inventoryService.listSupplierReturns();
    }

    @PostMapping("/purchases/returns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.SupplierReturnDto createSupplierReturn(
            @Valid @RequestBody InventoryDtos.CreateSupplierReturnRequest request
    ) {
        return inventoryService.createSupplierReturn(request);
    }
}
