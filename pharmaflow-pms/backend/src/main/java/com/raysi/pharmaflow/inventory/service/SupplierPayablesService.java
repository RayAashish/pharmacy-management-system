package com.raysi.pharmaflow.inventory.service;

import com.raysi.pharmaflow.catalog.dto.CatalogDtos;
import com.raysi.pharmaflow.catalog.service.CatalogService;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.exception.NotFoundException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import com.raysi.pharmaflow.inventory.model.PurchaseInvoice;
import com.raysi.pharmaflow.inventory.model.PurchaseItem;
import com.raysi.pharmaflow.inventory.model.PurchasePaymentSplit;
import com.raysi.pharmaflow.inventory.model.Supplier;
import com.raysi.pharmaflow.inventory.model.SupplierLedgerEntry;
import com.raysi.pharmaflow.inventory.model.SupplierReturn;
import com.raysi.pharmaflow.inventory.model.SupplierSettlementSplit;
import com.raysi.pharmaflow.inventory.repository.PurchaseInvoiceRepository;
import com.raysi.pharmaflow.inventory.repository.PurchasePaymentSplitRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierLedgerEntryRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierSettlementSplitRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
public class SupplierPayablesService {

    private static final Set<String> PURCHASE_PAYMENT_MODES = Set.of(
            "CASH", "BANK_TRANSFER", "CHEQUE", "UPI_ONLINE", "FONEPAY_QR", "CARD", "CREDIT"
    );
    private static final Set<String> SETTLEMENT_PAYMENT_MODES = Set.of(
            "CASH", "BANK_TRANSFER", "CHEQUE", "UPI_ONLINE", "FONEPAY_QR", "CARD"
    );

    private final SupplierRepository supplierRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SupplierLedgerEntryRepository supplierLedgerEntryRepository;
    private final PurchasePaymentSplitRepository purchasePaymentSplitRepository;
    private final SupplierSettlementSplitRepository supplierSettlementSplitRepository;
    private final CatalogService catalogService;
    private final ApplicationEventPublisher eventPublisher;

