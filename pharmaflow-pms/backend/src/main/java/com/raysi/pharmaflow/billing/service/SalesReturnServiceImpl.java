package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.dto.SalesReturnDtos;
import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.SalesBill;
import com.raysi.pharmaflow.billing.model.SalesBillItem;
import com.raysi.pharmaflow.billing.model.SalesReturn;
import com.raysi.pharmaflow.billing.model.SalesReturnItem;
import com.raysi.pharmaflow.billing.repository.SalesBillRepository;
import com.raysi.pharmaflow.billing.repository.SalesReturnRepository;
import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.ConcurrencyConflictException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.service.ComplianceService;
import com.raysi.pharmaflow.customer.service.CustomerService;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class SalesReturnServiceImpl implements SalesReturnService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int MAX_RETRIES = 4;
    private static final Set<String> VALID_REASONS = Set.of(
            "WRONG_MEDICINE", "DOCTOR_CHANGED_RX", "EXCESS_QUANTITY",
            "ADVERSE_REACTION", "DAMAGED_DEFECTIVE", "NEAR_EXPIRY_COMPLAINT", "OTHER"
    );
    private static final Set<String> VALID_REFUND_MODES = Set.of(
            "CASH", "QR_DIGITAL", "CUSTOMER_CREDIT_NOTE"
    );
    private static final Set<String> VALID_DISPOSITIONS = Set.of(
            "RESELLABLE_TO_BATCH", "QUARANTINE_DAMAGED", "QUARANTINE_EXPIRED"
    );

    private final SalesReturnRepository salesReturnRepository;
    private final SalesBillRepository salesBillRepository;
    private final CatalogService catalogService;
    private final InventoryService inventoryService;
    private final ComplianceService complianceService;
    private final CustomerService customerService;
    private final TenantService tenantService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public SalesReturnServiceImpl(
            SalesReturnRepository salesReturnRepository,
            SalesBillRepository salesBillRepository,
            CatalogService catalogService,
            InventoryService inventoryService,
            ComplianceService complianceService,
            CustomerService customerService,
            TenantService tenantService,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate
    ) {
        this.salesReturnRepository = salesReturnRepository;
        this.salesBillRepository = salesBillRepository;
        this.catalogService = catalogService;
        this.inventoryService = inventoryService;
        this.complianceService = complianceService;
        this.customerService = customerService;
        this.tenantService = tenantService;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public SalesReturnDtos.SalesReturnDto createSalesReturn(SalesReturnDtos.CreateSalesReturnRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                SalesReturnDtos.SalesReturnDto dto = transactionTemplate.execute(
                        status -> executeCreateReturn(tenantId, request)
                );
                if (dto != null) {
                    return dto;
                }
            } catch (ObjectOptimisticLockingFailureException ex) {
                if (attempt == MAX_RETRIES) {
                    throw new ConcurrencyConflictException("Concurrent stock batch update prevented sales return completion. Retry.");
                }
            }
        }
        throw new ConcurrencyConflictException("Unable to process sales return due to optimistic lock conflict.");
    }

    private SalesReturnDtos.SalesReturnDto executeCreateReturn(
            UUID tenantId,
            SalesReturnDtos.CreateSalesReturnRequest request
    ) {
        String reason = request.returnReason().trim().toUpperCase(Locale.ROOT);
        if (!VALID_REASONS.contains(reason)) {
            throw new BusinessRuleException("INVALID_RETURN_REASON", "Unsupported return reason: " + reason);
        }
        String refundMode = request.refundMode().trim().toUpperCase(Locale.ROOT);
        if (!VALID_REFUND_MODES.contains(refundMode)) {
            throw new BusinessRuleException("INVALID_REFUND_MODE", "Unsupported refund mode: " + refundMode);
        }

        SalesBill originalBill = null;
        Map<Long, SalesBillItem> billItemMap = new LinkedHashMap<>();
        Map<Long, Long> runningReturned = new LinkedHashMap<>();

        if (request.originalBillId() != null) {
            originalBill = salesBillRepository.findByIdAndTenantId(request.originalBillId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Original invoice not found: " + request.originalBillId()));
            if (originalBill.getStatus() != BillStatus.FINALIZED) {
                throw new BusinessRuleException("INVALID_RETURN_SOURCE",
                        "Sales returns can only reference FINALIZED invoices (status: " + originalBill.getStatus() + ").");
            }
            for (SalesBillItem bi : originalBill.getItems()) {
                Long biId = Objects.requireNonNull(bi.getId());
                billItemMap.put(biId, bi);
                runningReturned.put(biId, bi.getReturnedBaseUnits());
            }

            // Aggregate per billItemId up front so duplicate lines cannot bypass limit
            Map<Long, Long> requestedPerBillItem = new LinkedHashMap<>();
            for (SalesReturnDtos.CreateSalesReturnLineRequest lineReq : request.items()) {
                if (lineReq.originalBillItemId() == null) {
                    throw new BusinessRuleException("MISSING_BILL_ITEM_ID",
                            "originalBillItemId is required when returning against invoice " + originalBill.getInvoiceNumber());
                }
                SalesBillItem matched = billItemMap.get(lineReq.originalBillItemId());
                if (matched == null) {
                    throw new BusinessRuleException("BILL_ITEM_MISMATCH",
                            "Invoice item #" + lineReq.originalBillItemId() + " does not belong to " + originalBill.getInvoiceNumber());
                }
                requestedPerBillItem.merge(lineReq.originalBillItemId(), lineReq.returnedBaseUnits(), Long::sum);
            }

            for (Map.Entry<Long, Long> entry : requestedPerBillItem.entrySet()) {
                SalesBillItem bi = billItemMap.get(entry.getKey());
                long returnable = bi.getBaseUnitsDeducted() - bi.getReturnedBaseUnits();
                if (entry.getValue() > returnable) {
                    throw new BusinessRuleException(
                            "OVER_RETURN_FORBIDDEN",
                            "Over-return rejected for " + bi.getItemBrandName() + ": requested " + entry.getValue()
                                    + " base units, remaining returnable is " + returnable
                                    + " (billed " + bi.getBaseUnitsDeducted() + ", already returned " + bi.getReturnedBaseUnits() + ")."
                    );
                }
            }
        }

        Set<Long> itemIds = request.items().stream()
                .map(SalesReturnDtos.CreateSalesReturnLineRequest::itemId)
                .collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        for (Long itemId : itemIds) {
            if (!catalogMap.containsKey(itemId)) {
                throw new NotFoundException("Medicine item not found: " + itemId);
            }
        }

        boolean hasControlled = catalogMap.values().stream().anyMatch(m -> m.drugSchedule().isControlled());
        String supervisorApprovedBy = null;
        if (hasControlled) {
            supervisorApprovedBy = tenantService.verifySupervisorPin(
                    request.supervisorPin() != null ? request.supervisorPin() : ""
            );
        }

        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        Long actorId = SecurityUtils.currentUser().id();
        String actorUsername = SecurityUtils.currentUsername();

        String custName = request.customerName() != null && !request.customerName().isBlank()
                ? request.customerName().trim()
                : (originalBill != null ? originalBill.getCustomerName() : "Walk-in Customer");
        String custPhone = request.customerPhone() != null && !request.customerPhone().isBlank()
                ? request.customerPhone().trim()
                : (originalBill != null ? originalBill.getCustomerPhone() : "");

        Long requestedOrBillCustId = request.customerId() != null
                ? request.customerId()
                : (originalBill != null ? originalBill.getCustomerId() : null);
        Long resolvedCustomerId = customerService.resolveOrCreateCustomer(requestedOrBillCustId, custName, custPhone);

        SalesReturn salesReturn = new SalesReturn();
        salesReturn.setTenantId(tenantId);
        salesReturn.setOriginalBillId(originalBill != null ? originalBill.getId() : null);
        salesReturn.setOriginalInvoiceNumber(originalBill != null ? originalBill.getInvoiceNumber() : null);
        salesReturn.setTerminalId(terminal.id());
        salesReturn.setTerminalCode(terminal.code());
        salesReturn.setTerminalDisplayName(terminal.displayName());
        salesReturn.setProcessedByUserId(actorId);
        salesReturn.setProcessedByUsername(actorUsername);
        salesReturn.setCustomerId(resolvedCustomerId);
        salesReturn.setCustomerName(custName);
        salesReturn.setCustomerPhone(custPhone);
        salesReturn.setReturnReason(reason);
        salesReturn.setRefundMode(refundMode);
        salesReturn.setSupervisorApprovedBy(supervisorApprovedBy);
        salesReturn.setNotes(request.notes() != null ? request.notes().trim() : "");
        salesReturn.setCreatedAt(Instant.now());

        BigDecimal subtotalRefund = BigDecimal.ZERO;
        BigDecimal discountReversedTotal = BigDecimal.ZERO;
        BigDecimal taxRefundTotal = BigDecimal.ZERO;

        record PendingQuarantine(Long itemId, Long batchId, long baseUnits, String sourceType, String reason) {}
        List<PendingQuarantine> quarantineQueue = new ArrayList<>();
        List<ComplianceDtos.RecordControlledReturnCommand> controlledQueue = new ArrayList<>();

        for (SalesReturnDtos.CreateSalesReturnLineRequest lineReq : request.items()) {
            String disposition = lineReq.stockDisposition().trim().toUpperCase(Locale.ROOT);
            if (!VALID_DISPOSITIONS.contains(disposition)) {
                throw new BusinessRuleException("INVALID_DISPOSITION", "Unsupported stock disposition: " + disposition);
            }

            CatalogDtos.MedicineItemDto med = Objects.requireNonNull(catalogMap.get(lineReq.itemId()));
            Long resolvedBatchId;
            String batchNumber;
            @Nullable LocalDate expiryDate;
            int unitsPerPack;
            BigDecimal mrpPerPack;
            BigDecimal grossRefund;
            BigDecimal discountReversed;
            BigDecimal taxableRefund;
            BigDecimal taxRatePercent;
            BigDecimal taxRefund;
            BigDecimal lineRefund;

            if (originalBill != null) {
                SalesBillItem src = Objects.requireNonNull(billItemMap.get(lineReq.originalBillItemId()));
                if (!Objects.equals(src.getItemId(), med.id())) {
                    throw new BusinessRuleException("LINE_MEDICINE_MISMATCH",
                            "Returned medicine does not match invoice line #" + src.getId());
                }
                resolvedBatchId = src.getBatchId() != null ? src.getBatchId() : lineReq.batchId();
                if (!Objects.equals(resolvedBatchId, lineReq.batchId())) {
                    throw new BusinessRuleException("LINE_BATCH_MISMATCH",
                            "Returned batch must match original dispensed batch #" + resolvedBatchId);
                }

                long billed = src.getBaseUnitsDeducted();
                long oldRet = runningReturned.getOrDefault(src.getId(), 0L);
                long newRet = oldRet + lineReq.returnedBaseUnits();
                runningReturned.put(src.getId(), newRet);
                src.setReturnedBaseUnits(newRet);

                grossRefund = prorate(src.getLineGrossAmount(), newRet, billed)
                        .subtract(prorate(src.getLineGrossAmount(), oldRet, billed));
                taxableRefund = prorate(src.getTaxableAmount(), newRet, billed)
                        .subtract(prorate(src.getTaxableAmount(), oldRet, billed));
                taxRefund = prorate(src.getTaxAmount(), newRet, billed)
                        .subtract(prorate(src.getTaxAmount(), oldRet, billed));
                discountReversed = grossRefund.subtract(taxableRefund).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
                lineRefund = taxableRefund.add(taxRefund).setScale(2, RoundingMode.HALF_UP);

                batchNumber = src.getBatchNumber() != null ? src.getBatchNumber() : "";
                expiryDate = src.getExpiryDate();
                unitsPerPack = src.getUnitsPerPack();
                mrpPerPack = src.getUnitMrpPerPack();
                taxRatePercent = src.getTaxRatePercent();
            } else {
                InventoryDtos.StockBatchSnapshotDto snap = inventoryService.getBatchSnapshotForReturn(med.id(), lineReq.batchId());
                resolvedBatchId = snap.batchId();
                batchNumber = snap.batchNumber();
                expiryDate = snap.expiryDate();
                unitsPerPack = snap.unitsPerPackSnapshot();
                mrpPerPack = snap.mrpPerPack();
                taxRatePercent = med.taxRatePercent().setScale(2, RoundingMode.HALF_UP);

                grossRefund = mrpPerPack.multiply(BigDecimal.valueOf(lineReq.returnedBaseUnits()))
                        .divide(BigDecimal.valueOf(unitsPerPack), 2, RoundingMode.HALF_UP);
                discountReversed = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                taxRefund = grossRefund.multiply(taxRatePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
                lineRefund = grossRefund.add(taxRefund).setScale(2, RoundingMode.HALF_UP);
            }

            if ("RESELLABLE_TO_BATCH".equals(disposition)) {
                InventoryDtos.StockBatchSnapshotDto updatedBatch = inventoryService.restoreBatchForResellableReturn(
                        resolvedBatchId,
                        lineReq.returnedBaseUnits()
                );
                batchNumber = updatedBatch.batchNumber();
                expiryDate = updatedBatch.expiryDate();
            } else {
                String qSource = "QUARANTINE_EXPIRED".equals(disposition) ? "SALES_RETURN" : "SALES_RETURN";
                quarantineQueue.add(new PendingQuarantine(
                        med.id(),
                        resolvedBatchId,
                        lineReq.returnedBaseUnits(),
                        qSource,
                        "Sales Return (" + reason + " · " + disposition + ")"
                ));
            }

            subtotalRefund = subtotalRefund.add(grossRefund);
            discountReversedTotal = discountReversedTotal.add(discountReversed);
            taxRefundTotal = taxRefundTotal.add(taxRefund);

            SalesReturnItem rItem = new SalesReturnItem();
            rItem.setTenantId(tenantId);
            rItem.setOriginalBillItemId(lineReq.originalBillItemId());
            rItem.setItemId(med.id());
            rItem.setBatchId(resolvedBatchId);
            rItem.setBrandName(med.brandName());
            rItem.setGenericSalt(med.genericSalt());
            rItem.setBatchNumber(batchNumber);
            rItem.setExpiryDate(expiryDate);
            rItem.setUnitsPerPack(unitsPerPack);
            rItem.setReturnedBaseUnits(lineReq.returnedBaseUnits());
            rItem.setUnitPriceAtSale(mrpPerPack);
            rItem.setDiscountReversed(discountReversed);
            rItem.setTaxRatePercent(taxRatePercent);
            rItem.setTaxRefund(taxRefund);
            rItem.setLineRefundAmount(lineRefund);
            rItem.setStockDisposition(disposition);
            salesReturn.addItem(rItem);

            if (med.drugSchedule().isControlled()) {
                controlledQueue.add(new ComplianceDtos.RecordControlledReturnCommand(
                        originalBill != null ? originalBill.getId() : null,
                        0L,
                        "",
                        med.id(),
                        med.brandName(),
                        med.genericSalt(),
                        med.drugSchedule(),
                        batchNumber,
                        expiryDate != null ? expiryDate : LocalDate.now(),
                        lineReq.returnedBaseUnits(),
                        InventoryService.formatStockDisplay(lineReq.returnedBaseUnits(), unitsPerPack, med.dosageForm(), med.unitType()),
                        custName,
                        custPhone,
                        actorUsername,
                        Objects.requireNonNull(supervisorApprovedBy),
                        terminal.code()
                ));
            }
        }

        BigDecimal netRefund = subtotalRefund.subtract(discountReversedTotal).add(taxRefundTotal)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        if ("CUSTOMER_CREDIT_NOTE".equals(refundMode)) {
            if (resolvedCustomerId == null) {
                throw new BusinessRuleException(
                        "CUSTOMER_REQUIRED_FOR_CREDIT_NOTE",
                        "Select or enter customer phone details to issue a Customer Credit Note."
                );
            }
            customerService.applyCreditNoteRefund(resolvedCustomerId, netRefund);
        }

        if (originalBill != null) {
            salesBillRepository.saveAndFlush(originalBill);
        }

        Long seq = salesReturnRepository.nextSalesReturnSequenceForTenant(tenantId);
        String returnNumber = "SRN-" + storeSettings.fiscalYearCode() + "-" + String.format("%06d", seq);

        salesReturn.setReturnNumber(returnNumber);
        salesReturn.setSubtotalRefund(subtotalRefund.setScale(2, RoundingMode.HALF_UP));
        salesReturn.setDiscountReversed(discountReversedTotal.setScale(2, RoundingMode.HALF_UP));
        salesReturn.setTaxRefund(taxRefundTotal.setScale(2, RoundingMode.HALF_UP));
        salesReturn.setNetRefundAmount(netRefund);

        SalesReturn saved = salesReturnRepository.saveAndFlush(salesReturn);
        Long savedId = Objects.requireNonNull(saved.getId());

        for (PendingQuarantine pq : quarantineQueue) {
            inventoryService.recordSalesReturnQuarantine(
                    pq.itemId(),
                    pq.batchId(),
                    savedId,
                    pq.baseUnits(),
                    pq.sourceType(),
                    pq.reason() + " · " + returnNumber
            );
        }

        if (!controlledQueue.isEmpty()) {
            List<ComplianceDtos.RecordControlledReturnCommand> finalizedCommands = controlledQueue.stream()
                    .map(c -> new ComplianceDtos.RecordControlledReturnCommand(
                            c.billId(),
                            savedId,
                            returnNumber,
                            c.itemId(),
                            c.brandName(),
                            c.genericSalt(),
                            c.drugSchedule(),
                            c.batchNumber(),
                            c.expiryDate(),
                            c.quantityReturnedBaseUnits(),
                            c.unitsDisplay(),
                            c.patientName(),
                            c.patientPhone(),
                            c.processedBy(),
                            c.supervisorApprovedBy(),
                            c.terminalCode()
                    ))
                    .toList();
            complianceService.recordControlledReturns(finalizedCommands);
        }

        SalesReturnDtos.SalesReturnDto dto = toDto(saved, catalogMap, storeSettings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SALES_RETURN,
                "SalesReturn",
                String.valueOf(savedId),
                actorUsername,
                terminal.code(),
                "Processed Sales Return " + returnNumber
                        + (originalBill != null ? " against " + originalBill.getInvoiceNumber() : " (Walk-in)")
                        + " · Net refund " + netRefund + " (" + refundMode + ")",
                null,
                dto
        ));

        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesReturnDtos.SalesReturnDto> listReturns(@Nullable String q) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        List<SalesReturn> list = salesReturnRepository.searchReturns(tenantId, query).stream().limit(100).toList();
        return mapReturnList(list);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesReturnDtos.SalesReturnDto> listReturnsForBill(Long billId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        return mapReturnList(salesReturnRepository.findByTenantIdAndOriginalBillIdOrderByCreatedAtDesc(tenantId, billId));
    }

    @Override
    @Transactional(readOnly = true)
    public SalesReturnDtos.SalesReturnDto getReturn(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        SalesReturn sr = salesReturnRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Sales return not found: " + id));
        return mapReturnList(List.of(sr)).getFirst();
    }

    private List<SalesReturnDtos.SalesReturnDto> mapReturnList(List<SalesReturn> returns) {
        if (returns.isEmpty()) {
            return List.of();
        }
        Set<Long> itemIds = returns.stream()
                .flatMap(r -> r.getItems().stream())
                .map(SalesReturnItem::getItemId)
                .collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        return returns.stream().map(sr -> toDto(sr, catalogMap, storeSettings)).toList();
    }

    private BigDecimal prorate(BigDecimal fullAmount, long units, long totalUnits) {
        if (units <= 0 || totalUnits <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (units >= totalUnits) {
            return fullAmount.setScale(2, RoundingMode.HALF_UP);
        }
        return fullAmount.multiply(BigDecimal.valueOf(units))
                .divide(BigDecimal.valueOf(totalUnits), 2, RoundingMode.HALF_UP);
    }

    private SalesReturnDtos.SalesReturnDto toDto(
            SalesReturn sr,
            Map<Long, CatalogDtos.MedicineItemDto> catalogMap,
            TenantDtos.StoreSettingsDto storeSettings
    ) {
        List<SalesReturnDtos.SalesReturnItemDto> itemDtos = sr.getItems().stream().map(i -> {
            CatalogDtos.MedicineItemDto med = catalogMap.get(i.getItemId());
            String display = med != null
                    ? InventoryService.formatStockDisplay(i.getReturnedBaseUnits(), i.getUnitsPerPack(), med.dosageForm(), med.unitType())
                    : i.getReturnedBaseUnits() + " units";
            return new SalesReturnDtos.SalesReturnItemDto(
                    Objects.requireNonNull(i.getId()),
                    i.getOriginalBillItemId(),
                    i.getItemId(),
                    i.getBatchId(),
                    i.getBrandName(),
                    i.getGenericSalt(),
                    i.getBatchNumber(),
                    i.getExpiryDate(),
                    i.getUnitsPerPack(),
                    i.getReturnedBaseUnits(),
                    display,
                    i.getUnitPriceAtSale(),
                    i.getDiscountReversed(),
                    i.getTaxRatePercent(),
                    i.getTaxRefund(),
                    i.getLineRefundAmount(),
                    i.getStockDisposition()
            );
        }).toList();

        return new SalesReturnDtos.SalesReturnDto(
                Objects.requireNonNull(sr.getId()),
                sr.getReturnNumber(),
                sr.getOriginalBillId(),
                sr.getOriginalInvoiceNumber(),
                sr.getTerminalId(),
                sr.getTerminalCode(),
                sr.getTerminalDisplayName(),
                sr.getProcessedByUserId(),
                sr.getProcessedByUsername(),
                sr.getCustomerId(),
                sr.getCustomerName(),
                sr.getCustomerPhone(),
                sr.getReturnReason(),
                sr.getRefundMode(),
                sr.getSubtotalRefund(),
                sr.getDiscountReversed(),
                sr.getTaxRefund(),
                sr.getNetRefundAmount(),
                sr.getSupervisorApprovedBy(),
                sr.getNotes(),
                sr.getCreatedAt(),
                itemDtos,
                storeSettings
        );
    }
}
