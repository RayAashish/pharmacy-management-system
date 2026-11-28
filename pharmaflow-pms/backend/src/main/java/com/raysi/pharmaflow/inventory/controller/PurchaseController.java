package com.raysi.pharmaflow.inventory.controller;

import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.ocr.InvoiceOcrDtos;
import com.raysi.pharmaflow.inventory.ocr.PurchaseScannerService;
import com.raysi.pharmaflow.inventory.service.InventoryService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class PurchaseController {

    private final InventoryService inventoryService;
    private final PurchaseScannerService purchaseScannerService;

    public PurchaseController(
            InventoryService inventoryService,
            PurchaseScannerService purchaseScannerService
    ) {
        this.inventoryService = inventoryService;
        this.purchaseScannerService = purchaseScannerService;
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

    @GetMapping("/purchases/scanner-status")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InvoiceOcrDtos.ScannerStatusDto scannerStatus() {
        return purchaseScannerService.getScannerStatus();
    }

    @GetMapping("/purchases/scan-logs")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public List<InvoiceOcrDtos.InvoiceScanLogDto> recentScans() {
        return purchaseScannerService.listRecentScans();
    }

    @PostMapping(value = "/purchases/scan-invoice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InvoiceOcrDtos.InvoiceScanResponse scanInvoice(@RequestParam("file") MultipartFile file) {
        return purchaseScannerService.scanInvoice(file);
    }

    @PostMapping("/purchases/commit-scanned")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.PurchaseInvoiceDto commitScanned(
            @Valid @RequestBody InvoiceOcrDtos.CommitScannedPurchaseRequest request
    ) {
        return purchaseScannerService.commitScannedPurchase(request);
    }
}