    public SupplierPayablesService(
            SupplierRepository supplierRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            SupplierLedgerEntryRepository supplierLedgerEntryRepository,
            PurchasePaymentSplitRepository purchasePaymentSplitRepository,
            SupplierSettlementSplitRepository supplierSettlementSplitRepository,
            CatalogService catalogService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.supplierRepository = supplierRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.supplierLedgerEntryRepository = supplierLedgerEntryRepository;
        this.purchasePaymentSplitRepository = purchasePaymentSplitRepository;
        this.supplierSettlementSplitRepository = supplierSettlementSplitRepository;
        this.catalogService = catalogService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public List<InventoryDtos.SupplierDto> listSuppliersWithPayables(UUID tenantId) {
        List<Supplier> suppliers = supplierRepository.findByTenantIdOrderByNameAsc(tenantId);
        if (suppliers.isEmpty()) {
            return List.of();
        }
        Map<Long, PurchaseInvoiceRepository.SupplierInvoiceAggregate> metricsBySupplier = loadMetricsBySupplier(tenantId);
        return suppliers.stream()
                .map(s -> toSupplierDto(s, metricsBySupplier.get(s.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public InventoryDtos.SupplierDto toSupplierDto(UUID tenantId, Supplier supplier) {
        Map<Long, PurchaseInvoiceRepository.SupplierInvoiceAggregate> metrics = loadMetricsBySupplier(tenantId);
        return toSupplierDto(supplier, metrics.get(supplier.getId()));
    }

    public static InventoryDtos.SupplierDto toSupplierDto(
            Supplier s,
            PurchaseInvoiceRepository.@Nullable SupplierInvoiceAggregate agg
    ) {
        return new InventoryDtos.SupplierDto(
                Objects.requireNonNull(s.getId()),
                s.getName(),
                s.getContactPerson(),
                s.getPhone(),
                s.getTaxId(),
                s.getAddress(),
                s.isActive(),
                s.getCreatedAt(),
                s.getPayableBalance().setScale(2, RoundingMode.HALF_UP),
                s.getDefaultCreditDays(),
                s.getGstVatNumber(),
                s.getBankOrUpiDetails(),
                agg != null && agg.getOverdueAmount() != null
                        ? agg.getOverdueAmount().setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                agg != null ? agg.getInvoiceCount() : 0L
        );
    }

    public List<InventoryDtos.PurchasePaymentSplitDto> applyPurchasePayable(
            UUID tenantId,
            Supplier lockedSupplier,
            PurchaseInvoice savedInvoice,
            InventoryDtos.CreatePurchaseInvoiceRequest request
    ) {
        BigDecimal total = savedInvoice.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
        List<InventoryDtos.PurchasePaymentSplitRequest> rawSplits = request.paymentSplits();
        boolean hasExplicitSplits = rawSplits != null && !rawSplits.isEmpty();

        List<InventoryDtos.PurchasePaymentSplitRequest> resolvedSplits = new ArrayList<>();
        String mode;
        BigDecimal paid;
        if (hasExplicitSplits) {
            BigDecimal sum = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            for (InventoryDtos.PurchasePaymentSplitRequest sp : rawSplits) {
                if (sp.amount() == null || sp.amount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT_AMOUNT",
                            "Each purchase payment split amount must be greater than zero.");
                }
                String splitMode = normalizeMode(sp.paymentMode(), "CASH", SETTLEMENT_PAYMENT_MODES);
                BigDecimal amt = sp.amount().setScale(2, RoundingMode.HALF_UP);
                sum = sum.add(amt).setScale(2, RoundingMode.HALF_UP);
                resolvedSplits.add(new InventoryDtos.PurchasePaymentSplitRequest(
                        splitMode,
                        amt,
                        trimToNull(sp.referenceNumber()),
                        sp.chequeDate(),
                        trimToNull(sp.notes())
                ));
            }
            paid = sum;
            mode = resolvedSplits.size() > 1 ? "MIXED_SPLIT" : resolvedSplits.getFirst().paymentMode();
        } else {
            mode = normalizeMode(request.paymentMode(), "CREDIT", PURCHASE_PAYMENT_MODES);
            if (request.amountPaid() != null) {
                paid = request.amountPaid().setScale(2, RoundingMode.HALF_UP);
            } else if ("CREDIT".equals(mode)) {
                paid = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else {
                paid = total;
            }
            if (paid.compareTo(BigDecimal.ZERO) > 0) {
                String singleMode = "CREDIT".equals(mode) ? "CASH" : mode;
                resolvedSplits.add(new InventoryDtos.PurchasePaymentSplitRequest(
                        singleMode,
                        paid,
                        trimToNull(request.paymentReference()),
                        null,
                        null
                ));
            }
        }

        if (paid.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT_AMOUNT",
                    "Amount paid cannot be negative.");
        }
        if (paid.compareTo(total) > 0) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "PAYMENT_EXCEEDS_TOTAL",
                    "Total payment splits (" + paid + ") cannot exceed purchase invoice total (" + total + ").");
        }

        BigDecimal balancePayable = total.subtract(paid).setScale(2, RoundingMode.HALF_UP);
        String paymentStatus;
        if (balancePayable.compareTo(BigDecimal.ZERO) == 0) {
            paymentStatus = "PAID";
        } else if (paid.compareTo(BigDecimal.ZERO) > 0) {
            paymentStatus = "PARTIAL_CREDIT";
        } else {
            paymentStatus = "UNPAID_CREDIT";
        }

        int creditDays = request.creditDays() != null
                ? Math.max(0, request.creditDays())
                : Math.max(0, lockedSupplier.getDefaultCreditDays());
        LocalDate dueDate = request.dueDate() != null
                ? request.dueDate()
                : savedInvoice.getInvoiceDate().plusDays(creditDays);

        String summaryRef = trimToNull(request.paymentReference());
        if (summaryRef == null && !resolvedSplits.isEmpty()) {
            summaryRef = resolvedSplits.stream()
                    .map(InventoryDtos.PurchasePaymentSplitRequest::referenceNumber)
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(", "));
            summaryRef = trimToNull(summaryRef);
            if (summaryRef != null && summaryRef.length() > 100) {
                summaryRef = summaryRef.substring(0, 100);
            }
        }

        savedInvoice.setPaymentMode(mode);
        savedInvoice.setPaymentStatus(paymentStatus);
        savedInvoice.setAmountPaid(paid);
        savedInvoice.setBalancePayable(balancePayable);
        savedInvoice.setCreditDays(creditDays);
        savedInvoice.setDueDate(dueDate);
        savedInvoice.setPaymentReference(summaryRef);
        purchaseInvoiceRepository.saveAndFlush(savedInvoice);

        Long purchaseId = Objects.requireNonNull(savedInvoice.getId());
        String actor = SecurityUtils.currentUsername();
        Instant now = Instant.now();
        List<InventoryDtos.PurchasePaymentSplitDto> persistedSplits = new ArrayList<>(resolvedSplits.size());
        for (int i = 0; i < resolvedSplits.size(); i++) {
            InventoryDtos.PurchasePaymentSplitRequest sp = resolvedSplits.get(i);
            PurchasePaymentSplit entity = new PurchasePaymentSplit();
            entity.setId(UUID.randomUUID());
            entity.setTenantId(tenantId);
            entity.setPurchaseId(purchaseId);
            entity.setPaymentMode(sp.paymentMode());
            entity.setAmount(sp.amount());
            entity.setReferenceNumber(sp.referenceNumber());
            entity.setChequeDate(sp.chequeDate());
            entity.setNotes(sp.notes());
            entity.setPaidAt(now.plusMillis(i));
            entity.setRecordedByUsername(actor);
            PurchasePaymentSplit savedSplit = purchasePaymentSplitRepository.saveAndFlush(entity);
            persistedSplits.add(toSplitDto(savedSplit));
        }

        BigDecimal previousPayable = lockedSupplier.getPayableBalance().setScale(2, RoundingMode.HALF_UP);
        BigDecimal newPayable = previousPayable.add(balancePayable).setScale(2, RoundingMode.HALF_UP);
        if (balancePayable.compareTo(BigDecimal.ZERO) > 0) {
            lockedSupplier.setPayableBalance(newPayable);
            supplierRepository.saveAndFlush(lockedSupplier);
        }

        if (hasExplicitSplits) {
            BigDecimal running = previousPayable.add(total).setScale(2, RoundingMode.HALF_UP);
            saveLedgerEntry(
                    tenantId,
                    Objects.requireNonNull(lockedSupplier.getId()),
                    purchaseId,
                    null,
                    "PURCHASE_CREDIT_DEBIT",
                    savedInvoice.getInvoiceNumber(),
                    "MIXED_SPLIT".equals(mode) ? "CREDIT" : mode,
                    total,
                    running,
                    "Purchase invoice total (" + resolvedSplits.size() + " upfront split(s), "
                            + creditDays + "d credit terms, due " + dueDate + ")"
            );
            for (InventoryDtos.PurchasePaymentSplitDto split : persistedSplits) {
                running = running.subtract(split.amount()).setScale(2, RoundingMode.HALF_UP);
                String trancheRef = split.referenceNumber() != null && !split.referenceNumber().isBlank()
                        ? split.referenceNumber()
                        : savedInvoice.getInvoiceNumber();
                String trancheNote = "Upfront payment on " + savedInvoice.getInvoiceNumber()
                        + (split.chequeDate() != null ? " (Cheque date " + split.chequeDate() + ")" : "");
                saveLedgerEntry(
                        tenantId,
                        Objects.requireNonNull(lockedSupplier.getId()),
                        purchaseId,
                        null,
                        "SUPPLIER_PAYMENT",
                        trancheRef,
                        split.paymentMode(),
                        split.amount(),
                        running,
                        trancheNote
                );
            }
        } else if (balancePayable.compareTo(BigDecimal.ZERO) > 0) {
            String note = paid.compareTo(BigDecimal.ZERO) > 0
                    ? "Part-paid " + paid + " (" + mode + "); credit balance +" + balancePayable + " due " + dueDate
                    : "Credit purchase (" + creditDays + "d terms, due " + dueDate + ")";
            saveLedgerEntry(
                    tenantId,
                    Objects.requireNonNull(lockedSupplier.getId()),
                    purchaseId,
                    null,
                    "PURCHASE_CREDIT_DEBIT",
                    savedInvoice.getInvoiceNumber(),
                    mode,
                    balancePayable,
                    newPayable,
                    note
            );
        }

        return persistedSplits;
    }

    public BigDecimal applyPrnPayableOffset(
            UUID tenantId,
            Supplier lockedSupplier,
            SupplierReturn savedPrn
    ) {
        if (!savedPrn.isAdjustAgainstPayable()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal currentPayable = lockedSupplier.getPayableBalance().setScale(2, RoundingMode.HALF_UP);
        if (currentPayable.compareTo(BigDecimal.ZERO) <= 0 || savedPrn.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal offset = savedPrn.getTotalAmount().min(currentPayable).setScale(2, RoundingMode.HALF_UP);
        allocateCreditAcrossUnpaidInvoices(
                tenantId,
                Objects.requireNonNull(lockedSupplier.getId()),
                offset,
                null,
                null,
                savedPrn.getDebitNoteNumber()
        );

        BigDecimal updatedPayable = currentPayable.subtract(offset).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        lockedSupplier.setPayableBalance(updatedPayable);
        supplierRepository.saveAndFlush(lockedSupplier);

        savedPrn.setCreditOffsetApplied(offset);
        saveLedgerEntry(
                tenantId,
                Objects.requireNonNull(lockedSupplier.getId()),
                null,
                savedPrn.getId(),
                "PRN_RETURN_CREDIT",
                savedPrn.getDebitNoteNumber(),
                "DEBIT_NOTE_OFFSET",
                offset,
                updatedPayable,
                "Debit note return credit offset against supplier payable"
        );
        return offset;
    }

    @Transactional
    public InventoryDtos.RecordSupplierPaymentResponse recordSupplierPayment(
            Long supplierId,
            InventoryDtos.RecordSupplierPaymentRequest request
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Supplier supplier = supplierRepository.findAndLockByIdAndTenantId(supplierId, tenantId)
                .orElseThrow(() -> new NotFoundException("Supplier not found: " + supplierId));

        List<InventoryDtos.PurchasePaymentSplitRequest> resolvedSplits = new ArrayList<>();
        if (request.paymentSplits() != null && !request.paymentSplits().isEmpty()) {
            for (InventoryDtos.PurchasePaymentSplitRequest sp : request.paymentSplits()) {
                if (sp.amount() == null || sp.amount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT", "Each payment split amount must be positive.");
                }
                String spMode = normalizeMode(sp.paymentMode(), "CASH", SETTLEMENT_PAYMENT_MODES);
                resolvedSplits.add(new InventoryDtos.PurchasePaymentSplitRequest(
                        spMode,
                        sp.amount().setScale(2, RoundingMode.HALF_UP),
                        trimToNull(sp.referenceNumber()),
                        sp.chequeDate(),
                        trimToNull(sp.notes())
                ));
            }
        } else {
            String mode = normalizeMode(request.paymentMode(), "CASH", SETTLEMENT_PAYMENT_MODES);
            BigDecimal scalarAmt = request.amount() != null
                    ? request.amount().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            if (scalarAmt.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT", "Supplier payment amount must be positive.");
            }
            resolvedSplits.add(new InventoryDtos.PurchasePaymentSplitRequest(
                    mode,
                    scalarAmt,
                    trimToNull(request.referenceNumber()),
                    null,
                    trimToNull(request.notes())
            ));
        }

        BigDecimal totalAmount = resolvedSplits.stream()
                .map(InventoryDtos.PurchasePaymentSplitRequest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal currentPayable = supplier.getPayableBalance().setScale(2, RoundingMode.HALF_UP);
        if (currentPayable.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("NO_PAYABLE_BALANCE",
                    "Supplier " + supplier.getName() + " has no outstanding payable balance.");
        }
        if (totalAmount.compareTo(currentPayable) > 0) {
            throw new BusinessRuleException("PAYMENT_EXCEEDS_PAYABLE",
                    "Payment amount (" + totalAmount + ") exceeds supplier payable balance (" + currentPayable + ").");
        }

        String summaryMode = resolvedSplits.size() > 1 ? "MIXED_SPLIT" : resolvedSplits.getFirst().paymentMode();
        String summaryRef = resolvedSplits.stream()
                .map(InventoryDtos.PurchasePaymentSplitRequest::referenceNumber)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);

        List<Long> settledIds = allocateCreditAcrossUnpaidInvoices(
                tenantId,
                supplierId,
                totalAmount,
                request.targetPurchaseId(),
                summaryMode,
                summaryRef
        );

        BigDecimal updatedPayable = currentPayable.subtract(totalAmount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        supplier.setPayableBalance(updatedPayable);
        Supplier savedSupplier = supplierRepository.saveAndFlush(supplier);

        Long primaryPurchaseId = request.targetPurchaseId() != null
                ? request.targetPurchaseId()
                : (settledIds.isEmpty() ? null : settledIds.getFirst());

        UUID groupId = UUID.randomUUID();
        String actor = SecurityUtils.currentUsername();
        Instant now = Instant.now();
        BigDecimal running = currentPayable;
        List<InventoryDtos.SupplierLedgerEntryDto> ledgerEntryDtos = new ArrayList<>(resolvedSplits.size());
        List<InventoryDtos.PurchasePaymentSplitDto> splitDtos = new ArrayList<>(resolvedSplits.size());

        for (int i = 0; i < resolvedSplits.size(); i++) {
            InventoryDtos.PurchasePaymentSplitRequest sp = resolvedSplits.get(i);
            running = running.subtract(sp.amount()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            String ref = sp.referenceNumber() != null ? sp.referenceNumber() : "PAY-" + now.toEpochMilli() + (resolvedSplits.size() > 1 ? "-" + (i + 1) : "");
            String noteText = sp.notes() != null ? sp.notes() : trimToNull(request.notes());
            if (sp.chequeDate() != null) {
                noteText = (noteText != null ? noteText + " · " : "") + "Cheque date " + sp.chequeDate();
            }

            SupplierLedgerEntry entry = saveLedgerEntry(
                    tenantId,
                    supplierId,
                    primaryPurchaseId,
                    null,
                    "SUPPLIER_PAYMENT",
                    ref,
                    sp.paymentMode(),
                    sp.amount(),
                    running,
                    noteText
            );
            ledgerEntryDtos.add(toLedgerEntryDto(entry));

            SupplierSettlementSplit sSplit = new SupplierSettlementSplit();
            sSplit.setId(UUID.randomUUID());
            sSplit.setTenantId(tenantId);
            sSplit.setSupplierId(supplierId);
            sSplit.setSettlementGroupId(groupId);
            sSplit.setLedgerEntryId(entry.getId());
            sSplit.setPaymentMode(sp.paymentMode());
            sSplit.setAmount(sp.amount());
            sSplit.setReferenceNumber(sp.referenceNumber());
            sSplit.setChequeDate(sp.chequeDate());
            sSplit.setNotes(noteText);
            sSplit.setPaidAt(now.plusMillis(i));
            sSplit.setRecordedByUsername(actor);
            SupplierSettlementSplit savedSplit = supplierSettlementSplitRepository.saveAndFlush(sSplit);
            splitDtos.add(toSettlementSplitDto(savedSplit));
        }

        InventoryDtos.SupplierDto supplierDto = toSupplierDto(tenantId, savedSupplier);
        InventoryDtos.SupplierLedgerEntryDto finalEntryDto = ledgerEntryDtos.getLast();

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SUPPLIER_PAYMENT_RECORDED,
                "Supplier",
                String.valueOf(supplierId),
                actor,
                SecurityUtils.currentTerminalCode(),
                "Recorded supplier settlement of " + totalAmount + " (" + summaryMode + ", " + resolvedSplits.size()
                        + " split(s)) to " + savedSupplier.getName() + " (remaining payable: " + updatedPayable + ")",
                null,
                Map.of(
                        "supplierId", supplierId,
                        "amount", totalAmount,
                        "paymentMode", summaryMode,
                        "splitCount", resolvedSplits.size(),
                        "remainingPayable", updatedPayable,
                        "settledPurchaseIds", settledIds
                )
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SUPPLIER_PAYMENT_RECORDED"));

        return new InventoryDtos.RecordSupplierPaymentResponse(
                supplierDto,
                finalEntryDto,
                settledIds,
                splitDtos,
                ledgerEntryDtos
        );
    }

    @Transactional(readOnly = true)
    public InventoryDtos.SupplierLedgerPageDto getSupplierLedger(
            Long supplierId,
            int purchasesPage,
            int purchasesSize,
            int entriesPage,
            int entriesSize
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        Supplier supplier = supplierRepository.findByIdAndTenantId(supplierId, tenantId)
                .orElseThrow(() -> new NotFoundException("Supplier not found: " + supplierId));

        InventoryDtos.SupplierDto supplierDto = toSupplierDto(tenantId, supplier);

        int safePPage = Math.max(0, purchasesPage);
        int safePSize = Math.min(50, Math.max(1, purchasesSize));
        int safeEPage = Math.max(0, entriesPage);
        int safeESize = Math.min(100, Math.max(1, entriesSize));

        Page<PurchaseInvoice> invoicePage = purchaseInvoiceRepository.findByTenantIdAndSupplierIdOrderByInvoiceDateDescIdDesc(
                tenantId, supplierId, PageRequest.of(safePPage, safePSize));
        Page<SupplierLedgerEntry> entryPage = supplierLedgerEntryRepository.findByTenantIdAndSupplierIdOrderByCreatedAtDescIdDesc(
                tenantId, supplierId, PageRequest.of(safeEPage, safeESize));

        Set<Long> itemIds = invoicePage.getContent().stream()
                .flatMap(inv -> inv.getItems().stream())
                .map(PurchaseItem::getItemId)
                .collect(Collectors.toSet());
        Map<Long, CatalogDtos.MedicineItemDto> catalogMap = itemIds.isEmpty()
                ? Map.of()
                : catalogService.getMedicinesByIds(itemIds);

        List<Long> purchaseIds = invoicePage.getContent().stream()
                .map(PurchaseInvoice::getId)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, List<InventoryDtos.PurchasePaymentSplitDto>> splitsByPurchase = loadSplitsByPurchase(tenantId, purchaseIds);

        List<InventoryDtos.PurchaseInvoiceDto> purchaseDtos = invoicePage.getContent().stream()
                .map(inv -> InventoryServiceImpl.mapPurchaseInvoiceDto(
                        inv,
                        supplier.getName(),
                        catalogMap,
                        splitsByPurchase.getOrDefault(inv.getId(), List.of())
                ))
                .toList();
        List<InventoryDtos.SupplierLedgerEntryDto> entryDtos = entryPage.getContent().stream()
                .map(SupplierPayablesService::toLedgerEntryDto)
                .toList();

        return new InventoryDtos.SupplierLedgerPageDto(
                supplierDto,
                purchaseDtos,
                invoicePage.getNumber(),
                invoicePage.getTotalPages(),
                invoicePage.getTotalElements(),
                entryDtos,
                entryPage.getNumber(),
                entryPage.getTotalPages(),
                entryPage.getTotalElements()
        );
    }

    private List<Long> allocateCreditAcrossUnpaidInvoices(
            UUID tenantId,
            Long supplierId,
            BigDecimal creditAmount,
            @Nullable Long targetPurchaseId,
            @Nullable String settlementMode,
            @Nullable String settlementRef
    ) {
        BigDecimal remaining = creditAmount.setScale(2, RoundingMode.HALF_UP);
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            return List.of();
        }

        List<PurchaseInvoice> candidates = new ArrayList<>();
        if (targetPurchaseId != null) {
            PurchaseInvoice target = purchaseInvoiceRepository.findByIdAndTenantId(targetPurchaseId, tenantId)
                    .orElseThrow(() -> new NotFoundException("Purchase invoice not found: " + targetPurchaseId));
            if (!Objects.equals(target.getSupplierId(), supplierId)) {
                throw new BusinessRuleException("PURCHASE_SUPPLIER_MISMATCH",
                        "Selected invoice does not belong to supplier #" + supplierId);
            }
            if (target.getBalancePayable().compareTo(BigDecimal.ZERO) > 0) {
                candidates.add(target);
            }
        }

        for (PurchaseInvoice inv : purchaseInvoiceRepository.findUnpaidBySupplierOrderByOldestDueFirst(tenantId, supplierId)) {
            if (targetPurchaseId == null || !Objects.equals(inv.getId(), targetPurchaseId)) {
                candidates.add(inv);
            }
        }

        List<Long> settledIds = new ArrayList<>();
        for (PurchaseInvoice inv : candidates) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal due = inv.getBalancePayable().setScale(2, RoundingMode.HALF_UP);
            if (due.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal applied = due.min(remaining).setScale(2, RoundingMode.HALF_UP);
            BigDecimal newDue = due.subtract(applied).setScale(2, RoundingMode.HALF_UP);
            inv.setAmountPaid(inv.getAmountPaid().add(applied).setScale(2, RoundingMode.HALF_UP));
            inv.setBalancePayable(newDue);
            inv.setPaymentStatus(newDue.compareTo(BigDecimal.ZERO) == 0 ? "PAID" : "PARTIAL_CREDIT");
            if (settlementMode != null && (inv.getPaymentMode() == null || "CREDIT".equalsIgnoreCase(inv.getPaymentMode()))) {
                inv.setPaymentMode(settlementMode);
            }
            if (settlementRef != null && inv.getPaymentReference() == null) {
                inv.setPaymentReference(settlementRef);
            }
            purchaseInvoiceRepository.save(inv);
            settledIds.add(Objects.requireNonNull(inv.getId()));
            remaining = remaining.subtract(applied).setScale(2, RoundingMode.HALF_UP);
        }
        return settledIds;
    }

    private SupplierLedgerEntry saveLedgerEntry(
            UUID tenantId,
            Long supplierId,
            @Nullable Long purchaseInvoiceId,
            @Nullable Long supplierReturnId,
            String entryType,
            String referenceNumber,
            @Nullable String paymentMode,
            BigDecimal amount,
            BigDecimal runningPayableBalance,
            @Nullable String notes
    ) {
        SupplierLedgerEntry entry = new SupplierLedgerEntry();
        entry.setId(UUID.randomUUID());
        entry.setTenantId(tenantId);
        entry.setSupplierId(supplierId);
        entry.setPurchaseInvoiceId(purchaseInvoiceId);
        entry.setSupplierReturnId(supplierReturnId);
        entry.setEntryType(entryType);
        entry.setReferenceNumber(referenceNumber);
        entry.setPaymentMode(paymentMode);
        entry.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        entry.setRunningPayableBalance(runningPayableBalance.setScale(2, RoundingMode.HALF_UP));
        entry.setNotes(notes);
        entry.setRecordedByUsername(SecurityUtils.currentUsername());
        entry.setCreatedAt(Instant.now());
        return supplierLedgerEntryRepository.saveAndFlush(entry);
    }

    private Map<Long, PurchaseInvoiceRepository.SupplierInvoiceAggregate> loadMetricsBySupplier(UUID tenantId) {
        Map<Long, PurchaseInvoiceRepository.SupplierInvoiceAggregate> map = new LinkedHashMap<>();
        for (PurchaseInvoiceRepository.SupplierInvoiceAggregate agg : purchaseInvoiceRepository.summarizeBySupplier(tenantId, LocalDate.now())) {
            map.put(agg.getSupplierId(), agg);
        }
        return map;
    }

    private static InventoryDtos.SupplierLedgerEntryDto toLedgerEntryDto(SupplierLedgerEntry entry) {
        return new InventoryDtos.SupplierLedgerEntryDto(
                entry.getId(),
                entry.getSupplierId(),
                entry.getPurchaseInvoiceId(),
                entry.getSupplierReturnId(),
                entry.getEntryType(),
                entry.getReferenceNumber(),
                entry.getPaymentMode(),
                entry.getAmount().setScale(2, RoundingMode.HALF_UP),
                entry.getRunningPayableBalance().setScale(2, RoundingMode.HALF_UP),
                entry.getNotes(),
                entry.getRecordedByUsername(),
                entry.getCreatedAt()
        );
    }

    public Map<Long, List<InventoryDtos.PurchasePaymentSplitDto>> loadSplitsByPurchase(
            UUID tenantId,
            List<Long> purchaseIds
    ) {
        if (purchaseIds == null || purchaseIds.isEmpty()) {
            return Map.of();
        }
        return purchasePaymentSplitRepository.findByTenantIdAndPurchaseIdInOrderByPaidAtAscIdAsc(tenantId, purchaseIds)
                .stream()
                .collect(Collectors.groupingBy(
                        PurchasePaymentSplit::getPurchaseId,
                        Collectors.mapping(SupplierPayablesService::toSplitDto, Collectors.toList())
                ));
    }

    public static InventoryDtos.PurchasePaymentSplitDto toSplitDto(PurchasePaymentSplit split) {
        return new InventoryDtos.PurchasePaymentSplitDto(
                split.getId(),
                split.getPaymentMode(),
                split.getAmount().setScale(2, RoundingMode.HALF_UP),
                split.getReferenceNumber(),
                split.getChequeDate(),
                split.getNotes(),
                split.getPaidAt(),
                split.getRecordedByUsername()
        );
    }

    private static InventoryDtos.PurchasePaymentSplitDto toSettlementSplitDto(SupplierSettlementSplit split) {
        return new InventoryDtos.PurchasePaymentSplitDto(
                split.getId(),
                split.getPaymentMode(),
                split.getAmount().setScale(2, RoundingMode.HALF_UP),
                split.getReferenceNumber(),
                split.getChequeDate(),
                split.getNotes(),
                split.getPaidAt(),
                split.getRecordedByUsername()
        );
    }

    private static String normalizeMode(@Nullable String raw, String defaultVal, Set<String> allowed) {
        String normalized = (raw == null || raw.isBlank())
                ? defaultVal
                : raw.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new BusinessRuleException("INVALID_PAYMENT_MODE", "Unsupported payment mode: " + normalized);
        }
        return normalized;
    }

    private static @Nullable String trimToNull(@Nullable String s) {
        if (s == null) return null;
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
