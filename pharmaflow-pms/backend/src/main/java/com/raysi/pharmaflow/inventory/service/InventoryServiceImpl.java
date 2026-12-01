package com.raysi.pharmaflow.inventory.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.ConcurrencyConflictException;
import com.raysi.pharmaflow.common.exception.InsufficientStockException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.service.UniversalRevisionService;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.model.AdjustmentType;
import com.raysi.pharmaflow.inventory.model.ExpiryStatus;
import com.raysi.pharmaflow.inventory.model.PurchaseInvoice;
import com.raysi.pharmaflow.inventory.model.PurchaseItem;
import com.raysi.pharmaflow.inventory.model.QuarantineStockLog;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import com.raysi.pharmaflow.inventory.model.StockAdjustment;
import com.raysi.pharmaflow.inventory.model.StockBatch;
import com.raysi.pharmaflow.inventory.model.StockFilter;
import com.raysi.pharmaflow.inventory.model.Supplier;
import com.raysi.pharmaflow.inventory.model.SupplierReturn;
import com.raysi.pharmaflow.inventory.model.SupplierReturnItem;
import com.raysi.pharmaflow.inventory.repository.PurchaseInvoiceRepository;
import com.raysi.pharmaflow.inventory.repository.QuarantineStockLogRepository;
import com.raysi.pharmaflow.inventory.repository.StockAdjustmentRepository;
import com.raysi.pharmaflow.inventory.repository.StockBatchRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierReturnRepository;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class InventoryServiceImpl implements InventoryService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int MAX_PURCHASE_OPTIMISTIC_RETRIES = 4;

    private final CatalogService catalogService;
    private final SupplierRepository supplierRepository;
    private final StockBatchRepository stockBatchRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final StockAdjustmentRepository stockAdjustmentRepository;
    private final QuarantineStockLogRepository quarantineStockLogRepository;
    private final SupplierReturnRepository supplierReturnRepository;
    private final SupplierPayablesService supplierPayablesService;
    private final TenantService tenantService;
    private final UniversalRevisionService revisionService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public InventoryServiceImpl(
            CatalogService catalogService,
            SupplierRepository supplierRepository,
            StockBatchRepository stockBatchRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            StockAdjustmentRepository stockAdjustmentRepository,
            QuarantineStockLogRepository quarantineStockLogRepository,
            SupplierReturnRepository supplierReturnRepository,
            SupplierPayablesService supplierPayablesService,
            TenantService tenantService,
            UniversalRevisionService revisionService,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate
    ) {
        this.catalogService = catalogService;
        this.supplierRepository = supplierRepository;
        this.stockBatchRepository = stockBatchRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.stockAdjustmentRepository = stockAdjustmentRepository;
        this.quarantineStockLogRepository = quarantineStockLogRepository;
        this.supplierReturnRepository = supplierReturnRepository;
        this.supplierPayablesService = supplierPayablesService;
        this.tenantService = tenantService;
        this.revisionService = revisionService;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.PosSearchItemDto> searchPosCatalog(@Nullable String q) {
        List<CatalogDtos.MedicineItemDto> medicines = catalogService.searchMedicines(q, null, null, false);
        return buildPosSearchItems(medicines);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.PosSearchItemDto> findGenericSubstitutes(Long itemId) {
        List<CatalogDtos.MedicineItemDto> equivalents = catalogService.findEquivalentMedicines(itemId);
        return buildPosSearchItems(equivalents).stream()
                .filter(pos -> pos.totalAvailableBaseUnits() > 0 && !pos.validBatches().isEmpty())
                .sorted(Comparator
                        .comparing((InventoryDtos.PosSearchItemDto p) ->
                                p.estimatedMarginPercent() != null ? p.estimatedMarginPercent() : BigDecimal.ZERO)
                        .reversed()
                        .thenComparing(p -> p.validBatches().getFirst().expiryDate()))
                .toList();
    }

    private List<InventoryDtos.PosSearchItemDto> buildPosSearchItems(List<CatalogDtos.MedicineItemDto> medicines) {
        if (medicines.isEmpty()) {
            return List.of();
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        List<Long> itemIds = medicines.stream().map(CatalogDtos.MedicineItemDto::id).toList();
        Map<Long, List<StockBatch>> batchesByItem = stockBatchRepository
                .findByTenantIdAndItemIdInOrderByExpiryDateAscIdAsc(tenantId, itemIds)
                .stream()
                .collect(Collectors.groupingBy(StockBatch::getItemId));

        LocalDate today = LocalDate.now();
        return medicines.stream().map(item -> {
            List<StockBatch> rawBatches = batchesByItem.getOrDefault(item.id(), List.of());
            List<InventoryDtos.StockBatchDto> validDtos = rawBatches.stream()
                    .filter(b -> b.getExpiryDate().isAfter(today) && b.getBaseUnitsAvailable() > 0)
                    .map(b -> toBatchDto(b, item, today))
                    .toList();
            long totalAvailable = validDtos.stream().mapToLong(InventoryDtos.StockBatchDto::baseUnitsAvailable).sum();
            boolean nearExpiryWarning = validDtos.stream()
                    .anyMatch(b -> b.expiryStatus() == ExpiryStatus.NEAR_EXPIRY);
            BigDecimal estimatedMargin = computeBatchMarginPercent(validDtos.isEmpty() ? null : validDtos.getFirst());
            return new InventoryDtos.PosSearchItemDto(
                    item,
                    totalAvailable,
                    InventoryService.formatStockDisplay(totalAvailable, item.unitsPerPack(), item.dosageForm(), item.unitType()),
                    nearExpiryWarning,
                    validDtos,
                    estimatedMargin
            );
        }).toList();
    }

    private static @Nullable BigDecimal computeBatchMarginPercent(InventoryDtos.@Nullable StockBatchDto batch) {
        if (batch == null || batch.mrpPerPack().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return batch.mrpPerPack()
                .subtract(batch.purchaseRatePerPack())
                .multiply(HUNDRED)
                .divide(batch.mrpPerPack(), 1, RoundingMode.HALF_UP);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.InventoryItemSummaryDto> listInventory(
            @Nullable String q,
            @Nullable StockFilter filter,
            @Nullable DosageForm dosageForm
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<CatalogDtos.MedicineItemDto> medicines = catalogService.searchMedicines(q, dosageForm, null, false);
        if (medicines.isEmpty()) {
            return List.of();
        }
        List<Long> itemIds = medicines.stream().map(CatalogDtos.MedicineItemDto::id).toList();
        Map<Long, List<StockBatch>> batchesByItem = stockBatchRepository
                .findByTenantIdAndItemIdInOrderByExpiryDateAscIdAsc(tenantId, itemIds)
                .stream()
                .collect(Collectors.groupingBy(StockBatch::getItemId));

        LocalDate today = LocalDate.now();
        StockFilter effectiveFilter = filter != null ? filter : StockFilter.ALL;

        List<InventoryDtos.InventoryItemSummaryDto> summaries = new ArrayList<>();
        for (CatalogDtos.MedicineItemDto item : medicines) {
            List<InventoryDtos.StockBatchDto> batchDtos = batchesByItem.getOrDefault(item.id(), List.of())
                    .stream()
                    .map(b -> toBatchDto(b, item, today))
                    .toList();

            long totalAvailable = batchDtos.stream()
                    .filter(b -> b.expiryStatus() != ExpiryStatus.EXPIRED)
                    .mapToLong(InventoryDtos.StockBatchDto::baseUnitsAvailable)
                    .sum();
            long totalExpired = batchDtos.stream()
                    .filter(b -> b.expiryStatus() == ExpiryStatus.EXPIRED)
                    .mapToLong(InventoryDtos.StockBatchDto::baseUnitsAvailable)
                    .sum();
            int nearExpiryCount = (int) batchDtos.stream()
                    .filter(b -> b.expiryStatus() == ExpiryStatus.NEAR_EXPIRY && b.baseUnitsAvailable() > 0)
                    .count();
            int expiredCount = (int) batchDtos.stream()
                    .filter(b -> b.expiryStatus() == ExpiryStatus.EXPIRED && b.baseUnitsAvailable() > 0)
                    .count();
            boolean lowStock = totalAvailable <= item.reorderLevelBaseUnits();

            boolean matches = switch (effectiveFilter) {
                case ALL -> true;
                case LOW_STOCK -> lowStock;
                case NEAR_EXPIRY -> nearExpiryCount > 0;
                case EXPIRED -> expiredCount > 0;
            };
            if (!matches) {
                continue;
            }

            InventoryDtos.StockBatchDto earliestValid = batchDtos.stream()
                    .filter(b -> b.expiryStatus() != ExpiryStatus.EXPIRED && b.baseUnitsAvailable() > 0)
                    .findFirst()
                    .orElse(null);

            summaries.add(new InventoryDtos.InventoryItemSummaryDto(
                    item,
                    totalAvailable,
                    totalExpired,
                    lowStock,
                    nearExpiryCount,
                    expiredCount,
                    InventoryService.formatStockDisplay(totalAvailable, item.unitsPerPack(), item.dosageForm(), item.unitType()),
                    earliestValid != null ? earliestValid.expiryDate() : null,
                    earliestValid != null ? earliestValid.mrpPerPack() : null,
                    batchDtos
            ));
        }
        return summaries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.SupplierDto> listSuppliers() {
        UUID tenantId = SecurityUtils.currentTenantId();
        return supplierPayablesService.listSuppliersWithPayables(tenantId);
    }

    @Override
    @Transactional
    public InventoryDtos.SupplierDto createSupplier(InventoryDtos.CreateSupplierRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String name = request.name().trim();
        if (supplierRepository.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw new BusinessRuleException("DUPLICATE_SUPPLIER", "Supplier already exists: " + name);
        }
        Supplier supplier = new Supplier();
        supplier.setTenantId(tenantId);
        supplier.setName(name);
        supplier.setContactPerson(request.contactPerson() != null ? request.contactPerson().trim() : "");
        supplier.setPhone(request.phone() != null ? request.phone().trim() : "");
        supplier.setTaxId(request.taxId() != null ? request.taxId().trim() : "");
        supplier.setAddress(request.address() != null ? request.address().trim() : "");
        supplier.setPayableBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        supplier.setDefaultCreditDays(request.defaultCreditDays() != null
                ? Math.max(0, request.defaultCreditDays())
                : 30);
        supplier.setGstVatNumber(request.gstVatNumber() != null && !request.gstVatNumber().isBlank()
                ? request.gstVatNumber().trim()
                : null);
        supplier.setBankOrUpiDetails(request.bankOrUpiDetails() != null && !request.bankOrUpiDetails().isBlank()
                ? request.bankOrUpiDetails().trim()
                : null);
        supplier.setActive(true);
        supplier.setCreatedAt(Instant.now());
        Supplier saved = supplierRepository.saveAndFlush(supplier);
        revisionService.recordRevision(
                tenantId,
                "SUPPLIER",
                String.valueOf(Objects.requireNonNull(saved.getId())),
                saved.getName(),
                "CREATED",
                Map.of(),
                supplierSnapshot(saved),
                SUPPLIER_FIELD_SPECS,
                "Created wholesale supplier " + saved.getName()
        );
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SUPPLIER_UPDATED"));
        return supplierPayablesService.toSupplierDto(tenantId, saved);
    }

    @Override
    @Transactional
    public InventoryDtos.SupplierDto updateSupplier(Long supplierId, InventoryDtos.UpdateSupplierRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Supplier supplier = supplierRepository.findAndLockByIdAndTenantId(supplierId, tenantId)
                .orElseThrow(() -> new NotFoundException("Supplier not found: " + supplierId));
        String nextName = request.name().trim();
        if (!nextName.equalsIgnoreCase(supplier.getName())
                && supplierRepository.existsByTenantIdAndNameIgnoreCase(tenantId, nextName)) {
            throw new BusinessRuleException("DUPLICATE_SUPPLIER", "Supplier already exists: " + nextName);
        }

        Map<String, Object> beforeSnap = supplierSnapshot(supplier);
        supplier.setName(nextName);
        supplier.setContactPerson(request.contactPerson() != null ? request.contactPerson().trim() : "");
        supplier.setPhone(request.phone() != null ? request.phone().trim() : "");
        supplier.setTaxId(request.taxId() != null ? request.taxId().trim() : "");
        supplier.setAddress(request.address() != null ? request.address().trim() : "");
        supplier.setDefaultCreditDays(Math.max(0, request.defaultCreditDays()));
        supplier.setGstVatNumber(request.gstVatNumber() != null && !request.gstVatNumber().isBlank()
                ? request.gstVatNumber().trim()
                : null);
        supplier.setBankOrUpiDetails(request.bankOrUpiDetails() != null && !request.bankOrUpiDetails().isBlank()
                ? request.bankOrUpiDetails().trim()
                : null);
        supplier.setActive(request.active());

        Supplier saved = supplierRepository.saveAndFlush(supplier);
        Map<String, Object> afterSnap = supplierSnapshot(saved);
        revisionService.recordRevision(
                tenantId,
                "SUPPLIER",
                String.valueOf(supplierId),
                saved.getName(),
                "UPDATED",
                beforeSnap,
                afterSnap,
                SUPPLIER_FIELD_SPECS,
                request.reason()
        );
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SUPPLIER_UPDATED,
                "Supplier",
                String.valueOf(supplierId),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated supplier profile for " + saved.getName(),
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SUPPLIER_UPDATED"));
        return supplierPayablesService.toSupplierDto(tenantId, saved);
    }

    @Override
    @Transactional
    public InventoryDtos.StockBatchDto updateBatch(Long batchId, InventoryDtos.UpdateBatchRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        StockBatch batch = stockBatchRepository.findAndLockByIdAndTenantId(batchId, tenantId)
                .orElseThrow(() -> new NotFoundException("Stock batch not found: " + batchId));
        CatalogDtos.MedicineItemDto item = catalogService.getMedicine(batch.getItemId());
        String nextBatchNo = request.batchNumber().trim().toUpperCase();
        if (!nextBatchNo.equalsIgnoreCase(batch.getBatchNumber())) {
            stockBatchRepository.findByTenantIdAndItemIdAndBatchNumberIgnoreCase(tenantId, batch.getItemId(), nextBatchNo)
                    .filter(existing -> !Objects.equals(existing.getId(), batchId))
                    .ifPresent(existing -> {
                        throw new BusinessRuleException("DUPLICATE_BATCH",
                                "Batch number " + nextBatchNo + " already exists for " + item.brandName());
                    });
        }

        Map<String, Object> beforeSnap = batchSnapshot(batch);
        batch.setBatchNumber(nextBatchNo);
        batch.setExpiryDate(request.expiryDate());
        batch.setMrpPerPack(request.mrpPerPack().setScale(2, RoundingMode.HALF_UP));
        batch.setPurchaseRatePerPack(request.purchaseRatePerPack().setScale(2, RoundingMode.HALF_UP));
        batch.setUpdatedAt(Instant.now());
        StockBatch saved = stockBatchRepository.saveAndFlush(batch);
        Map<String, Object> afterSnap = batchSnapshot(saved);

        revisionService.recordRevision(
                tenantId,
                "BATCH",
                String.valueOf(batchId),
                item.brandName() + " · " + saved.getBatchNumber(),
                "UPDATED",
                beforeSnap,
                afterSnap,
                BATCH_FIELD_SPECS,
                request.reason()
        );
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.BATCH_UPDATED,
                "StockBatch",
                String.valueOf(batchId),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated batch " + saved.getBatchNumber() + " for " + item.brandName(),
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "STOCK_UPDATED"));
        return toBatchDto(saved, item, LocalDate.now());
    }

    @Override
    @Transactional
    public InventoryDtos.PurchaseInvoiceDto updatePurchaseMetadata(
            Long purchaseId,
            InventoryDtos.UpdatePurchaseMetadataRequest request
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        PurchaseInvoice invoice = purchaseInvoiceRepository.findByIdAndTenantId(purchaseId, tenantId)
                .orElseThrow(() -> new NotFoundException("Purchase invoice not found: " + purchaseId));
        String nextInvNo = request.invoiceNumber().trim();
        if (!nextInvNo.equalsIgnoreCase(invoice.getInvoiceNumber())
                && purchaseInvoiceRepository.existsByTenantIdAndSupplierIdAndInvoiceNumberIgnoreCase(
                        tenantId, invoice.getSupplierId(), nextInvNo)) {
            throw new BusinessRuleException("DUPLICATE_PURCHASE_INVOICE",
                    "Invoice number " + nextInvNo + " already exists for this supplier.");
        }

        Map<String, Object> beforeSnap = purchaseSnapshot(invoice);
        invoice.setInvoiceNumber(nextInvNo);
        invoice.setInvoiceDate(request.invoiceDate());
        invoice.setCreditDays(Math.max(0, request.creditDays()));
        invoice.setDueDate(request.dueDate() != null
                ? request.dueDate()
                : request.invoiceDate().plusDays(Math.max(0, request.creditDays())));
        invoice.setNotes(request.notes() != null ? request.notes().trim() : "");

        PurchaseInvoice saved = purchaseInvoiceRepository.saveAndFlush(invoice);
        Map<String, Object> afterSnap = purchaseSnapshot(saved);

        revisionService.recordRevision(
                tenantId,
                "PURCHASE",
                String.valueOf(purchaseId),
                saved.getInvoiceNumber(),
                "UPDATED",
                beforeSnap,
                afterSnap,
                PURCHASE_FIELD_SPECS,
                request.reason()
        );
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.PURCHASE_UPDATED,
                "PurchaseInvoice",
                String.valueOf(purchaseId),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Updated metadata for purchase invoice " + saved.getInvoiceNumber(),
                beforeSnap,
                afterSnap
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "PURCHASE_UPDATED"));

        String supplierName = supplierRepository.findByIdAndTenantId(saved.getSupplierId(), tenantId)
                .map(Supplier::getName)
                .orElse("Supplier #" + saved.getSupplierId());
        Set<Long> itemIds = saved.getItems().stream().map(PurchaseItem::getItemId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        List<InventoryDtos.PurchasePaymentSplitDto> splits = supplierPayablesService
                .loadSplitsByPurchase(tenantId, List.of(purchaseId))
                .getOrDefault(purchaseId, List.of());
        return mapPurchaseInvoiceDto(saved, supplierName, catalogMap, splits);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.PurchaseInvoiceDto> listPurchaseInvoices() {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<PurchaseInvoice> invoices = purchaseInvoiceRepository.findTop50ByTenantIdOrderByCreatedAtDesc(tenantId);
        if (invoices.isEmpty()) {
            return List.of();
        }
        Map<Long, String> supplierNames = supplierRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                .filter(s -> s.getId() != null)
                .collect(Collectors.toMap(s -> Objects.requireNonNull(s.getId()), Supplier::getName));
        Set<Long> itemIds = invoices.stream()
                .flatMap(inv -> inv.getItems().stream())
                .map(PurchaseItem::getItemId)
                .collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        List<Long> purchaseIds = invoices.stream().map(PurchaseInvoice::getId).filter(Objects::nonNull).toList();
        Map<Long, List<InventoryDtos.PurchasePaymentSplitDto>> splitsByPurchase =
                supplierPayablesService.loadSplitsByPurchase(tenantId, purchaseIds);

        return invoices.stream()
                .map(inv -> mapPurchaseInvoiceDto(
                        inv,
                        supplierNames.getOrDefault(inv.getSupplierId(), "Supplier #" + inv.getSupplierId()),
                        catalogMap,
                        splitsByPurchase.getOrDefault(inv.getId(), List.of())
                ))
                .toList();
    }

    @Override
    public InventoryDtos.PurchaseInvoiceDto recordPurchase(InventoryDtos.CreatePurchaseInvoiceRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        for (int attempt = 1; attempt <= MAX_PURCHASE_OPTIMISTIC_RETRIES; attempt++) {
            try {
                InventoryDtos.PurchaseInvoiceDto result = transactionTemplate.execute(status -> executeRecordPurchase(tenantId, request));
                if (result != null) {
                    return result;
                }
            } catch (ObjectOptimisticLockingFailureException ex) {
                if (attempt == MAX_PURCHASE_OPTIMISTIC_RETRIES) {
                    throw new ConcurrencyConflictException("Batch stock was updated concurrently while recording purchase. Please retry.");
                }
            }
        }
        throw new ConcurrencyConflictException("Unable to record purchase due to concurrent stock updates.");
    }

    private InventoryDtos.PurchaseInvoiceDto executeRecordPurchase(
            UUID tenantId,
            InventoryDtos.CreatePurchaseInvoiceRequest request
    ) {
        Supplier supplier = supplierRepository.findAndLockByIdAndTenantId(request.supplierId(), tenantId)
                .orElseThrow(() -> new NotFoundException("Supplier not found: " + request.supplierId()));
        if (!supplier.isActive()) {
            throw new BusinessRuleException("SUPPLIER_INACTIVE", "Supplier is inactive: " + supplier.getName());
        }
        String invoiceNo = request.invoiceNumber().trim();
        if (purchaseInvoiceRepository.existsByTenantIdAndSupplierIdAndInvoiceNumberIgnoreCase(tenantId, request.supplierId(), invoiceNo)) {
            throw new BusinessRuleException("DUPLICATE_PURCHASE_INVOICE",
                    "Invoice " + invoiceNo + " already recorded for supplier " + supplier.getName());
        }

        Set<Long> itemIds = request.items().stream().map(InventoryDtos.CreatePurchaseLineRequest::itemId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);

        LocalDate today = LocalDate.now();
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setTenantId(tenantId);
        invoice.setSupplierId(request.supplierId());
        invoice.setInvoiceNumber(invoiceNo);
        invoice.setInvoiceDate(request.invoiceDate());
        invoice.setTerminalCode(SecurityUtils.currentTerminalCode());
        invoice.setEnteredByUsername(SecurityUtils.currentUsername());
        invoice.setNotes(request.notes() != null ? request.notes().trim() : "");
        invoice.setCreatedAt(Instant.now());

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;

        for (InventoryDtos.CreatePurchaseLineRequest line : request.items()) {
            CatalogDtos.MedicineItemDto item = catalogMap.get(line.itemId());
            if (item == null) {
                throw new NotFoundException("Medicine item not found: " + line.itemId());
            }
            if (!line.expiryDate().isAfter(today)) {
                throw new BusinessRuleException("EXPIRED_PURCHASE_BATCH",
                        "Batch " + line.batchNumber() + " for " + item.brandName() + " is expired and cannot be received.");
            }
            long totalPacks = (long) line.packsQuantity() + line.freePacksQuantity();
            if (totalPacks <= 0) {
                throw new BusinessRuleException("INVALID_PURCHASE_QTY",
                        "Total packs (paid + free) must be at least 1 for " + item.brandName());
            }
            long baseUnitsAdded = totalPacks * item.unitsPerPack();
            String normalizedBatchNo = line.batchNumber().trim().toUpperCase();

            StockBatch batch = stockBatchRepository
                    .findByTenantIdAndItemIdAndBatchNumberIgnoreCase(tenantId, item.id(), normalizedBatchNo)
                    .orElseGet(StockBatch::new);
            boolean isNewBatch = batch.getId() == null;
            if (isNewBatch) {
                batch.setTenantId(tenantId);
                batch.setItemId(item.id());
                batch.setBatchNumber(normalizedBatchNo);
                batch.setCreatedAt(Instant.now());
            }
            batch.setExpiryDate(line.expiryDate());
            batch.setMrpPerPack(line.mrpPerPack().setScale(2, RoundingMode.HALF_UP));
            batch.setPurchaseRatePerPack(line.purchaseRatePerPack().setScale(2, RoundingMode.HALF_UP));
            batch.setUnitsPerPackSnapshot(item.unitsPerPack());
            batch.setBaseUnitsAvailable(batch.getBaseUnitsAvailable() + baseUnitsAdded);
            batch.setInitialBaseUnits(batch.getInitialBaseUnits() + baseUnitsAdded);
            batch.setUpdatedAt(Instant.now());

            StockBatch savedBatch = stockBatchRepository.saveAndFlush(batch);

            BigDecimal lineCost = line.purchaseRatePerPack()
                    .multiply(BigDecimal.valueOf(line.packsQuantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineCost.multiply(item.taxRatePercent())
                    .divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineCost.add(lineTax);

            subtotal = subtotal.add(lineCost);
            totalTax = totalTax.add(lineTax);

            PurchaseItem pItem = new PurchaseItem();
            pItem.setTenantId(tenantId);
            pItem.setItemId(item.id());
            pItem.setBatchId(Objects.requireNonNull(savedBatch.getId()));
            pItem.setBatchNumber(normalizedBatchNo);
            pItem.setExpiryDate(line.expiryDate());
            pItem.setPacksQuantity(line.packsQuantity());
            pItem.setFreePacksQuantity(line.freePacksQuantity());
            pItem.setUnitsPerPack(item.unitsPerPack());
            pItem.setBaseUnitsAdded(baseUnitsAdded);
            pItem.setPurchaseRatePerPack(savedBatch.getPurchaseRatePerPack());
            pItem.setMrpPerPack(savedBatch.getMrpPerPack());
            pItem.setTaxRatePercent(item.taxRatePercent());
            pItem.setLineTotal(lineTotal);
            invoice.addItem(pItem);
        }

        invoice.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        invoice.setTaxAmount(totalTax.setScale(2, RoundingMode.HALF_UP));
        invoice.setTotalAmount(subtotal.add(totalTax).setScale(2, RoundingMode.HALF_UP));

        PurchaseInvoice savedInvoice = purchaseInvoiceRepository.saveAndFlush(invoice);
        List<InventoryDtos.PurchasePaymentSplitDto> splits = supplierPayablesService.applyPurchasePayable(tenantId, supplier, savedInvoice, request);
        InventoryDtos.PurchaseInvoiceDto dto = mapPurchaseInvoiceDto(savedInvoice, supplier.getName(), catalogMap, splits);

        revisionService.recordRevision(
                tenantId,
                "PURCHASE",
                String.valueOf(savedInvoice.getId()),
                savedInvoice.getInvoiceNumber(),
                "CREATED",
                Map.of(),
                purchaseSnapshot(savedInvoice),
                PURCHASE_FIELD_SPECS,
                "Recorded wholesale invoice from " + supplier.getName()
        );

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.PURCHASE_ADDED,
                "PurchaseInvoice",
                String.valueOf(savedInvoice.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Recorded purchase invoice " + savedInvoice.getInvoiceNumber() + " from " + supplier.getName()
                        + " (" + savedInvoice.getItems().size() + " lines, total " + savedInvoice.getTotalAmount() + ")",
                null,
                dto
        ));

        return dto;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryDtos.StockAdjustmentDto adjustStock(InventoryDtos.StockAdjustmentRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        if (request.deltaBaseUnits() == 0) {
            throw new BusinessRuleException("ZERO_ADJUSTMENT", "Adjustment quantity cannot be zero");
        }
        StockBatch batch = stockBatchRepository.findAndLockByIdAndTenantId(request.batchId(), tenantId)
                .orElseThrow(() -> new NotFoundException("Stock batch not found: " + request.batchId()));
        CatalogDtos.MedicineItemDto item = catalogService.getMedicine(batch.getItemId());

        long previous = batch.getBaseUnitsAvailable();
        long updated = previous + request.deltaBaseUnits();
        if (updated < 0) {
            throw new BusinessRuleException("NEGATIVE_STOCK_FORBIDDEN",
                    "Adjustment would result in negative stock (available: " + previous + ", delta: " + request.deltaBaseUnits() + ")");
        }

        Map<String, Object> beforeSnapshot = Map.of(
                "batchId", Objects.requireNonNull(batch.getId()),
                "batchNumber", batch.getBatchNumber(),
                "baseUnitsAvailable", previous
        );

        Long batchId = Objects.requireNonNull(batch.getId());
        if (request.deltaBaseUnits() < 0) {
            long deductQty = Math.abs(request.deltaBaseUnits());
            int rows = stockBatchRepository.decrementAvailableStockAtomic(tenantId, batchId, deductQty);
            if (rows != 1) {
                throw new InsufficientStockException(
                        "Insufficient stock in batch " + batch.getBatchNumber() + " for " + item.brandName(),
                        item.id(),
                        item.brandName(),
                        deductQty,
                        previous
                );
            }
        } else {
            stockBatchRepository.incrementAvailableStockAtomic(tenantId, batchId, request.deltaBaseUnits());
        }

        StockAdjustment adj = new StockAdjustment();
        adj.setTenantId(tenantId);
        adj.setBatchId(Objects.requireNonNull(batch.getId()));
        adj.setItemId(batch.getItemId());
        adj.setDeltaBaseUnits(request.deltaBaseUnits());
        adj.setPreviousBaseUnits(previous);
        adj.setNewBaseUnits(updated);
        adj.setAdjustmentType(request.adjustmentType());
        adj.setReason(request.reason().trim());
        adj.setAdjustedBy(SecurityUtils.currentUsername());
        adj.setTerminalCode(SecurityUtils.currentTerminalCode());
        adj.setCreatedAt(Instant.now());

        StockAdjustment savedAdj = stockAdjustmentRepository.save(adj);

        Map<String, Object> afterSnapshot = Map.of(
                "batchId", Objects.requireNonNull(batch.getId()),
                "batchNumber", batch.getBatchNumber(),
                "baseUnitsAvailable", updated,
                "adjustmentType", savedAdj.getAdjustmentType().name(),
                "reason", savedAdj.getReason()
        );

        revisionService.recordRevision(
                tenantId,
                "BATCH",
                String.valueOf(batch.getId()),
                item.brandName() + " · " + batch.getBatchNumber(),
                "STOCK_ADJUSTED",
                Map.of("baseUnitsAvailable", previous),
                Map.of("baseUnitsAvailable", updated),
                List.of(UniversalRevisionService.FieldSpec.of("baseUnitsAvailable", "Available Base Units")),
                request.adjustmentType().name() + ": " + request.reason().trim()
        );

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.STOCK_ADJUSTED,
                "StockBatch",
                String.valueOf(batch.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Adjusted stock for " + item.brandName() + " [" + batch.getBatchNumber() + "] by "
                        + request.deltaBaseUnits() + " (" + request.adjustmentType() + ")",
                beforeSnapshot,
                afterSnapshot
        ));

        return toAdjustmentDto(savedAdj, item.brandName(), batch.getBatchNumber());
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.StockAdjustmentDto> listAdjustments() {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<StockAdjustment> adjustments = stockAdjustmentRepository.findTop100ByTenantIdOrderByCreatedAtDesc(tenantId);
        if (adjustments.isEmpty()) {
            return List.of();
        }
        Set<Long> itemIds = adjustments.stream().map(StockAdjustment::getItemId).collect(Collectors.toSet());
        Set<Long> batchIds = adjustments.stream().map(StockAdjustment::getBatchId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> items = catalogService.getMedicinesByIds(itemIds);
        Map<Long, String> batchNumbers = stockBatchRepository.findByTenantIdAndIdIn(tenantId, batchIds).stream()
                .filter(b -> b.getId() != null)
                .collect(Collectors.toMap(b -> Objects.requireNonNull(b.getId()), StockBatch::getBatchNumber));

        return adjustments.stream()
                .map(adj -> toAdjustmentDto(
                        adj,
                        items.containsKey(adj.getItemId()) ? items.get(adj.getItemId()).brandName() : "Item #" + adj.getItemId(),
                        batchNumbers.getOrDefault(adj.getBatchId(), "Batch #" + adj.getBatchId())
                ))
                .toList();
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<InventoryDtos.AllocatedBatchSlice> allocateForSale(List<InventoryDtos.BatchAllocationRequest> requests) {
        if (requests.isEmpty()) {
            throw new BusinessRuleException("EMPTY_ALLOCATION", "At least one line item is required");
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        // Step A: Sort medicine IDs deterministically before acquiring FOR UPDATE locks to prevent cross-counter deadlocks
        List<Long> sortedItemIds = requests.stream()
                .map(InventoryDtos.BatchAllocationRequest::itemId)
                .distinct()
                .sorted()
                .toList();
        Map<Long, CatalogDtos.MedicineItemDto> items = catalogService.getMedicinesByIds(sortedItemIds);
        Map<Long, List<StockBatch>> batchesByItem = stockBatchRepository
                .findAndLockByTenantIdAndItemIdsOrderByFefo(tenantId, sortedItemIds)
                .stream()
                .collect(Collectors.groupingBy(
                        StockBatch::getItemId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        LocalDate today = LocalDate.now();
        List<InventoryDtos.AllocatedBatchSlice> slices = new ArrayList<>();
        Map<Long, Long> plannedDeductionsByBatchId = new TreeMap<>();
        Map<Long, CatalogDtos.MedicineItemDto> batchToItemMap = new LinkedHashMap<>();

        for (InventoryDtos.BatchAllocationRequest req : requests) {
            CatalogDtos.MedicineItemDto item = items.get(req.itemId());
            if (item == null || !item.active()) {
                throw new NotFoundException("Active medicine not found: " + req.itemId());
            }
            if (req.quantity() <= 0) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Quantity must be positive for " + item.brandName());
            }
            long neededBaseUnits = req.sellUnitMode() == SellUnitMode.PACK
                    ? (long) req.quantity() * item.unitsPerPack()
                    : req.quantity();

            List<StockBatch> itemBatches = batchesByItem.getOrDefault(req.itemId(), List.of());
            itemBatches.sort(Comparator.comparing(StockBatch::getExpiryDate).thenComparing(b -> Objects.requireNonNull(b.getId())));

            if (req.requestedBatchId() != null) {
                StockBatch manualBatch = itemBatches.stream()
                        .filter(b -> Objects.equals(b.getId(), req.requestedBatchId()))
                        .findFirst()
                        .orElseThrow(() -> new BusinessRuleException("INVALID_BATCH",
                                "Batch #" + req.requestedBatchId() + " does not belong to " + item.brandName()));

                if (!manualBatch.getExpiryDate().isAfter(today)) {
                    throw new BusinessRuleException("BATCH_EXPIRED",
                            "Batch " + manualBatch.getBatchNumber() + " of " + item.brandName() + " is expired (" + manualBatch.getExpiryDate() + ") and blocked.");
                }
                Long batchId = Objects.requireNonNull(manualBatch.getId());
                long availableNow = Math.max(
                        0L,
                        manualBatch.getBaseUnitsAvailable() - plannedDeductionsByBatchId.getOrDefault(batchId, 0L)
                );
                if (availableNow < neededBaseUnits) {
                    String msg = availableNow == 0
                            ? "Stock just sold out on another counter (0 remaining in batch " + manualBatch.getBatchNumber() + ") for " + item.brandName()
                            : "Insufficient stock in batch " + manualBatch.getBatchNumber() + " for " + item.brandName()
                                    + ": requested " + neededBaseUnits + " units, available " + availableNow;
                    throw new InsufficientStockException(msg, item.id(), item.brandName(), neededBaseUnits, availableNow);
                }
                plannedDeductionsByBatchId.merge(batchId, neededBaseUnits, Long::sum);
                batchToItemMap.put(batchId, item);

                slices.add(new InventoryDtos.AllocatedBatchSlice(
                        req.requestIndex(),
                        item.id(),
                        batchId,
                        req.requestedBatchId(),
                        manualBatch.getBatchNumber(),
                        manualBatch.getExpiryDate(),
                        neededBaseUnits,
                        item.unitsPerPack(),
                        manualBatch.getMrpPerPack(),
                        req.sellUnitMode(),
                        req.quantity()
                ));
            } else {
                List<StockBatch> validBatches = itemBatches.stream()
                        .filter(b -> {
                            Long bid = Objects.requireNonNull(b.getId());
                            long avail = b.getBaseUnitsAvailable() - plannedDeductionsByBatchId.getOrDefault(bid, 0L);
                            return b.getExpiryDate().isAfter(today) && avail > 0;
                        })
                        .toList();

                long totalAvailable = validBatches.stream()
                        .mapToLong(b -> b.getBaseUnitsAvailable() - plannedDeductionsByBatchId.getOrDefault(Objects.requireNonNull(b.getId()), 0L))
                        .sum();
                if (totalAvailable < neededBaseUnits) {
                    String msg = totalAvailable == 0
                            ? "Stock just sold out on another counter (0 units remaining) for " + item.brandName()
                            : "Insufficient non-expired stock for " + item.brandName()
                                    + ": requested " + neededBaseUnits + " units, available " + totalAvailable;
                    throw new InsufficientStockException(msg, item.id(), item.brandName(), neededBaseUnits, totalAvailable);
                }

                long remaining = neededBaseUnits;
                for (StockBatch batch : validBatches) {
                    if (remaining == 0) {
                        break;
                    }
                    Long batchId = Objects.requireNonNull(batch.getId());
                    long available = batch.getBaseUnitsAvailable() - plannedDeductionsByBatchId.getOrDefault(batchId, 0L);
                    if (available <= 0) {
                        continue;
                    }
                    long take = Math.min(remaining, available);
                    plannedDeductionsByBatchId.merge(batchId, take, Long::sum);
                    batchToItemMap.put(batchId, item);
                    remaining -= take;

                    SellUnitMode effectiveMode;
                    int effectiveQty;
                    if (req.sellUnitMode() == SellUnitMode.PACK && take % item.unitsPerPack() == 0) {
                        effectiveMode = SellUnitMode.PACK;
                        effectiveQty = (int) (take / item.unitsPerPack());
                    } else {
                        effectiveMode = SellUnitMode.BASE_UNIT;
                        effectiveQty = (int) take;
                    }

                    slices.add(new InventoryDtos.AllocatedBatchSlice(
                            req.requestIndex(),
                            item.id(),
                            batchId,
                            null,
                            batch.getBatchNumber(),
                            batch.getExpiryDate(),
                            take,
                            item.unitsPerPack(),
                            batch.getMrpPerPack(),
                            effectiveMode,
                            effectiveQty
                    ));
                }
            }
        }

        // Step B: Execute atomic SQL decrements guarded by AND base_units_available >= :qty in sorted batchId order
        for (Map.Entry<Long, Long> deduction : plannedDeductionsByBatchId.entrySet()) {
            Long batchId = deduction.getKey();
            long deductQty = deduction.getValue();
            int updatedRows = stockBatchRepository.decrementAvailableStockAtomic(tenantId, batchId, deductQty);
            if (updatedRows != 1) {
                CatalogDtos.MedicineItemDto item = batchToItemMap.get(batchId);
                String name = item != null ? item.brandName() : "Medicine";
                throw new InsufficientStockException(
                        "Stock just sold out on another counter while completing checkout for " + name + ".",
                        item != null ? item.id() : null,
                        name,
                        deductQty,
                        0L
                );
            }
        }
        return slices;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreStockForVoid(List<InventoryDtos.BatchRestoreRequest> restores) {
        if (restores.isEmpty()) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        Map<Long, Long> restoreTotals = new TreeMap<>();
        for (InventoryDtos.BatchRestoreRequest r : restores) {
            restoreTotals.merge(r.batchId(), r.baseUnitsToRestore(), Long::sum);
        }
        List<StockBatch> batches = stockBatchRepository.findAndLockByTenantIdAndIdInOrderByIdAsc(tenantId, restoreTotals.keySet());
        Map<Long, StockBatch> batchMap = batches.stream()
                .filter(b -> b.getId() != null)
                .collect(Collectors.toMap(b -> Objects.requireNonNull(b.getId()), b -> b));

        for (Map.Entry<Long, Long> entry : restoreTotals.entrySet()) {
            if (!batchMap.containsKey(entry.getKey())) {
                throw new NotFoundException("Batch not found for void restoration: " + entry.getKey());
            }
            stockBatchRepository.incrementAvailableStockAtomic(tenantId, entry.getKey(), entry.getValue());
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryDtos.StockBatchSnapshotDto restoreBatchForResellableReturn(Long batchId, long baseUnitsToRestore) {
        if (baseUnitsToRestore <= 0) {
            throw new BusinessRuleException("INVALID_RETURN_QUANTITY", "Returned quantity must be positive.");
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        StockBatch batch = stockBatchRepository.findAndLockByIdAndTenantId(batchId, tenantId)
                .orElseThrow(() -> new NotFoundException("Batch not found for return restoration: " + batchId));
        if (!batch.getExpiryDate().isAfter(LocalDate.now())) {
            throw new BusinessRuleException(
                    "BATCH_EXPIRED_USE_QUARANTINE",
                    "Batch " + batch.getBatchNumber() + " expired on " + batch.getExpiryDate()
                            + " and cannot be restored to resellable shelf stock. Route to QUARANTINE_EXPIRED instead."
            );
        }
        stockBatchRepository.incrementAvailableStockAtomic(tenantId, batchId, baseUnitsToRestore);
        StockBatch refreshed = stockBatchRepository.findByIdAndTenantId(batchId, tenantId)
                .orElseThrow(() -> new NotFoundException("Batch not found after return restoration: " + batchId));
        return toBatchSnapshot(refreshed);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryDtos.StockBatchSnapshotDto getBatchSnapshotForReturn(Long itemId, Long batchId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        StockBatch batch = stockBatchRepository.findByIdAndTenantId(batchId, tenantId)
                .orElseThrow(() -> new NotFoundException("Stock batch not found: " + batchId));
        if (!Objects.equals(batch.getItemId(), itemId)) {
            throw new BusinessRuleException("BATCH_MISMATCH", "Selected batch does not belong to medicine item #" + itemId);
        }
        return toBatchSnapshot(batch);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.QuarantineStockLogDto> listQuarantineLogs(@Nullable String status) {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<QuarantineStockLog> logs = status != null && !status.isBlank()
                ? quarantineStockLogRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status.trim().toUpperCase())
                : quarantineStockLogRepository.findTop100ByTenantIdOrderByCreatedAtDesc(tenantId);
        return mapQuarantineDtos(tenantId, logs);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryDtos.QuarantineStockLogDto recordManualQuarantine(InventoryDtos.CreateQuarantineRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String sourceType = request.sourceType().trim().toUpperCase();
        if (!"SHELF_DAMAGE".equals(sourceType) && !"EXPIRED".equals(sourceType)) {
            throw new BusinessRuleException("INVALID_QUARANTINE_SOURCE", "Manual quarantine source must be SHELF_DAMAGE or EXPIRED.");
        }
        StockBatch batch = stockBatchRepository.findAndLockByIdAndTenantId(request.batchId(), tenantId)
                .orElseThrow(() -> new NotFoundException("Stock batch not found: " + request.batchId()));
        long previous = batch.getBaseUnitsAvailable();
        if (previous < request.baseUnits()) {
            throw new InsufficientStockException(
                    "Cannot quarantine more units than available in batch " + batch.getBatchNumber(),
                    batch.getItemId(),
                    null,
                    request.baseUnits(),
                    previous
            );
        }
        int rows = stockBatchRepository.decrementAvailableStockAtomic(
                tenantId,
                Objects.requireNonNull(batch.getId()),
                request.baseUnits()
        );
        if (rows != 1) {
            throw new InsufficientStockException(
                    "Cannot quarantine more units than available in batch " + batch.getBatchNumber(),
                    batch.getItemId(),
                    null,
                    request.baseUnits(),
                    previous
            );
        }
        long remainingAfterQuarantine = previous - request.baseUnits();

        StockAdjustment adj = new StockAdjustment();
        adj.setTenantId(tenantId);
        adj.setBatchId(Objects.requireNonNull(batch.getId()));
        adj.setItemId(batch.getItemId());
        adj.setDeltaBaseUnits(-request.baseUnits());
        adj.setPreviousBaseUnits(previous);
        adj.setNewBaseUnits(remainingAfterQuarantine);
        adj.setAdjustmentType("EXPIRED".equals(sourceType) ? AdjustmentType.EXPIRED_WRITE_OFF : AdjustmentType.DAMAGED);
        adj.setReason("Quarantined: " + request.reason().trim());
        adj.setAdjustedBy(SecurityUtils.currentUsername());
        adj.setTerminalCode(SecurityUtils.currentTerminalCode());
        adj.setCreatedAt(Instant.now());
        StockAdjustment savedAdj = stockAdjustmentRepository.save(adj);
        revisionService.recordRevision(
                tenantId,
                "BATCH",
                String.valueOf(batch.getId()),
                "Batch " + batch.getBatchNumber(),
                "STOCK_ADJUSTED",
                Map.of("baseUnitsAvailable", previous),
                Map.of("baseUnitsAvailable", remainingAfterQuarantine),
                List.of(UniversalRevisionService.FieldSpec.of("baseUnitsAvailable", "Available Base Units")),
                "Quarantined (" + sourceType + "): " + request.reason().trim()
        );

        return recordQuarantineInternal(
                tenantId,
                batch,
                sourceType,
                savedAdj.getId(),
                request.baseUnits(),
                request.reason().trim()
        );
    }

    @Override
    @Transactional
    public InventoryDtos.QuarantineStockLogDto recordSalesReturnQuarantine(
            Long itemId,
            Long batchId,
            @Nullable Long salesReturnId,
            long baseUnits,
            String sourceType,
            String reason
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        StockBatch batch = stockBatchRepository.findByIdAndTenantId(batchId, tenantId)
                .orElseThrow(() -> new NotFoundException("Batch not found for quarantine log: " + batchId));
        if (!Objects.equals(batch.getItemId(), itemId)) {
            throw new BusinessRuleException("BATCH_MISMATCH", "Batch does not belong to returned medicine.");
        }
        return recordQuarantineInternal(tenantId, batch, sourceType, salesReturnId, baseUnits, reason);
    }

    private InventoryDtos.QuarantineStockLogDto recordQuarantineInternal(
            UUID tenantId,
            StockBatch batch,
            String sourceType,
            @Nullable Long sourceRefId,
            long baseUnits,
            String reason
    ) {
        QuarantineStockLog qLog = new QuarantineStockLog();
        qLog.setTenantId(tenantId);
        qLog.setItemId(batch.getItemId());
        qLog.setBatchId(Objects.requireNonNull(batch.getId()));
        qLog.setSourceType(sourceType);
        qLog.setSourceRefId(sourceRefId);
        qLog.setBaseUnits(baseUnits);
        qLog.setReason(reason);
        qLog.setStatus("PENDING_SUPPLIER_RETURN");
        qLog.setCreatedAt(Instant.now());
        QuarantineStockLog saved = quarantineStockLogRepository.saveAndFlush(qLog);

        CatalogDtos.MedicineItemDto item = catalogService.getMedicine(batch.getItemId());
        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.QUARANTINE_LOGGED,
                "QuarantineStockLog",
                String.valueOf(saved.getId()),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Quarantined " + baseUnits + " base units of " + item.brandName() + " [" + batch.getBatchNumber() + "] (" + sourceType + ")",
                null,
                java.util.Map.of("quarantineLogId", Objects.requireNonNull(saved.getId()), "batchId", batch.getId(), "baseUnits", baseUnits)
        ));
        return toQuarantineDto(saved, item, batch);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryDtos.SupplierReturnDto> listSupplierReturns() {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<SupplierReturn> returns = supplierReturnRepository.findTop50ByTenantIdOrderByCreatedAtDesc(tenantId);
        if (returns.isEmpty()) {
            return List.of();
        }
        Map<Long, Supplier> suppliersById = supplierRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                .filter(s -> s.getId() != null)
                .collect(Collectors.toMap(s -> Objects.requireNonNull(s.getId()), s -> s));
        Set<Long> itemIds = returns.stream()
                .flatMap(r -> r.getItems().stream())
                .map(SupplierReturnItem::getItemId)
                .collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();

        return returns.stream()
                .map(sr -> toSupplierReturnDto(sr, suppliersById.get(sr.getSupplierId()), catalogMap, storeSettings))
                .toList();
    }

    @Override
    public InventoryDtos.SupplierReturnDto createSupplierReturn(InventoryDtos.CreateSupplierReturnRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        for (int attempt = 1; attempt <= MAX_PURCHASE_OPTIMISTIC_RETRIES; attempt++) {
            try {
                InventoryDtos.SupplierReturnDto result = transactionTemplate.execute(
                        status -> executeCreateSupplierReturn(tenantId, request)
                );
                if (result != null) {
                    return result;
                }
            } catch (ObjectOptimisticLockingFailureException ex) {
                if (attempt == MAX_PURCHASE_OPTIMISTIC_RETRIES) {
                    throw new ConcurrencyConflictException("Concurrent stock modification while creating supplier debit note. Please retry.");
                }
            }
        }
        throw new ConcurrencyConflictException("Unable to create supplier return due to lock contention.");
    }

    private InventoryDtos.SupplierReturnDto executeCreateSupplierReturn(
            UUID tenantId,
            InventoryDtos.CreateSupplierReturnRequest request
    ) {
        Supplier supplier = supplierRepository.findAndLockByIdAndTenantId(request.supplierId(), tenantId)
                .orElseThrow(() -> new NotFoundException("Supplier not found: " + request.supplierId()));

        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();

        SupplierReturn sr = new SupplierReturn();
        sr.setTenantId(tenantId);
        sr.setSupplierId(Objects.requireNonNull(supplier.getId()));
        sr.setTerminalId(terminal.id());
        sr.setTerminalCode(terminal.code());
        sr.setTerminalDisplayName(terminal.displayName());
        sr.setCreatedBy(SecurityUtils.currentUsername());
        sr.setReturnDate(request.returnDate());
        sr.setNotes(request.notes() != null ? request.notes().trim() : "");
        sr.setAdjustAgainstPayable(Boolean.TRUE.equals(request.adjustAgainstPayable()));
        sr.setCreatedAt(Instant.now());

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        Set<Long> itemIds = new java.util.HashSet<>();

        for (InventoryDtos.CreateSupplierReturnLineRequest lineReq : request.items()) {
            QuarantineStockLog qLog = null;
            if (lineReq.quarantineLogId() != null) {
                qLog = quarantineStockLogRepository.findByIdAndTenantId(lineReq.quarantineLogId(), tenantId)
                        .orElseThrow(() -> new NotFoundException("Quarantine stock entry not found: " + lineReq.quarantineLogId()));
                if (!"PENDING_SUPPLIER_RETURN".equals(qLog.getStatus())) {
                    throw new BusinessRuleException("INVALID_QUARANTINE_STATUS", "Quarantine entry #" + qLog.getId() + " is already " + qLog.getStatus());
                }
                if (!Objects.equals(qLog.getBatchId(), lineReq.batchId())) {
                    throw new BusinessRuleException("QUARANTINE_BATCH_MISMATCH", "Quarantine entry batch mismatch.");
                }
                if (lineReq.baseUnitsReturned() > qLog.getBaseUnits()) {
                    throw new BusinessRuleException("EXCEEDS_QUARANTINE_UNITS", "Return units exceed quarantined quantity (" + qLog.getBaseUnits() + ").");
                }
            }

            StockBatch batch = stockBatchRepository.findAndLockByIdAndTenantId(lineReq.batchId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Stock batch not found: " + lineReq.batchId()));
            CatalogDtos.MedicineItemDto med = catalogService.getMedicine(batch.getItemId());
            itemIds.add(med.id());

            if (qLog != null) {
                if (lineReq.baseUnitsReturned() == qLog.getBaseUnits()) {
                    qLog.setStatus("RETURNED_TO_SUPPLIER");
                } else {
                    qLog.setBaseUnits(qLog.getBaseUnits() - lineReq.baseUnitsReturned());
                }
                quarantineStockLogRepository.save(qLog);
            } else {
                long prevAvail = batch.getBaseUnitsAvailable();
                if (prevAvail < lineReq.baseUnitsReturned()) {
                    throw new InsufficientStockException(
                            "Insufficient batch units in " + batch.getBatchNumber() + " to return to supplier ("
                                    + prevAvail + " available, " + lineReq.baseUnitsReturned() + " requested)",
                            med.id(),
                            med.brandName(),
                            lineReq.baseUnitsReturned(),
                            prevAvail
                    );
                }
                int rows = stockBatchRepository.decrementAvailableStockAtomic(
                        tenantId,
                        Objects.requireNonNull(batch.getId()),
                        lineReq.baseUnitsReturned()
                );
                if (rows != 1) {
                    throw new InsufficientStockException(
                            "Insufficient batch units in " + batch.getBatchNumber() + " for " + med.brandName(),
                            med.id(),
                            med.brandName(),
                            lineReq.baseUnitsReturned(),
                            prevAvail
                    );
                }
                long remainingAvail = prevAvail - lineReq.baseUnitsReturned();

                StockAdjustment adj = new StockAdjustment();
                adj.setTenantId(tenantId);
                adj.setBatchId(Objects.requireNonNull(batch.getId()));
                adj.setItemId(med.id());
                adj.setDeltaBaseUnits(-lineReq.baseUnitsReturned());
                adj.setPreviousBaseUnits(prevAvail);
                adj.setNewBaseUnits(remainingAvail);
                adj.setAdjustmentType(AdjustmentType.RETURN_TO_SUPPLIER);
                adj.setReason(lineReq.reason() != null && !lineReq.reason().isBlank()
                        ? lineReq.reason().trim()
                        : "Supplier debit return to " + supplier.getName());
                adj.setAdjustedBy(SecurityUtils.currentUsername());
                adj.setTerminalCode(terminal.code());
                adj.setCreatedAt(Instant.now());
                stockAdjustmentRepository.save(adj);
            }

            BigDecimal lineNet = batch.getPurchaseRatePerPack()
                    .multiply(BigDecimal.valueOf(lineReq.baseUnitsReturned()))
                    .divide(BigDecimal.valueOf(batch.getUnitsPerPackSnapshot()), 2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineNet.multiply(med.taxRatePercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineNet.add(lineTax);

            subtotal = subtotal.add(lineNet);
            taxTotal = taxTotal.add(lineTax);

            SupplierReturnItem item = new SupplierReturnItem();
            item.setTenantId(tenantId);
            item.setQuarantineLogId(qLog != null ? qLog.getId() : null);
            item.setItemId(med.id());
            item.setBatchId(Objects.requireNonNull(batch.getId()));
            item.setBatchNumber(batch.getBatchNumber());
            item.setExpiryDate(batch.getExpiryDate());
            item.setBaseUnitsReturned(lineReq.baseUnitsReturned());
            item.setUnitsPerPack(med.unitsPerPack());
            item.setPurchaseRatePerPack(batch.getPurchaseRatePerPack());
            item.setTaxRatePercent(med.taxRatePercent());
            item.setLineTotal(lineTotal);
            item.setReason(lineReq.reason() != null && !lineReq.reason().isBlank()
                    ? lineReq.reason().trim()
                    : (qLog != null ? qLog.getReason() : "Expired / Return to supplier"));
            sr.addItem(item);
        }

        Long seq = supplierReturnRepository.nextPurchaseReturnSequenceForTenant(tenantId);
        String prnNumber = "PRN-" + storeSettings.fiscalYearCode() + "-" + String.format("%06d", seq);
        sr.setDebitNoteNumber(prnNumber);
        sr.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        sr.setTaxAmount(taxTotal.setScale(2, RoundingMode.HALF_UP));
        sr.setTotalAmount(subtotal.add(taxTotal).setScale(2, RoundingMode.HALF_UP));

        SupplierReturn saved = supplierReturnRepository.saveAndFlush(sr);
        if (saved.isAdjustAgainstPayable()) {
            BigDecimal offset = supplierPayablesService.applyPrnPayableOffset(tenantId, supplier, saved);
            saved.setCreditOffsetApplied(offset);
            saved = supplierReturnRepository.saveAndFlush(saved);
        }
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        InventoryDtos.SupplierReturnDto dto = toSupplierReturnDto(saved, supplier, catalogMap, storeSettings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SUPPLIER_RETURN,
                "SupplierReturn",
                String.valueOf(saved.getId()),
                SecurityUtils.currentUsername(),
                terminal.code(),
                "Issued Supplier Debit Note " + prnNumber + " to " + supplier.getName() + " (total " + saved.getTotalAmount() + ")",
                null,
                dto
        ));

        return dto;
    }

    private List<InventoryDtos.QuarantineStockLogDto> mapQuarantineDtos(UUID tenantId, List<QuarantineStockLog> logs) {
        if (logs.isEmpty()) {
            return List.of();
        }
        Set<Long> itemIds = logs.stream().map(QuarantineStockLog::getItemId).collect(Collectors.toSet());
        Set<Long> batchIds = logs.stream().map(QuarantineStockLog::getBatchId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> items = catalogService.getMedicinesByIds(itemIds);
        Map<Long, StockBatch> batches = stockBatchRepository.findByTenantIdAndIdIn(tenantId, batchIds).stream()
                .filter(b -> b.getId() != null)
                .collect(Collectors.toMap(b -> Objects.requireNonNull(b.getId()), b -> b));
        return logs.stream()
                .map(q -> toQuarantineDto(q, items.get(q.getItemId()), batches.get(q.getBatchId())))
                .toList();
    }

    private InventoryDtos.QuarantineStockLogDto toQuarantineDto(
            QuarantineStockLog q,
            CatalogDtos.@Nullable MedicineItemDto item,
            @Nullable StockBatch batch
    ) {
        int unitsPerPack = item != null ? item.unitsPerPack() : (batch != null ? batch.getUnitsPerPackSnapshot() : 1);
        String unitsDisplay = item != null
                ? InventoryService.formatStockDisplay(q.getBaseUnits(), unitsPerPack, item.dosageForm(), item.unitType())
                : q.getBaseUnits() + " units";
        return new InventoryDtos.QuarantineStockLogDto(
                Objects.requireNonNull(q.getId()),
                q.getItemId(),
                item != null ? item.brandName() : "Item #" + q.getItemId(),
                item != null ? item.genericSalt() : "",
                q.getBatchId(),
                batch != null ? batch.getBatchNumber() : "Batch #" + q.getBatchId(),
                batch != null ? batch.getExpiryDate() : LocalDate.now(),
                batch != null ? batch.getPurchaseRatePerPack() : BigDecimal.ZERO,
                unitsPerPack,
                q.getSourceType(),
                q.getSourceRefId(),
                q.getBaseUnits(),
                unitsDisplay,
                q.getReason(),
                q.getStatus(),
                q.getCreatedAt()
        );
    }

    private InventoryDtos.SupplierReturnDto toSupplierReturnDto(
            SupplierReturn sr,
            @Nullable Supplier supplier,
            Map<Long, CatalogDtos.MedicineItemDto> catalogMap,
            TenantDtos.StoreSettingsDto storeSettings
    ) {
        List<InventoryDtos.SupplierReturnItemDto> itemDtos = sr.getItems().stream().map(si -> {
            CatalogDtos.MedicineItemDto med = catalogMap.get(si.getItemId());
            String display = med != null
                    ? InventoryService.formatStockDisplay(si.getBaseUnitsReturned(), si.getUnitsPerPack(), med.dosageForm(), med.unitType())
                    : si.getBaseUnitsReturned() + " units";
            return new InventoryDtos.SupplierReturnItemDto(
                    Objects.requireNonNull(si.getId()),
                    si.getQuarantineLogId(),
                    si.getItemId(),
                    med != null ? med.brandName() : "Item #" + si.getItemId(),
                    med != null ? med.genericSalt() : "",
                    si.getBatchId(),
                    si.getBatchNumber(),
                    si.getExpiryDate(),
                    si.getBaseUnitsReturned(),
                    display,
                    si.getUnitsPerPack(),
                    si.getPurchaseRatePerPack(),
                    si.getTaxRatePercent(),
                    si.getLineTotal(),
                    si.getReason()
            );
        }).toList();

        return new InventoryDtos.SupplierReturnDto(
                Objects.requireNonNull(sr.getId()),
                sr.getDebitNoteNumber(),
                sr.getSupplierId(),
                supplier != null ? supplier.getName() : "Supplier #" + sr.getSupplierId(),
                supplier != null ? supplier.getTaxId() : "",
                supplier != null ? supplier.getPhone() : "",
                sr.getTerminalId(),
                sr.getTerminalCode(),
                sr.getTerminalDisplayName(),
                sr.getCreatedBy(),
                sr.getReturnDate(),
                sr.getSubtotal(),
                sr.getTaxAmount(),
                sr.getTotalAmount(),
                sr.getNotes(),
                sr.getCreatedAt(),
                itemDtos,
                storeSettings,
                sr.isAdjustAgainstPayable(),
                sr.getCreditOffsetApplied()
        );
    }

    private InventoryDtos.StockBatchSnapshotDto toBatchSnapshot(StockBatch b) {
        return new InventoryDtos.StockBatchSnapshotDto(
                Objects.requireNonNull(b.getId()),
                b.getItemId(),
                b.getBatchNumber(),
                b.getExpiryDate(),
                b.getMrpPerPack(),
                b.getPurchaseRatePerPack(),
                b.getUnitsPerPackSnapshot(),
                b.getBaseUnitsAvailable()
        );
    }

    private InventoryDtos.StockBatchDto toBatchDto(StockBatch b, CatalogDtos.MedicineItemDto item, LocalDate today) {
        long daysToExpiry = ChronoUnit.DAYS.between(today, b.getExpiryDate());
        ExpiryStatus status;
        if (!b.getExpiryDate().isAfter(today)) {
            status = ExpiryStatus.EXPIRED;
        } else if (daysToExpiry <= 30) {
            status = ExpiryStatus.NEAR_EXPIRY;
        } else {
            status = ExpiryStatus.OK;
        }
        return new InventoryDtos.StockBatchDto(
                Objects.requireNonNull(b.getId()),
                b.getItemId(),
                b.getBatchNumber(),
                b.getExpiryDate(),
                status,
                daysToExpiry,
                b.getMrpPerPack(),
                b.getPurchaseRatePerPack(),
                b.getBaseUnitsAvailable(),
                b.getInitialBaseUnits(),
                b.getUnitsPerPackSnapshot(),
                InventoryService.formatStockDisplay(b.getBaseUnitsAvailable(), item.unitsPerPack(), item.dosageForm(), item.unitType()),
                b.getVersion()
        );
    }

    public static InventoryDtos.PurchaseInvoiceDto mapPurchaseInvoiceDto(
            PurchaseInvoice inv,
            String supplierName,
            Map<Long, CatalogDtos.MedicineItemDto> catalogMap
    ) {
        return mapPurchaseInvoiceDto(inv, supplierName, catalogMap, List.of());
    }

    public static InventoryDtos.PurchaseInvoiceDto mapPurchaseInvoiceDto(
            PurchaseInvoice inv,
            String supplierName,
            Map<Long, CatalogDtos.MedicineItemDto> catalogMap,
            List<InventoryDtos.PurchasePaymentSplitDto> paymentSplits
    ) {
        List<InventoryDtos.PurchaseItemDto> itemDtos = inv.getItems().stream().map(pi -> {
            CatalogDtos.MedicineItemDto med = catalogMap.get(pi.getItemId());
            return new InventoryDtos.PurchaseItemDto(
                    Objects.requireNonNull(pi.getId()),
                    pi.getItemId(),
                    med != null ? med.brandName() : "Item #" + pi.getItemId(),
                    med != null ? med.genericSalt() : "",
                    pi.getBatchId(),
                    pi.getBatchNumber(),
                    pi.getExpiryDate(),
                    pi.getPacksQuantity(),
                    pi.getFreePacksQuantity(),
                    pi.getUnitsPerPack(),
                    pi.getBaseUnitsAdded(),
                    pi.getPurchaseRatePerPack(),
                    pi.getMrpPerPack(),
                    pi.getTaxRatePercent(),
                    pi.getLineTotal()
            );
        }).toList();

        return new InventoryDtos.PurchaseInvoiceDto(
                Objects.requireNonNull(inv.getId()),
                inv.getSupplierId(),
                supplierName,
                inv.getInvoiceNumber(),
                inv.getInvoiceDate(),
                inv.getTerminalCode(),
                inv.getEnteredByUsername(),
                inv.getNotes(),
                inv.getSubtotal(),
                inv.getTaxAmount(),
                inv.getTotalAmount(),
                inv.getCreatedAt(),
                itemDtos,
                inv.getPaymentStatus(),
                inv.getPaymentMode(),
                inv.getAmountPaid(),
                inv.getBalancePayable(),
                inv.getCreditDays(),
                inv.getDueDate(),
                inv.getPaymentReference(),
                paymentSplits
        );
    }

    private static final List<UniversalRevisionService.FieldSpec> SUPPLIER_FIELD_SPECS = List.of(
            UniversalRevisionService.FieldSpec.of("name", "Supplier Name"),
            UniversalRevisionService.FieldSpec.of("contactPerson", "Contact Person"),
            UniversalRevisionService.FieldSpec.of("phone", "Phone"),
            UniversalRevisionService.FieldSpec.of("taxId", "PAN / Tax ID"),
            UniversalRevisionService.FieldSpec.of("gstVatNumber", "GST / VAT Number"),
            UniversalRevisionService.FieldSpec.of("defaultCreditDays", "Default Credit Days"),
            UniversalRevisionService.FieldSpec.of("bankOrUpiDetails", "Bank / UPI Details"),
            UniversalRevisionService.FieldSpec.of("address", "Address"),
            UniversalRevisionService.FieldSpec.of("active", "Active Status")
    );

    private static final List<UniversalRevisionService.FieldSpec> BATCH_FIELD_SPECS = List.of(
            UniversalRevisionService.FieldSpec.of("batchNumber", "Batch #"),
            UniversalRevisionService.FieldSpec.of("expiryDate", "Expiry Date"),
            UniversalRevisionService.FieldSpec.of("mrpPerPack", "MRP / Pack"),
            UniversalRevisionService.FieldSpec.of("purchaseRatePerPack", "Purchase Cost / Pack"),
            UniversalRevisionService.FieldSpec.of("baseUnitsAvailable", "Available Base Units")
    );

    private static final List<UniversalRevisionService.FieldSpec> PURCHASE_FIELD_SPECS = List.of(
            UniversalRevisionService.FieldSpec.of("invoiceNumber", "Invoice #"),
            UniversalRevisionService.FieldSpec.of("invoiceDate", "Invoice Date"),
            UniversalRevisionService.FieldSpec.of("creditDays", "Credit Days"),
            UniversalRevisionService.FieldSpec.of("dueDate", "Due Date"),
            UniversalRevisionService.FieldSpec.of("notes", "Notes"),
            UniversalRevisionService.FieldSpec.of("paymentStatus", "Payment Status"),
            UniversalRevisionService.FieldSpec.of("totalAmount", "Invoice Total")
    );

    private static Map<String, Object> supplierSnapshot(Supplier s) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("name", s.getName());
        snap.put("contactPerson", s.getContactPerson());
        snap.put("phone", s.getPhone());
        snap.put("taxId", s.getTaxId());
        snap.put("gstVatNumber", s.getGstVatNumber());
        snap.put("defaultCreditDays", s.getDefaultCreditDays());
        snap.put("bankOrUpiDetails", s.getBankOrUpiDetails());
        snap.put("address", s.getAddress());
        snap.put("active", s.isActive());
        return snap;
    }

    private static Map<String, Object> batchSnapshot(StockBatch b) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("batchNumber", b.getBatchNumber());
        snap.put("expiryDate", String.valueOf(b.getExpiryDate()));
        snap.put("mrpPerPack", b.getMrpPerPack());
        snap.put("purchaseRatePerPack", b.getPurchaseRatePerPack());
        snap.put("baseUnitsAvailable", b.getBaseUnitsAvailable());
        return snap;
    }

    private static Map<String, Object> purchaseSnapshot(PurchaseInvoice inv) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("invoiceNumber", inv.getInvoiceNumber());
        snap.put("invoiceDate", String.valueOf(inv.getInvoiceDate()));
        snap.put("creditDays", inv.getCreditDays());
        snap.put("dueDate", inv.getDueDate() != null ? String.valueOf(inv.getDueDate()) : null);
        snap.put("notes", inv.getNotes());
        snap.put("paymentStatus", inv.getPaymentStatus());
        snap.put("totalAmount", inv.getTotalAmount());
        return snap;
    }

    private InventoryDtos.StockAdjustmentDto toAdjustmentDto(
            StockAdjustment adj,
            String itemBrandName,
            String batchNumber
    ) {
        return new InventoryDtos.StockAdjustmentDto(
                Objects.requireNonNull(adj.getId()),
                adj.getBatchId(),
                adj.getItemId(),
                itemBrandName,
                batchNumber,
                adj.getDeltaBaseUnits(),
                adj.getPreviousBaseUnits(),
                adj.getNewBaseUnits(),
                adj.getAdjustmentType(),
                adj.getReason(),
                adj.getAdjustedBy(),
                adj.getTerminalCode(),
                adj.getCreatedAt()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> getLatestPurchaseRates() {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<StockBatch> batches = stockBatchRepository.findAll().stream()
                .filter(b -> tenantId.equals(b.getTenantId()) && b.getPurchaseRatePerPack().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator.comparing(StockBatch::getCreatedAt).reversed())
                .toList();
        Map<Long, BigDecimal> rates = new LinkedHashMap<>();
        for (StockBatch b : batches) {
            rates.putIfAbsent(b.getItemId(), b.getPurchaseRatePerPack().setScale(2, RoundingMode.HALF_UP));
        }
        return rates;
    }
}
