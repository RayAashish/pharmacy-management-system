package com.raysi.pharmaflow.inventory.controller;

import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import com.raysi.pharmaflow.inventory.model.StockFilter;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/pos-search")
    public List<InventoryDtos.PosSearchItemDto> posSearch(@RequestParam(required = false) @Nullable String q) {
        return inventoryService.searchPosCatalog(q);
    }

    @GetMapping("/substitutes")
    public List<InventoryDtos.PosSearchItemDto> genericSubstitutes(@RequestParam Long itemId) {
        return inventoryService.findGenericSubstitutes(itemId);
    }

    @GetMapping("/quarantine")
    public List<InventoryDtos.QuarantineStockLogDto> listQuarantine(@RequestParam(required = false) @Nullable String status) {
        return inventoryService.listQuarantineLogs(status);
    }

    @PostMapping("/quarantine")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.QuarantineStockLogDto recordQuarantine(
            @Valid @RequestBody InventoryDtos.CreateQuarantineRequest request
    ) {
        return inventoryService.recordManualQuarantine(request);
    }

    @GetMapping
    public List<InventoryDtos.InventoryItemSummaryDto> listInventory(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable StockFilter filter,
            @RequestParam(required = false) @Nullable DosageForm dosageForm
    ) {
        return inventoryService.listInventory(q, filter, dosageForm);
    }

    @GetMapping("/adjustments")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public List<InventoryDtos.StockAdjustmentDto> listAdjustments() {
        return inventoryService.listAdjustments();
    }

    @PostMapping("/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.StockAdjustmentDto adjustStock(@Valid @RequestBody InventoryDtos.StockAdjustmentRequest request) {
        return inventoryService.adjustStock(request);
    }

    @PutMapping("/batches/{batchId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public InventoryDtos.StockBatchDto updateBatch(
            @PathVariable Long batchId,
            @Valid @RequestBody InventoryDtos.UpdateBatchRequest request
    ) {
        return inventoryService.updateBatch(batchId, request);
    }

    @GetMapping("/latest-purchase-rates")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public java.util.Map<Long, java.math.BigDecimal> latestPurchaseRates() {
        return inventoryService.getLatestPurchaseRates();
    }
}
