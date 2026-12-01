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
import com.raysi.pharmaflow.inventory.model.Supplier;
import com.raysi.pharmaflow.inventory.model.SupplierLedgerEntry;
import com.raysi.pharmaflow.inventory.model.SupplierReturn;
import com.raysi.pharmaflow.inventory.repository.PurchaseInvoiceRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierLedgerEntryRepository;
import com.raysi.pharmaflow.inventory.repository.SupplierRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
            "CASH", "BANK_TRANSFER", "CHEQUE", "UPI_ONLINE", "CREDIT"
    );
    private static final Set<String> SETTLEMENT_PAYMENT_MODES = Set.of(
            "CASH", "BANK_TRANSFER", "CHEQUE", "UPI_ONLINE"
    );

    private final SupplierRepository supplierRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SupplierLedgerEntryRepository supplierLedgerEntryRepository;
    private final CatalogService catalogService;
    private final ApplicationEventPublisher eventPublisher;

    public SupplierPayablesService(
            SupplierRepository supplierRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            SupplierLedgerEntryRepository supplierLedgerEntryRepository,
            CatalogService catalogService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.supplierRepository = supplierRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.supplierLedgerEntryRepository = supplierLedgerEntryRepository;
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

    public void applyPurchasePayable(
            UUID tenantId,
            Supplier lockedSupplier,
            PurchaseInvoice savedInvoice,
            InventoryDtos.CreatePurchaseInvoiceRequest request
    ) {
        BigDecimal total = savedInvoice.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
        String mode = normalizeMode(request.paymentMode(), "CREDIT", PURCHASE_PAYMENT_MODES);

        BigDecimal paid;
        if (request.amountPaid() != null) {
            paid = request.amountPaid().setScale(2, RoundingMode.HALF_UP);
        } else if ("CREDIT".equals(mode)) {
            paid = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        } else {
            paid = total;
        }

        if (paid.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT", "Amount paid cannot be negative.");
        }
        if (paid.compareTo(total) > 0) {
            throw new BusinessRuleException("PAYMENT_EXCEEDS_TOTAL",
                    "Amount paid (" + paid + ") cannot exceed purchase invoice total (" + total + ").");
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

        savedInvoice.setPaymentMode(mode);
        savedInvoice.setPaymentStatus(paymentStatus);
        savedInvoice.setAmountPaid(paid);
        savedInvoice.setBalancePayable(balancePayable);
        savedInvoice.setCreditDays(creditDays);
        savedInvoice.setDueDate(dueDate);
        savedInvoice.setPaymentReference(trimToNull(request.paymentReference()));
        purchaseInvoiceRepository.saveAndFlush(savedInvoice);

        if (balancePayable.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal newPayable = lockedSupplier.getPayableBalance().add(balancePayable).setScale(2, RoundingMode.HALF_UP);
            lockedSupplier.setPayableBalance(newPayable);
            supplierRepository.saveAndFlush(lockedSupplier);

            String note = paid.compareTo(BigDecimal.ZERO) > 0
                    ? "Part-paid " + paid + " (" + mode + "); credit balance +" + balancePayable + " due " + dueDate
                    : "Credit purchase (" + creditDays + "d terms, due " + dueDate + ")";
            saveLedgerEntry(
                    tenantId,
                    Objects.requireNonNull(lockedSupplier.getId()),
                    savedInvoice.getId(),
                    null,
                    "PURCHASE_CREDIT_DEBIT",
                    savedInvoice.getInvoiceNumber(),
                    mode,
                    balancePayable,
                    newPayable,
                    note
            );
        }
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

        String mode = normalizeMode(request.paymentMode(), "CASH", SETTLEMENT_PAYMENT_MODES);
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT", "Supplier payment amount must be positive.");
        }

        BigDecimal currentPayable = supplier.getPayableBalance().setScale(2, RoundingMode.HALF_UP);
        if (currentPayable.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("NO_PAYABLE_BALANCE",
                    "Supplier " + supplier.getName() + " has no outstanding payable balance.");
        }
        if (amount.compareTo(currentPayable) > 0) {
            throw new BusinessRuleException("PAYMENT_EXCEEDS_PAYABLE",
                    "Payment amount (" + amount + ") exceeds supplier payable balance (" + currentPayable + ").");
        }

        String ref = trimToNull(request.referenceNumber());
        List<Long> settledIds = allocateCreditAcrossUnpaidInvoices(
                tenantId,
                supplierId,
                amount,
                request.targetPurchaseId(),
                mode,
                ref
        );

        BigDecimal updatedPayable = currentPayable.subtract(amount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        supplier.setPayableBalance(updatedPayable);
        Supplier savedSupplier = supplierRepository.saveAndFlush(supplier);

        Long primaryPurchaseId = request.targetPurchaseId() != null
                ? request.targetPurchaseId()
                : (settledIds.isEmpty() ? null : settledIds.getFirst());

        SupplierLedgerEntry entry = saveLedgerEntry(
                tenantId,
                supplierId,
                primaryPurchaseId,
                null,
                "SUPPLIER_PAYMENT",
                ref != null ? ref : "PAY-" + Instant.now().toEpochMilli(),
                mode,
                amount,
                updatedPayable,
                trimToNull(request.notes())
        );

        InventoryDtos.SupplierDto supplierDto = toSupplierDto(tenantId, savedSupplier);
        InventoryDtos.SupplierLedgerEntryDto entryDto = toLedgerEntryDto(entry);

        eventPublisher.publishEvent(new AuditLogEvent(
                tenantId,
                AuditLogEvent.AuditActionType.SUPPLIER_PAYMENT_RECORDED,
                "Supplier",
                String.valueOf(supplierId),
                SecurityUtils.currentUsername(),
                SecurityUtils.currentTerminalCode(),
                "Recorded supplier payment of " + amount + " via " + mode + " to " + savedSupplier.getName()
                        + " (remaining payable: " + updatedPayable + ")",
                null,
                Map.of(
                        "supplierId", supplierId,
                        "amount", amount,
                        "paymentMode", mode,
                        "remainingPayable", updatedPayable,
                        "settledPurchaseIds", settledIds
                )
        ));
        eventPublisher.publishEvent(new TenantDataChangedEvent(tenantId, "SUPPLIER_PAYMENT_RECORDED"));

        return new InventoryDtos.RecordSupplierPaymentResponse(supplierDto, entryDto, settledIds);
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

        List<InventoryDtos.PurchaseInvoiceDto> purchaseDtos = invoicePage.getContent().stream()
                .map(inv -> InventoryServiceImpl.mapPurchaseInvoiceDto(inv, supplier.getName(), catalogMap))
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
