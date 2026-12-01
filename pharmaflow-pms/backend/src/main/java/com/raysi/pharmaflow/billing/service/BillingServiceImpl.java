package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.billing.dto.SalesReturnDtos;
import com.raysi.pharmaflow.billing.model.BillPayment;
import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.PaymentMode;
import com.raysi.pharmaflow.billing.model.SalesBill;
import com.raysi.pharmaflow.billing.model.SalesBillItem;
import com.raysi.pharmaflow.billing.repository.SalesBillRepository;
import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.ConcurrencyConflictException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.service.ComplianceService;
import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.service.CustomerService;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import com.raysi.pharmaflow.inventory.service.InventoryService;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class BillingServiceImpl implements BillingService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int MAX_OPTIMISTIC_RETRIES = 5;

    private final SalesBillRepository salesBillRepository;
    private final CatalogService catalogService;
    private final InventoryService inventoryService;
    private final ComplianceService complianceService;
    private final TenantService tenantService;
    private final CustomerService customerService;
    private final SalesReturnService salesReturnService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readCommittedTxTemplate;
    private final ObjectMapper objectMapper;

    public BillingServiceImpl(
            SalesBillRepository salesBillRepository,
            CatalogService catalogService,
            InventoryService inventoryService,
            ComplianceService complianceService,
            TenantService tenantService,
            CustomerService customerService,
            SalesReturnService salesReturnService,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper
    ) {
        this.salesBillRepository = salesBillRepository;
        this.catalogService = catalogService;
        this.inventoryService = inventoryService;
        this.complianceService = complianceService;
        this.tenantService = tenantService;
        this.customerService = customerService;
        this.salesReturnService = salesReturnService;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.readCommittedTxTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionTemplate.getTransactionManager())
        );
        this.readCommittedTxTemplate.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.objectMapper = objectMapper;
    }

    @Override
    public BillingDtos.SalesBillDto finalizeBill(BillingDtos.FinalizeBillRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRIES; attempt++) {
            try {
                BillingDtos.SalesBillDto result = readCommittedTxTemplate.execute(status -> executeFinalizeBill(tenantId, request));
                if (result != null) {
                    return result;
                }
            } catch (ObjectOptimisticLockingFailureException | org.springframework.dao.PessimisticLockingFailureException ex) {
                if (attempt == MAX_OPTIMISTIC_RETRIES) {
                    throw new ConcurrencyConflictException("Stock batch was updated concurrently by another terminal. Please retry checkout.");
                }
                try {
                    Thread.sleep(5L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new ConcurrencyConflictException("Checkout interrupted while resolving stock lock conflict.");
                }
            }
        }
        throw new ConcurrencyConflictException("Unable to finalize bill due to concurrent stock contention.");
    }

    private BillingDtos.SalesBillDto executeFinalizeBill(UUID tenantId, BillingDtos.FinalizeBillRequest request) {
        Set<Long> itemIds = request.items().stream().map(BillingDtos.BillLineRequest::itemId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        for (Long itemId : itemIds) {
            CatalogDtos.MedicineItemDto med = catalogMap.get(itemId);
            if (med == null || !med.active()) {
                throw new NotFoundException("Active medicine item not found: " + itemId);
            }
        }

        boolean hasControlled = catalogMap.values().stream().anyMatch(m -> m.drugSchedule().isControlled());
        complianceService.validateControlledDetailsIfRequired(hasControlled, request.controlledPatientDetails());

        List<InventoryDtos.BatchAllocationRequest> allocationRequests = new ArrayList<>(request.items().size());
        for (int i = 0; i < request.items().size(); i++) {
            BillingDtos.BillLineRequest line = request.items().get(i);
            allocationRequests.add(new InventoryDtos.BatchAllocationRequest(
                    i,
                    line.itemId(),
                    line.requestedBatchId(),
                    line.sellUnitMode(),
                    line.quantity()
            ));
        }

        // Allocate & flush stock changes first so any @Version conflict happens before drawing invoice sequence.
        List<InventoryDtos.AllocatedBatchSlice> allocatedSlices = inventoryService.allocateForSale(allocationRequests);

        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        Long seq = salesBillRepository.nextInvoiceSequenceForTenant(tenantId);
        String invoiceNumber = "INV-" + storeSettings.fiscalYearCode() + "-" + String.format("%06d", seq);

        SalesBill bill;
        if (request.heldBillId() != null) {
            bill = salesBillRepository.findByIdAndTenantId(request.heldBillId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Held bill not found: " + request.heldBillId()));
            if (bill.getStatus() != BillStatus.HELD) {
                throw new BusinessRuleException("INVALID_HELD_BILL", "Bill #" + request.heldBillId() + " is not in HELD status.");
            }
            bill.getItems().clear();
            bill.getPayments().clear();
            salesBillRepository.flush();
        } else {
            bill = new SalesBill();
            bill.setTenantId(tenantId);
            bill.setCreatedAt(Instant.now());
        }

        Instant now = Instant.now();
        String username = SecurityUtils.currentUsername();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        String terminalCode = terminal.code();

        Long resolvedCustomerId = customerService.resolveOrCreateCustomer(
                request.customerId(),
                request.customerName(),
                request.customerPhone()
        );

        bill.setInvoiceNumber(invoiceNumber);
        bill.setStatus(BillStatus.FINALIZED);
        bill.setTerminalId(terminal.id());
        bill.setTerminalCode(terminalCode);
        bill.setTerminalDisplayName(terminal.displayName());
        bill.setCashierUsername(username);
        bill.setCustomerId(resolvedCustomerId);
        bill.setCustomerName(normalizeCustomerName(request.customerName()));
        bill.setCustomerPhone(request.customerPhone() != null ? request.customerPhone().trim() : "");
        bill.setHoldLabel(null);
        bill.setNotes(request.notes() != null ? request.notes().trim() : "");
        bill.setHeldControlledMetadata(serializeControlledDetails(request.controlledPatientDetails()));
        bill.setFinalizedAt(now);
        bill.setUpdatedAt(now);

        BigDecimal billDiscountPercent = request.billDiscountPercent() != null
                ? request.billDiscountPercent().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        bill.setBillDiscountPercent(billDiscountPercent);

        record SliceDraft(
                InventoryDtos.AllocatedBatchSlice slice,
                CatalogDtos.MedicineItemDto med,
                BigDecimal lineGross,
                BigDecimal discPct,
                BigDecimal lineDisc,
                BigDecimal netAfterLineDisc,
                @Nullable Integer courseDays
        ) {}

        List<SliceDraft> drafts = new ArrayList<>(allocatedSlices.size());
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal lineDiscTotal = BigDecimal.ZERO;

        for (InventoryDtos.AllocatedBatchSlice slice : allocatedSlices) {
            CatalogDtos.MedicineItemDto med = Objects.requireNonNull(catalogMap.get(slice.itemId()));
            BillingDtos.BillLineRequest srcLine = request.items().get(slice.requestIndex());
            BigDecimal discPct = srcLine.discountPercent() != null
                    ? srcLine.discountPercent().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            BigDecimal lineGross = computeLineGross(
                    slice.mrpPerPack(),
                    slice.effectiveSellMode(),
                    slice.effectiveQuantity(),
                    slice.unitsPerPackSnapshot()
            );
            BigDecimal lineDisc = lineGross.multiply(discPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal netAfterLine = lineGross.subtract(lineDisc);

            subtotal = subtotal.add(lineGross);
            lineDiscTotal = lineDiscTotal.add(lineDisc);
            drafts.add(new SliceDraft(slice, med, lineGross, discPct, lineDisc, netAfterLine, srcLine.courseDays()));
        }

        BigDecimal netAfterLineDiscountsTotal = subtotal.subtract(lineDiscTotal);
        BigDecimal billDiscountAmount = netAfterLineDiscountsTotal.multiply(billDiscountPercent)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);

        BigDecimal allocatedBillDisc = BigDecimal.ZERO;
        BigDecimal taxableTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (int i = 0; i < drafts.size(); i++) {
            SliceDraft d = drafts.get(i);
            BigDecimal billDiscShare;
            if (billDiscountAmount.compareTo(BigDecimal.ZERO) == 0 || netAfterLineDiscountsTotal.compareTo(BigDecimal.ZERO) == 0) {
                billDiscShare = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else if (i == drafts.size() - 1) {
                billDiscShare = billDiscountAmount.subtract(allocatedBillDisc);
            } else {
                billDiscShare = billDiscountAmount.multiply(d.netAfterLineDisc())
                        .divide(netAfterLineDiscountsTotal, 2, RoundingMode.HALF_UP);
            }
            allocatedBillDisc = allocatedBillDisc.add(billDiscShare);

            BigDecimal taxable = d.netAfterLineDisc().subtract(billDiscShare).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxRate = d.med().taxRatePercent().setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxAmt = taxable.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = taxable.add(taxAmt);

            taxableTotal = taxableTotal.add(taxable);
            taxTotal = taxTotal.add(taxAmt);

            SalesBillItem itemEntity = new SalesBillItem();
            itemEntity.setTenantId(tenantId);
            itemEntity.setItemId(d.med().id());
            itemEntity.setBatchId(d.slice().batchId());
            itemEntity.setRequestedBatchId(d.slice().requestedBatchId());
            itemEntity.setItemBrandName(d.med().brandName());
            itemEntity.setItemGenericSalt(d.med().genericSalt());
            itemEntity.setDosageForm(d.med().dosageForm());
            itemEntity.setUnitType(d.med().unitType());
            itemEntity.setDrugSchedule(d.med().drugSchedule());
            itemEntity.setBatchNumber(d.slice().batchNumber());
            itemEntity.setExpiryDate(d.slice().expiryDate());
            itemEntity.setSellUnitMode(d.slice().effectiveSellMode());
            itemEntity.setQuantity(d.slice().effectiveQuantity());
            itemEntity.setUnitsPerPack(d.slice().unitsPerPackSnapshot());
            itemEntity.setBaseUnitsDeducted(d.slice().baseUnitsDeducted());
            itemEntity.setUnitMrpPerPack(d.slice().mrpPerPack());
            itemEntity.setLineGrossAmount(d.lineGross());
            itemEntity.setDiscountPercent(d.discPct());
            itemEntity.setDiscountAmount(d.lineDisc());
            itemEntity.setTaxableAmount(taxable);
            itemEntity.setTaxRatePercent(taxRate);
            itemEntity.setTaxAmount(taxAmt);
            itemEntity.setLineTotal(lineTotal);
            Integer resolvedCourseDays = d.courseDays() != null && d.courseDays() > 0
                    ? d.courseDays()
                    : d.med().defaultCourseDays();
            itemEntity.setCourseDays(resolvedCourseDays);
            if (resolvedCourseDays != null && resolvedCourseDays > 0) {
                itemEntity.setExpectedRefillDate(LocalDate.now().plusDays(resolvedCourseDays));
            }
            bill.addItem(itemEntity);
        }

        BigDecimal grandTotal = taxableTotal.add(taxTotal).setScale(2, RoundingMode.HALF_UP);

        BigDecimal nonCreditPaid = BigDecimal.ZERO;
        BigDecimal explicitCreditAmount = BigDecimal.ZERO;
        BigDecimal primaryInrRate = BigDecimal.ZERO;
        String baseCurrency = normalizeCurrency(storeSettings.baseCurrency(), "NPR");
        String secondaryCurrency = normalizeCurrency(storeSettings.secondaryCurrencyCode(), "INR");
        BigDecimal configuredSecondaryRate = "CUSTOM".equalsIgnoreCase(storeSettings.fxRateMode())
                ? storeSettings.customFxRate()
                : storeSettings.officialPeggedRate();
        if (configuredSecondaryRate == null || configuredSecondaryRate.compareTo(BigDecimal.ZERO) <= 0) {
            configuredSecondaryRate = new BigDecimal("1.6000");
        }

        for (BillingDtos.PaymentSplitRequest payReq : request.payments()) {
            String tenderCurrency = normalizeCurrency(payReq.tenderCurrency(), baseCurrency);
            boolean isSecondary = !tenderCurrency.equals(baseCurrency);
            if (isSecondary && (!storeSettings.secondaryCurrencyEnabled() || !tenderCurrency.equals(secondaryCurrency))) {
                throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "UNSUPPORTED_TENDER_CURRENCY",
                        "Currency " + tenderCurrency + " is not enabled for this pharmacy workspace."
                );
            }
            if (isSecondary && payReq.paymentMode() == PaymentMode.CREDIT_ACCOUNT) {
                throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "CREDIT_CURRENCY_MISMATCH",
                        "Khata credit account entries must be recorded in base currency (" + baseCurrency + ")."
                );
            }

            BigDecimal rateApplied;
            if (!isSecondary) {
                rateApplied = BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
            } else if (storeSettings.allowCashierFxOverride()
                    && payReq.exchangeRateApplied() != null
                    && payReq.exchangeRateApplied().compareTo(BigDecimal.ZERO) > 0) {
                rateApplied = payReq.exchangeRateApplied().setScale(4, RoundingMode.HALF_UP);
            } else {
                rateApplied = configuredSecondaryRate.setScale(4, RoundingMode.HALF_UP);
            }

            BigDecimal tenderAmt = payReq.tenderAmount() != null
                    ? payReq.tenderAmount().setScale(2, RoundingMode.HALF_UP)
                    : payReq.amount().setScale(2, RoundingMode.HALF_UP);
            BigDecimal baseEquivAmt = isSecondary
                    ? tenderAmt.multiply(rateApplied).setScale(2, RoundingMode.HALF_UP)
                    : tenderAmt;

            if (baseEquivAmt.compareTo(BigDecimal.ZERO) <= 0 && request.payments().size() > 1) {
                continue;
            }
            if (payReq.paymentMode() == PaymentMode.CREDIT_ACCOUNT) {
                if (baseEquivAmt.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                explicitCreditAmount = explicitCreditAmount.add(baseEquivAmt);
            } else {
                nonCreditPaid = nonCreditPaid.add(baseEquivAmt);
                if (isSecondary) {
                    primaryInrRate = rateApplied;
                }
            }
            BillPayment payment = new BillPayment();
            payment.setTenantId(tenantId);
            payment.setPaymentMode(payReq.paymentMode());
            payment.setAmount(baseEquivAmt);
            payment.setReferenceNo(payReq.referenceNo() != null ? payReq.referenceNo().trim() : "");
            payment.setTenderCurrency(tenderCurrency);
            payment.setTenderAmount(tenderAmt);
            payment.setExchangeRateApplied(rateApplied);
            payment.setChangeGivenAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            payment.setChangeGivenCurrency(baseCurrency);
            bill.addPayment(payment);
        }

        if (resolvedCustomerId == null) {
            if (explicitCreditAmount.compareTo(BigDecimal.ZERO) > 0 || nonCreditPaid.compareTo(grandTotal) < 0) {
                throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "WALKIN_CREDIT_NOT_ALLOWED",
                        "Walk-in customers cannot purchase on credit. Please collect full payment or select/register a customer."
                );
            }
        } else {
            BigDecimal unpaidBalanceDue = grandTotal
                    .subtract(nonCreditPaid)
                    .subtract(explicitCreditAmount)
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            if (unpaidBalanceDue.compareTo(BigDecimal.ZERO) > 0) {
                BillPayment autoCredit = new BillPayment();
                autoCredit.setTenantId(tenantId);
                autoCredit.setPaymentMode(PaymentMode.CREDIT_ACCOUNT);
                autoCredit.setAmount(unpaidBalanceDue);
                autoCredit.setReferenceNo("AUTO_BALANCE_DUE");
                autoCredit.setTenderCurrency(baseCurrency);
                autoCredit.setTenderAmount(unpaidBalanceDue);
                autoCredit.setExchangeRateApplied(BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP));
                autoCredit.setChangeGivenAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                autoCredit.setChangeGivenCurrency(baseCurrency);
                bill.addPayment(autoCredit);
            }
            BigDecimal totalCreditAdded = explicitCreditAmount.add(unpaidBalanceDue).setScale(2, RoundingMode.HALF_UP);
            if (totalCreditAdded.compareTo(BigDecimal.ZERO) > 0) {
                customerService.applyCreditSaleCharge(resolvedCustomerId, totalCreditAdded, invoiceNumber);
            }
        }

        BigDecimal changeAmount = nonCreditPaid.subtract(grandTotal).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        String requestedChangeCurrency = normalizeCurrency(request.changeCurrency(), baseCurrency);
        String resolvedChangeCurrency = baseCurrency;
        BigDecimal resolvedChangeGivenAmount = changeAmount;
        if (changeAmount.compareTo(BigDecimal.ZERO) > 0
                && !requestedChangeCurrency.equals(baseCurrency)
                && storeSettings.secondaryCurrencyEnabled()
                && requestedChangeCurrency.equals(secondaryCurrency)) {
            BigDecimal rateForChange = primaryInrRate.compareTo(BigDecimal.ZERO) > 0 ? primaryInrRate : configuredSecondaryRate;
            if (rateForChange.compareTo(BigDecimal.ZERO) > 0) {
                resolvedChangeCurrency = secondaryCurrency;
                resolvedChangeGivenAmount = changeAmount.divide(rateForChange, 2, RoundingMode.HALF_UP);
            }
        }
        if (changeAmount.compareTo(BigDecimal.ZERO) > 0) {
            BillPayment firstCashOrTender = bill.getPayments().stream()
                    .filter(p -> p.getPaymentMode() != PaymentMode.CREDIT_ACCOUNT)
                    .findFirst()
                    .orElse(null);
            if (firstCashOrTender != null) {
                firstCashOrTender.setChangeGivenCurrency(resolvedChangeCurrency);
                firstCashOrTender.setChangeGivenAmount(resolvedChangeGivenAmount);
            }
        }

        bill.setSubtotalAmount(subtotal.setScale(2, RoundingMode.HALF_UP));
        bill.setLineDiscountTotal(lineDiscTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setBillDiscountAmount(billDiscountAmount.setScale(2, RoundingMode.HALF_UP));
        bill.setTaxableAmount(taxableTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setTaxAmount(taxTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setGrandTotal(grandTotal);
        bill.setPaidAmount(nonCreditPaid.setScale(2, RoundingMode.HALF_UP));
        bill.setChangeAmount(changeAmount);
        bill.setChangeGivenCurrency(resolvedChangeCurrency);
        bill.setChangeGivenAmount(resolvedChangeGivenAmount);

        SalesBill savedBill = salesBillRepository.saveAndFlush(bill);
        Long savedBillId = Objects.requireNonNull(savedBill.getId());

        if (hasControlled && request.controlledPatientDetails() != null) {
            List<ComplianceDtos.RecordControlledDispenseCommand> commands = new ArrayList<>();
            for (SalesBillItem line : savedBill.getItems()) {
                if (line.getDrugSchedule().isControlled()) {
                    commands.add(new ComplianceDtos.RecordControlledDispenseCommand(
                            savedBillId,
                            invoiceNumber,
                            line.getItemId(),
                            line.getItemBrandName(),
                            line.getItemGenericSalt(),
                            line.getDrugSchedule(),
                            Objects.requireNonNull(line.getBatchNumber()),
                            Objects.requireNonNull(line.getExpiryDate()),
                            line.getBaseUnitsDeducted(),
                            InventoryService.formatStockDisplay(
                                    line.getBaseUnitsDeducted(),
                                    line.getUnitsPerPack(),
                                    line.getDosageForm(),
                                    line.getUnitType()
                            ),
                            request.controlledPatientDetails(),
                            username,
                            terminalCode
                    ));
                }
            }
            complianceService.recordControlledDispenses(commands);
        }

        BillingDtos.SalesBillDto billDto = toDto(savedBill, storeSettings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.BILL_FINALIZED,
                "SalesBill",
                String.valueOf(savedBillId),
                username,
                terminalCode,
                "Finalized invoice " + invoiceNumber + " (" + savedBill.getItems().size()
                        + " items, grand total " + grandTotal + ")",
                null,
                billDto
        ));

        return billDto;
    }

    @Override
    @Transactional
    public BillingDtos.SalesBillDto holdBill(BillingDtos.HoldBillRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Set<Long> itemIds = request.items().stream().map(BillingDtos.BillLineRequest::itemId).collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = catalogService.getMedicinesByIds(itemIds);
        for (Long itemId : itemIds) {
            if (!catalogMap.containsKey(itemId)) {
                throw new NotFoundException("Medicine item not found: " + itemId);
            }
        }

        Map<Long, InventoryDtos.PosSearchItemDto> posStockMap = new LinkedHashMap<>();
        for (InventoryDtos.PosSearchItemDto posItem : inventoryService.searchPosCatalog(null)) {
            posStockMap.put(posItem.item().id(), posItem);
        }

        SalesBill bill;
        if (request.heldBillId() != null) {
            bill = salesBillRepository.findByIdAndTenantId(request.heldBillId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Held bill not found: " + request.heldBillId()));
            if (bill.getStatus() != BillStatus.HELD) {
                throw new BusinessRuleException("INVALID_HELD_BILL", "Only HELD bills can be updated in the hold queue.");
            }
            bill.getItems().clear();
            bill.getPayments().clear();
            salesBillRepository.flush();
        } else {
            bill = new SalesBill();
            bill.setTenantId(tenantId);
            bill.setCreatedAt(Instant.now());
        }

        Instant now = Instant.now();
        TenantDtos.TerminalDto terminal = tenantService.resolveCurrentTerminal();
        String customerName = normalizeCustomerName(request.customerName());
        String label = request.holdLabel() != null && !request.holdLabel().isBlank()
                ? request.holdLabel().trim()
                : customerName + " · " + terminal.displayName();

        bill.setStatus(BillStatus.HELD);
        bill.setInvoiceNumber(null);
        bill.setTerminalId(terminal.id());
        bill.setTerminalCode(terminal.code());
        bill.setTerminalDisplayName(terminal.displayName());
        bill.setCashierUsername(SecurityUtils.currentUsername());
        bill.setCustomerId(request.customerId());
        bill.setCustomerName(customerName);
        bill.setCustomerPhone(request.customerPhone() != null ? request.customerPhone().trim() : "");
        bill.setHoldLabel(label);
        bill.setNotes(request.notes() != null ? request.notes().trim() : "");
        bill.setHeldControlledMetadata(serializeControlledDetails(request.controlledPatientDetails()));
        BigDecimal billDiscPct = request.billDiscountPercent() != null
                ? request.billDiscountPercent().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        bill.setBillDiscountPercent(billDiscPct);
        bill.setUpdatedAt(now);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal lineDiscTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (BillingDtos.BillLineRequest lineReq : request.items()) {
            CatalogDtos.MedicineItemDto med = Objects.requireNonNull(catalogMap.get(lineReq.itemId()));
            InventoryDtos.PosSearchItemDto stockInfo = posStockMap.get(med.id());
            InventoryDtos.StockBatchDto chosenBatch = null;
            if (stockInfo != null && !stockInfo.validBatches().isEmpty()) {
                if (lineReq.requestedBatchId() != null) {
                    chosenBatch = stockInfo.validBatches().stream()
                            .filter(b -> Objects.equals(b.id(), lineReq.requestedBatchId()))
                            .findFirst()
                            .orElse(stockInfo.validBatches().getFirst());
                } else {
                    chosenBatch = stockInfo.validBatches().getFirst();
                }
            }

            BigDecimal mrpPerPack = chosenBatch != null ? chosenBatch.mrpPerPack() : BigDecimal.ZERO;
            BigDecimal discPct = lineReq.discountPercent() != null
                    ? lineReq.discountPercent().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            BigDecimal lineGross = computeLineGross(mrpPerPack, lineReq.sellUnitMode(), lineReq.quantity(), med.unitsPerPack());
            BigDecimal lineDisc = lineGross.multiply(discPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal taxable = lineGross.subtract(lineDisc);
            BigDecimal taxAmt = taxable.multiply(med.taxRatePercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = taxable.add(taxAmt);

            subtotal = subtotal.add(lineGross);
            lineDiscTotal = lineDiscTotal.add(lineDisc);
            taxTotal = taxTotal.add(taxAmt);

            SalesBillItem itemEntity = new SalesBillItem();
            itemEntity.setTenantId(tenantId);
            itemEntity.setItemId(med.id());
            itemEntity.setBatchId(chosenBatch != null ? chosenBatch.id() : null);
            itemEntity.setRequestedBatchId(lineReq.requestedBatchId());
            itemEntity.setItemBrandName(med.brandName());
            itemEntity.setItemGenericSalt(med.genericSalt());
            itemEntity.setDosageForm(med.dosageForm());
            itemEntity.setUnitType(med.unitType());
            itemEntity.setDrugSchedule(med.drugSchedule());
            itemEntity.setBatchNumber(chosenBatch != null ? chosenBatch.batchNumber() : null);
            itemEntity.setExpiryDate(chosenBatch != null ? chosenBatch.expiryDate() : null);
            itemEntity.setSellUnitMode(lineReq.sellUnitMode());
            itemEntity.setQuantity(lineReq.quantity());
            itemEntity.setUnitsPerPack(med.unitsPerPack());
            itemEntity.setBaseUnitsDeducted(0);
            itemEntity.setUnitMrpPerPack(mrpPerPack);
            itemEntity.setLineGrossAmount(lineGross);
            itemEntity.setDiscountPercent(discPct);
            itemEntity.setDiscountAmount(lineDisc);
            itemEntity.setTaxableAmount(taxable);
            itemEntity.setTaxRatePercent(med.taxRatePercent());
            itemEntity.setTaxAmount(taxAmt);
            itemEntity.setLineTotal(lineTotal);
            Integer resolvedCourseDays = lineReq.courseDays() != null && lineReq.courseDays() > 0
                    ? lineReq.courseDays()
                    : med.defaultCourseDays();
            itemEntity.setCourseDays(resolvedCourseDays);
            bill.addItem(itemEntity);
        }

        BigDecimal afterLine = subtotal.subtract(lineDiscTotal);
        BigDecimal billDiscAmt = afterLine.multiply(billDiscPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal taxableTotal = afterLine.subtract(billDiscAmt).max(BigDecimal.ZERO);

        bill.setSubtotalAmount(subtotal.setScale(2, RoundingMode.HALF_UP));
        bill.setLineDiscountTotal(lineDiscTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setBillDiscountAmount(billDiscAmt.setScale(2, RoundingMode.HALF_UP));
        bill.setTaxableAmount(taxableTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setTaxAmount(taxTotal.setScale(2, RoundingMode.HALF_UP));
        bill.setGrandTotal(taxableTotal.add(taxTotal).setScale(2, RoundingMode.HALF_UP));
        bill.setPaidAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        bill.setChangeAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

        SalesBill saved = salesBillRepository.saveAndFlush(bill);
        return toDto(saved, tenantService.getStoreSettings());
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillingDtos.HeldBillSummaryDto> listHeldBills() {
        UUID tenantId = SecurityUtils.currentTenantId();
        return salesBillRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, BillStatus.HELD)
                .stream()
                .map(b -> new BillingDtos.HeldBillSummaryDto(
                        Objects.requireNonNull(b.getId()),
                        b.getHoldLabel() != null ? b.getHoldLabel() : "Held Bill #" + b.getId(),
                        b.getCustomerName(),
                        b.getCustomerPhone(),
                        b.getTerminalCode(),
                        b.getCashierUsername(),
                        b.getItems().size(),
                        b.getGrandTotal(),
                        b.getUpdatedAt()
                ))
                .toList();
    }

    @Override
    @Transactional
    public void discardHeldBill(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        SalesBill bill = salesBillRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Held bill not found: " + id));
        if (bill.getStatus() != BillStatus.HELD) {
            throw new BusinessRuleException("CANNOT_DELETE_INVOICE", "Finalized or voided invoices are immutable and cannot be deleted.");
        }
        salesBillRepository.delete(bill);
    }

    @Override
    @Transactional(readOnly = true)
    public BillingDtos.SalesBillDto getBill(Long id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        SalesBill bill = salesBillRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Bill not found: " + id));
        return toDto(bill, tenantService.getStoreSettings());
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillingDtos.SalesBillDto> searchBills(@Nullable BillStatus status, @Nullable String q) {
        if (status == BillStatus.HELD) {
            throw new BusinessRuleException("INVALID_STATUS_FILTER", "Use /held endpoint for parked held bills.");
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        TenantDtos.StoreSettingsDto storeSettings = tenantService.getStoreSettings();
        return salesBillRepository.searchBills(tenantId, status, query).stream()
                .limit(100)
                .map(b -> toDto(b, storeSettings))
                .toList();
    }

    @Override
    @Transactional
    public BillingDtos.SalesBillDto voidBill(Long id, BillingDtos.VoidBillRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        SalesBill bill = salesBillRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Invoice not found: " + id));
        if (bill.getStatus() != BillStatus.FINALIZED) {
            throw new BusinessRuleException("INVALID_VOID_STATE",
                    "Only FINALIZED invoices can be voided (current status: " + bill.getStatus() + ").");
        }
        if (bill.getItems().stream().anyMatch(i -> i.getReturnedBaseUnits() > 0)) {
            throw new BusinessRuleException("CANNOT_VOID_AFTER_RETURN",
                    "Cannot void an invoice after partial sales returns were recorded. Process remaining items via Sales Return.");
        }

        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        BillingDtos.SalesBillDto beforeSnapshot = toDto(bill, settings);

        List<InventoryDtos.BatchRestoreRequest> restores = bill.getItems().stream()
                .filter(i -> i.getBatchId() != null && i.getBaseUnitsDeducted() > 0)
                .map(i -> new InventoryDtos.BatchRestoreRequest(
                        Objects.requireNonNull(i.getBatchId()),
                        i.getBaseUnitsDeducted()
                ))
                .toList();
        inventoryService.restoreStockForVoid(restores);
        complianceService.markBillEntriesVoided(Objects.requireNonNull(bill.getId()));

        if (bill.getCustomerId() != null) {
            BigDecimal creditAmount = bill.getPayments().stream()
                    .filter(p -> p.getPaymentMode() == PaymentMode.CREDIT_ACCOUNT)
                    .map(BillPayment::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (creditAmount.compareTo(BigDecimal.ZERO) > 0) {
                customerService.applyCreditNoteRefund(bill.getCustomerId(), creditAmount);
            }
        }

        Instant now = Instant.now();
        String actor = SecurityUtils.currentUsername();
        String terminal = SecurityUtils.currentTerminalCode();

        bill.setStatus(BillStatus.VOIDED);
        bill.setVoidReason(request.voidReason().trim());
        bill.setVoidedBy(actor);
        bill.setVoidedAt(now);
        bill.setUpdatedAt(now);

        SalesBill saved = salesBillRepository.saveAndFlush(bill);
        BillingDtos.SalesBillDto afterSnapshot = toDto(saved, settings);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.BILL_VOIDED,
                "SalesBill",
                String.valueOf(saved.getId()),
                actor,
                terminal,
                "Voided invoice " + saved.getInvoiceNumber() + " (reason: " + saved.getVoidReason() + ")",
                beforeSnapshot,
                afterSnapshot
        ));

        return afterSnapshot;
    }

    @Override
    @Transactional(readOnly = true)
    public BillingDtos.CustomerLedgerDto getCustomerLedger(Long customerId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        CustomerDtos.CustomerDto customer = customerService.getCustomer(customerId);
        TenantDtos.StoreSettingsDto settings = tenantService.getStoreSettings();
        Page<SalesBill> recentPage = salesBillRepository.findByTenantIdAndCustomerIdAndStatusOrderByFinalizedAtDescIdDesc(
                tenantId,
                customerId,
                BillStatus.FINALIZED,
                PageRequest.of(0, 5)
        );
        List<BillingDtos.SalesBillDto> invoices = recentPage.getContent().stream()
                .map(b -> toDto(b, settings))
                .toList();
        List<CustomerDtos.CustomerCreditPaymentDto> repayments = customerService.listRepayments(customerId);
        List<Long> invoiceIds = invoices.stream().map(BillingDtos.SalesBillDto::id).toList();
        List<SalesReturnDtos.SalesReturnDto> returns = salesReturnService.listReturns(null).stream()
                .filter(r -> Objects.equals(r.customerId(), customerId)
                        || (r.originalBillId() != null && invoiceIds.contains(r.originalBillId())))
                .toList();
        return new BillingDtos.CustomerLedgerDto(
                customer,
                invoices,
                repayments,
                returns,
                recentPage.getTotalElements()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public BillingDtos.CustomerInvoicePageDto getCustomerInvoices(
            Long customerId,
            int page,
            int size,
            @Nullable String q
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        customerService.getCustomer(customerId);
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 50));
        String query = q != null ? q.trim() : "";

        Page<SalesBill> billPage = salesBillRepository.searchCustomerFinalizedBills(
                tenantId,
                customerId,
                query,
                PageRequest.of(safePage, safeSize)
        );
        List<BillingDtos.CustomerInvoiceSummaryDto> content = billPage.getContent().stream()
                .map(b -> {
                    BigDecimal creditUsedOnBill = b.getPayments().stream()
                            .filter(p -> p.getPaymentMode() == PaymentMode.CREDIT_ACCOUNT)
                            .map(BillPayment::getAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(2, RoundingMode.HALF_UP);
                    BigDecimal grand = b.getGrandTotal().setScale(2, RoundingMode.HALF_UP);
                    BigDecimal balanceDue = creditUsedOnBill.min(grand).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal amountPaid = grand.subtract(balanceDue).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
                    String status = balanceDue.compareTo(BigDecimal.ZERO) == 0
                            ? "PAID"
                            : (amountPaid.compareTo(BigDecimal.ZERO) > 0 ? "PARTIAL_DUE" : "KHATA_CREDIT");
                    String summary = b.getItems().stream()
                            .map(SalesBillItem::getItemBrandName)
                            .collect(Collectors.joining(", "));
                    return new BillingDtos.CustomerInvoiceSummaryDto(
                            Objects.requireNonNull(b.getId()),
                            b.getInvoiceNumber(),
                            b.getFinalizedAt() != null ? b.getFinalizedAt() : b.getCreatedAt(),
                            summary,
                            grand,
                            amountPaid,
                            balanceDue,
                            status,
                            b.getTerminalDisplayName().isBlank() ? b.getTerminalCode() : b.getTerminalDisplayName()
                    );
                })
                .toList();
        return new BillingDtos.CustomerInvoicePageDto(
                content,
                billPage.getNumber(),
                billPage.getSize(),
                billPage.getTotalElements(),
                billPage.getTotalPages(),
                billPage.hasNext()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public BillingDtos.LastCustomerRxDto getLastCustomerRx(Long customerId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        CustomerDtos.CustomerDto customer = customerService.getCustomer(customerId);
        List<SalesBill> invoices = salesBillRepository
                .findByTenantIdAndCustomerIdAndStatusOrderByFinalizedAtDesc(tenantId, customerId, BillStatus.FINALIZED);
        if (invoices.isEmpty()) {
            return new BillingDtos.LastCustomerRxDto(customer.id(), customer.name(), null, null, null, List.of());
        }
        SalesBill latest = invoices.getFirst();
        Map<Long, BillingDtos.LastRxLineDto> mergedByItem = new LinkedHashMap<>();
        for (SalesBillItem item : latest.getItems()) {
            long units = item.getBaseUnitsDeducted() > 0 ? item.getBaseUnitsDeducted() : item.getQuantity();
            BillingDtos.LastRxLineDto existing = mergedByItem.get(item.getItemId());
            if (existing == null) {
                mergedByItem.put(item.getItemId(), new BillingDtos.LastRxLineDto(
                        item.getItemId(),
                        item.getItemBrandName(),
                        item.getItemGenericSalt(),
                        item.getSellUnitMode(),
                        item.getQuantity(),
                        units
                ));
            } else {
                mergedByItem.put(item.getItemId(), new BillingDtos.LastRxLineDto(
                        existing.itemId(),
                        existing.brandName(),
                        existing.genericSalt(),
                        SellUnitMode.BASE_UNIT,
                        (int) (existing.requestedBaseUnits() + units),
                        existing.requestedBaseUnits() + units
                ));
            }
        }
        return new BillingDtos.LastCustomerRxDto(
                customer.id(),
                customer.name(),
                latest.getInvoiceNumber(),
                latest.getFinalizedAt(),
                deserializeControlledDetails(latest.getHeldControlledMetadata()),
                List.copyOf(mergedByItem.values())
        );
    }

    private BigDecimal computeLineGross(BigDecimal mrpPerPack, SellUnitMode mode, int quantity, int unitsPerPack) {
        if (mode == SellUnitMode.PACK) {
            return mrpPerPack.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
        }
        return mrpPerPack.multiply(BigDecimal.valueOf(quantity))
                .divide(BigDecimal.valueOf(unitsPerPack), 2, RoundingMode.HALF_UP);
    }

    private String normalizeCustomerName(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return "Walk-in Customer";
        }
        return name.trim();
    }

    private @Nullable String serializeControlledDetails(ComplianceDtos.@Nullable ControlledPatientDetails details) {
        if (details == null) {
            return null;
        }
        return objectMapper.writeValueAsString(details);
    }

    private ComplianceDtos.@Nullable ControlledPatientDetails deserializeControlledDetails(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, ComplianceDtos.ControlledPatientDetails.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private BillingDtos.SalesBillDto toDto(SalesBill b, TenantDtos.StoreSettingsDto storeSettings) {
        List<BillingDtos.SalesBillItemDto> itemDtos = b.getItems().stream()
                .map(i -> new BillingDtos.SalesBillItemDto(
                        Objects.requireNonNull(i.getId()),
                        i.getItemId(),
                        i.getBatchId(),
                        i.getRequestedBatchId(),
                        i.getItemBrandName(),
                        i.getItemGenericSalt(),
                        i.getDosageForm(),
                        i.getUnitType(),
                        i.getDrugSchedule(),
                        i.getBatchNumber(),
                        i.getExpiryDate(),
                        i.getSellUnitMode(),
                        i.getQuantity(),
                        i.getUnitsPerPack(),
                        i.getBaseUnitsDeducted(),
                        i.getReturnedBaseUnits(),
                        Math.max(0L, i.getBaseUnitsDeducted() - i.getReturnedBaseUnits()),
                        i.getUnitMrpPerPack(),
                        i.getLineGrossAmount(),
                        i.getDiscountPercent(),
                        i.getDiscountAmount(),
                        i.getTaxableAmount(),
                        i.getTaxRatePercent(),
                        i.getTaxAmount(),
                        i.getLineTotal(),
                        i.getCourseDays(),
                        i.getExpectedRefillDate(),
                        i.getLastRemindedAt()
                ))
                .toList();

        List<BillingDtos.BillPaymentDto> paymentDtos = b.getPayments().stream()
                .map(p -> new BillingDtos.BillPaymentDto(
                        Objects.requireNonNull(p.getId()),
                        p.getPaymentMode(),
                        p.getAmount(),
                        p.getReferenceNo(),
                        p.getTenderCurrency(),
                        p.getTenderAmount(),
                        p.getExchangeRateApplied(),
                        p.getChangeGivenAmount(),
                        p.getChangeGivenCurrency()
                ))
                .toList();

        return new BillingDtos.SalesBillDto(
                Objects.requireNonNull(b.getId()),
                b.getInvoiceNumber(),
                b.getStatus(),
                b.getTerminalId(),
                b.getTerminalCode(),
                b.getTerminalDisplayName().isBlank() ? b.getTerminalCode() : b.getTerminalDisplayName(),
                b.getCashierUsername(),
                b.getCustomerId(),
                b.getCustomerName(),
                b.getCustomerPhone(),
                b.getSubtotalAmount(),
                b.getLineDiscountTotal(),
                b.getBillDiscountPercent(),
                b.getBillDiscountAmount(),
                b.getTaxableAmount(),
                b.getTaxAmount(),
                b.getGrandTotal(),
                b.getPaidAmount(),
                b.getChangeAmount(),
                b.getHoldLabel(),
                b.getNotes(),
                deserializeControlledDetails(b.getHeldControlledMetadata()),
                b.getVoidReason(),
                b.getVoidedBy(),
                b.getVoidedAt(),
                b.getFinalizedAt(),
                b.getCreatedAt(),
                itemDtos,
                paymentDtos,
                storeSettings,
                b.getChangeGivenCurrency(),
                b.getChangeGivenAmount()
        );
    }

    private static String normalizeCurrency(@Nullable String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return raw.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
