package com.raysi.pharmaflow.inventory.service;

import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.model.StockFilter;

import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.UnitType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface InventoryService {

    List<InventoryDtos.PosSearchItemDto> searchPosCatalog(@Nullable String q);

    List<InventoryDtos.InventoryItemSummaryDto> listInventory(
            @Nullable String q,
            @Nullable StockFilter filter,
            @Nullable DosageForm dosageForm
    );

    List<InventoryDtos.SupplierDto> listSuppliers();

    InventoryDtos.SupplierDto createSupplier(InventoryDtos.CreateSupplierRequest request);

    List<InventoryDtos.PurchaseInvoiceDto> listPurchaseInvoices();

    InventoryDtos.PurchaseInvoiceDto recordPurchase(InventoryDtos.CreatePurchaseInvoiceRequest request);

    InventoryDtos.StockAdjustmentDto adjustStock(InventoryDtos.StockAdjustmentRequest request);

    List<InventoryDtos.StockAdjustmentDto> listAdjustments();

    List<InventoryDtos.AllocatedBatchSlice> allocateForSale(List<InventoryDtos.BatchAllocationRequest> requests);

    void restoreStockForVoid(List<InventoryDtos.BatchRestoreRequest> restores);

    static String formatStockDisplay(long baseUnits, int unitsPerPack, DosageForm dosageForm, UnitType unitType) {
        String packSingular = switch (unitType) {
            case STRIP -> "Strip";
            case BOTTLE -> "Bottle";
            case BOX -> "Box";
            case PIECE -> "Piece";
        };
        String packPlural = switch (unitType) {
            case STRIP -> "Strips";
            case BOTTLE -> "Bottles";
            case BOX -> "Boxes";
            case PIECE -> "Pieces";
        };
        if (unitsPerPack <= 1) {
            return baseUnits + " " + (baseUnits == 1 ? packSingular : packPlural);
        }
        long packs = baseUnits / unitsPerPack;
        long loose = baseUnits % unitsPerPack;
        String looseSingular = switch (dosageForm) {
            case TABLET -> "Tab";
            case CAPSULE -> "Cap";
            default -> "Unit";
        };
        String loosePlural = switch (dosageForm) {
            case TABLET -> "Tabs";
            case CAPSULE -> "Caps";
            default -> "Units";
        };
        if (packs > 0 && loose > 0) {
            return packs + " " + (packs == 1 ? packSingular : packPlural)
                    + " + " + loose + " " + (loose == 1 ? looseSingular : loosePlural);
        }
        if (packs > 0) {
            return packs + " " + (packs == 1 ? packSingular : packPlural);
        }
        return loose + " " + (loose == 1 ? looseSingular : loosePlural);
    }
}
