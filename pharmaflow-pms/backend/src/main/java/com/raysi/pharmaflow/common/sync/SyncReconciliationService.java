package com.raysi.pharmaflow.common.sync;

import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.billing.model.BillPayment;
import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.model.PaymentMode;
import com.raysi.pharmaflow.billing.model.SalesBill;
import com.raysi.pharmaflow.billing.model.SalesBillItem;
import com.raysi.pharmaflow.billing.repository.SalesBillRepository;
import com.raysi.pharmaflow.billing.service.BillingService;
import com.raysi.pharmaflow.catalog.model.DosageForm;
import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.catalog.model.MedicineItem;
import com.raysi.pharmaflow.catalog.model.UnitType;
import com.raysi.pharmaflow.catalog.repository.MedicineItemRepository;
import com.raysi.pharmaflow.common.event.RealtimeSyncService;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.customer.dto.CustomerDtos;
import com.raysi.pharmaflow.customer.model.Customer;
import com.raysi.pharmaflow.customer.model.CustomerCreditPayment;
import com.raysi.pharmaflow.customer.repository.CustomerCreditPaymentRepository;
import com.raysi.pharmaflow.customer.repository.CustomerRepository;
import com.raysi.pharmaflow.customer.service.CustomerService;
import com.raysi.pharmaflow.inventory.model.SellUnitMode;
import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.service.TenantService;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SyncReconciliationService {

    private final SyncOutboxReceiptRepository receiptRepository;
    private final CustomerService customerService;
    private final CustomerRepository customerRepository;
    private final CustomerCreditPaymentRepository paymentRepository;
    private final BillingService billingService;
    private final SalesBillRepository salesBillRepository;
    private final MedicineItemRepository medicineItemRepository;
    private final TenantService tenantService;
    private final RealtimeSyncService realtimeSyncService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public SyncReconciliationService(
            SyncOutboxReceiptRepository receiptRepository,
            CustomerService customerService,
            CustomerRepository customerRepository,
            CustomerCreditPaymentRepository paymentRepository,
            BillingService billingService,
            SalesBillRepository salesBillRepository,
            MedicineItemRepository medicineItemRepository,
            TenantService tenantService,
            RealtimeSyncService realtimeSyncService,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager
    ) {
        this.receiptRepository = receiptRepository;
        this.customerService = customerService;
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
        this.billingService = billingService;
        this.salesBillRepository = salesBillRepository;
        this.medicineItemRepository = medicineItemRepository;
        this.tenantService = tenantService;
        this.realtimeSyncService = realtimeSyncService;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(txManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public SyncDtos.ReplayBatchResponse replayBatch(SyncDtos.ReplayBatchRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<SyncDtos.ReplayMutationItem> ordered = new ArrayList<>(request.items());
        ordered.sort(Comparator.comparing(
                item -> item.createdAt() != null ? item.createdAt() : Instant.EPOCH
        ));

        Map<Long, Long> tempCustomerIdMap = new HashMap<>();
        List<SyncDtos.ReplayItemResult> results = new ArrayList<>(ordered.size());
        int synced = 0;
        int duplicates = 0;
        int failed = 0;

        for (SyncDtos.ReplayMutationItem item : ordered) {
            SyncDtos.ReplayItemResult res = requiresNewTx.execute(status -> {
                try {
                    return processSingleReplayItem(tenantId, item, tempCustomerIdMap);
                } catch (Exception ex) {
                    status.setRollbackOnly();
                    return new SyncDtos.ReplayItemResult(
                            item.clientMutationId(),
                            item.operationType(),
                            SyncDtos.ReplayStatus.FAILED,
                            null,
                            ex.getMessage() != null ? ex.getMessage() : "Replay error",
                            null
                    );
                }
            });
            if (res == null) {
                failed++;
                results.add(new SyncDtos.ReplayItemResult(
                        item.clientMutationId(),
                        item.operationType(),
                        SyncDtos.ReplayStatus.FAILED,
                        null,
                        "Transaction returned null",
                        null
                ));
                continue;
            }
            results.add(res);
            switch (res.status()) {
                case SYNCED -> synced++;
                case DUPLICATE_SKIPPED -> duplicates++;
                case FAILED -> failed++;
            }
        }

        if (synced > 0) {
            realtimeSyncService.dispatch(
                    tenantId,
                    List.of("POS", "INVENTORY", "SALES", "CUSTOMERS", "SHIFTS", "RECONNECTED"),
                    "OFFLINE_OUTBOX_REPLAY"
            );
        }

        return new SyncDtos.ReplayBatchResponse(ordered.size(), synced, duplicates, failed, results);
    }

    private SyncDtos.ReplayItemResult processSingleReplayItem(
            UUID tenantId,
            SyncDtos.ReplayMutationItem item,
            Map<Long, Long> tempCustomerIdMap
    ) throws Exception {
        String mutationId = item.clientMutationId().trim();
        Optional<SyncOutboxReceipt> existing = receiptRepository.findByTenantIdAndClientMutationId(tenantId, mutationId);
        if (existing.isPresent()) {
            SyncOutboxReceipt rec = existing.get();
            if (item.tempCustomerId() != null && item.operationType() == SyncDtos.ReplayOperationType.CREATE_CUSTOMER) {
                try {
                    tempCustomerIdMap.put(item.tempCustomerId(), Long.parseLong(rec.getEntityId()));
                } catch (NumberFormatException ignored) {
                }
            }
            JsonNode cached = safeParseTree(rec.getResponseJson());
            return new SyncDtos.ReplayItemResult(
                    mutationId,
                    item.operationType(),
                    SyncDtos.ReplayStatus.DUPLICATE_SKIPPED,
                    rec.getEntityId(),
                    "Already synced",
                    cached
            );
        }

        String entityId;
        Object responseObj;

        switch (item.operationType()) {
            case CREATE_CUSTOMER -> {
                CustomerDtos.UpsertCustomerRequest req = objectMapper.treeToValue(
                        item.payload(),
                        CustomerDtos.UpsertCustomerRequest.class
                );
                CustomerDtos.CustomerDto created = customerService.createCustomer(req);
                customerRepository.findByIdAndTenantId(created.id(), tenantId).ifPresent(c -> {
                    c.setClientMutationId(mutationId);
                    customerRepository.save(c);
                });
                if (item.tempCustomerId() != null) {
                    tempCustomerIdMap.put(item.tempCustomerId(), created.id());
                }
                entityId = String.valueOf(created.id());
                responseObj = created;
            }
            case UPDATE_CUSTOMER -> {
                Long targetId = resolveCustomerRef(item.targetId(), tempCustomerIdMap);
                if (targetId == null) {
                    throw new IllegalArgumentException("Missing customer targetId for UPDATE_CUSTOMER");
                }
                CustomerDtos.UpsertCustomerRequest req = objectMapper.treeToValue(
                        item.payload(),
                        CustomerDtos.UpsertCustomerRequest.class
                );
                CustomerDtos.CustomerDto updated = customerService.updateCustomer(targetId, req);
                entityId = String.valueOf(updated.id());
                responseObj = updated;
            }
            case RECORD_REPAYMENT -> {
                Long targetId = resolveCustomerRef(item.targetId(), tempCustomerIdMap);
                if (targetId == null) {
                    throw new IllegalArgumentException("Missing customer targetId for RECORD_REPAYMENT");
                }
                CustomerDtos.RecordCreditRepaymentRequest req = objectMapper.treeToValue(
                        item.payload(),
                        CustomerDtos.RecordCreditRepaymentRequest.class
                );
                CustomerDtos.CustomerCreditPaymentDto payment = customerService.recordCreditRepayment(targetId, req);
                paymentRepository.findById(payment.id()).ifPresent(p -> {
                    if (tenantId.equals(p.getTenantId())) {
                        p.setClientMutationId(mutationId);
                        paymentRepository.save(p);
                    }
                });
                entityId = String.valueOf(payment.id());
                responseObj = payment;
            }
            case HOLD_BILL -> {
                BillingDtos.HoldBillRequest raw = objectMapper.treeToValue(
                        item.payload(),
                        BillingDtos.HoldBillRequest.class
                );
                Long resolvedCust = resolveCustomerRef(raw.customerId(), tempCustomerIdMap);
                BillingDtos.HoldBillRequest adjusted = new BillingDtos.HoldBillRequest(
                        raw.heldBillId(),
                        raw.customerName(),
                        raw.customerPhone(),
                        raw.billDiscountPercent(),
                        raw.holdLabel(),
                        raw.notes(),
                        raw.controlledPatientDetails(),
                        raw.items(),
                        resolvedCust
                );
                BillingDtos.SalesBillDto held = billingService.holdBill(adjusted);
                salesBillRepository.findByIdAndTenantId(held.id(), tenantId).ifPresent(b -> {
                    b.setClientMutationId(mutationId);
                    salesBillRepository.save(b);
                });
                entityId = String.valueOf(held.id());
                responseObj = held;
            }
            case FINALIZE_SALE -> {
                BillingDtos.FinalizeBillRequest raw = objectMapper.treeToValue(
                        item.payload(),
                        BillingDtos.FinalizeBillRequest.class
                );
                Long resolvedCust = resolveCustomerRef(raw.customerId(), tempCustomerIdMap);
                BillingDtos.FinalizeBillRequest adjusted = new BillingDtos.FinalizeBillRequest(
                        raw.heldBillId(),
                        raw.customerName(),
                        raw.customerPhone(),
                        raw.billDiscountPercent(),
                        raw.notes(),
                        raw.controlledPatientDetails(),
                        raw.items(),
                        raw.payments(),
                        resolvedCust
                );
                BillingDtos.SalesBillDto finalized = billingService.finalizeBill(adjusted);
                salesBillRepository.findByIdAndTenantId(finalized.id(), tenantId).ifPresent(b -> {
                    b.setClientMutationId(mutationId);
                    salesBillRepository.save(b);
                });
                entityId = String.valueOf(finalized.id());
                responseObj = finalized;
            }
            default -> throw new IllegalArgumentException("Unsupported operation: " + item.operationType());
        }

        String responseJson = objectMapper.writeValueAsString(responseObj);
        SyncOutboxReceipt receipt = new SyncOutboxReceipt();
        receipt.setId(UUID.randomUUID());
        receipt.setTenantId(tenantId);
        receipt.setClientMutationId(mutationId);
        receipt.setOperationType(item.operationType().name());
        receipt.setEntityId(entityId);
        receipt.setResponseJson(responseJson);
        receipt.setProcessedAt(Instant.now());
        receiptRepository.saveAndFlush(receipt);

        return new SyncDtos.ReplayItemResult(
                mutationId,
                item.operationType(),
                SyncDtos.ReplayStatus.SYNCED,
                entityId,
                "Synced cleanly",
                safeParseTree(responseJson)
        );
    }

    @Transactional(readOnly = true)
    public SyncDtos.WorkspaceSnapshotDto exportWorkspaceSnapshot(@Nullable Instant since) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.StoreSettingsDto store = tenantService.getStoreSettings();
        String tenantSlug = store.tenantSlug();

        List<MedicineItem> medicines = medicineItemRepository.findByTenantIdOrderByIdAsc(tenantId);
        List<SyncDtos.PeerMedicineRecord> medRecords = medicines.stream()
                .filter(m -> since == null || !m.getUpdatedAt().isBefore(since))
                .map(m -> new SyncDtos.PeerMedicineRecord(
                        m.getSku(),
                        m.getBarcode(),
                        m.getBrandName(),
                        m.getGenericSalt(),
                        m.getSaltComponentsJson(),
                        m.isSaltNotApplicable(),
                        m.getDefaultCourseDays(),
                        m.getManufacturer(),
                        m.getDosageForm().name(),
                        m.getUnitType().name(),
                        m.getUnitsPerPack(),
                        m.getHsnOrCategoryCode(),
                        m.getTaxRatePercent(),
                        m.getDrugSchedule().name(),
                        m.getReorderLevelBaseUnits(),
                        m.isActive(),
                        m.getUpdatedAt()
                ))
                .toList();

        List<Customer> customers = customerRepository.findByTenantIdOrderByIdAsc(tenantId);
        Map<Long, Customer> custById = new HashMap<>(customers.size());
        Map<Long, String> syncKeyByCustId = new HashMap<>(customers.size());
        List<SyncDtos.PeerCustomerRecord> custRecords = new ArrayList<>();
        for (Customer c : customers) {
            if (c.getId() != null) {
                custById.put(c.getId(), c);
            }
            String key = c.getClientMutationId() != null && !c.getClientMutationId().isBlank()
                    ? c.getClientMutationId()
                    : buildCustomerSyncKey(tenantSlug, c);
            if (c.getId() != null) {
                syncKeyByCustId.put(c.getId(), key);
            }
            if (since == null || !c.getUpdatedAt().isBefore(since)) {
                custRecords.add(new SyncDtos.PeerCustomerRecord(
                        key,
                        c.getName(),
                        c.getPhone(),
                        c.getPhoneCountryCode(),
                        c.getIdDocumentType(),
                        c.getIdDocumentNumber(),
                        c.getAddress(),
                        c.getCreditLimit(),
                        c.getCreditBalance(),
                        c.getChronicNotes(),
                        c.isActive(),
                        c.getDeletedAt(),
                        c.getUpdatedAt()
                ));
            }
        }

        List<CustomerCreditPayment> repayments = paymentRepository.findByTenantIdOrderByCreatedAtAscIdAsc(tenantId);
        List<SyncDtos.PeerRepaymentRecord> payRecords = new ArrayList<>();
        for (CustomerCreditPayment p : repayments) {
            if (since != null && p.getCreatedAt().isBefore(since)) continue;
            Customer cust = custById.get(p.getCustomerId());
            String payKey = p.getClientMutationId() != null && !p.getClientMutationId().isBlank()
                    ? p.getClientMutationId()
                    : "PEER_PAY:" + tenantSlug + ":" + p.getId() + ":" + p.getAmount().toPlainString();
            payRecords.add(new SyncDtos.PeerRepaymentRecord(
                    payKey,
                    syncKeyByCustId.get(p.getCustomerId()),
                    cust != null ? cust.getPhone() : "",
                    cust != null ? cust.getName() : "",
                    p.getAmount(),
                    p.getPaymentMode(),
                    p.getTransactionType(),
                    p.getReferenceNo(),
                    p.getNotes(),
                    p.getReceivedBy(),
                    p.getTerminalCode(),
                    p.getTerminalDisplayName(),
                    p.getCreatedAt()
            ));
        }

        Map<Long, String> skuByMedId = new HashMap<>(medicines.size());
        for (MedicineItem m : medicines) {
            if (m.getId() != null) {
                skuByMedId.put(m.getId(), m.getSku());
            }
        }

        List<SalesBill> bills = salesBillRepository.findByTenantIdAndStatusOrderByFinalizedAtAscIdAsc(
                tenantId,
                BillStatus.FINALIZED
        );
        List<SyncDtos.PeerInvoiceRecord> invRecords = new ArrayList<>();
        for (SalesBill b : bills) {
            Instant stamp = b.getFinalizedAt() != null ? b.getFinalizedAt() : b.getCreatedAt();
            if (since != null && stamp.isBefore(since)) continue;
            String invNo = b.getInvoiceNumber() != null ? b.getInvoiceNumber() : String.valueOf(b.getId());
            String invKey = b.getClientMutationId() != null && !b.getClientMutationId().isBlank()
                    ? b.getClientMutationId()
                    : "PEER_INV:" + tenantSlug + ":" + invNo + ":" + stamp.toEpochMilli();
            List<SyncDtos.PeerBillItemRecord> itemRecords = b.getItems().stream()
                    .map(it -> new SyncDtos.PeerBillItemRecord(
                            skuByMedId.get(it.getItemId()),
                            it.getItemBrandName(),
                            it.getItemGenericSalt(),
                            it.getDosageForm().name(),
                            it.getUnitType().name(),
                            it.getDrugSchedule().name(),
                            it.getBatchNumber(),
                            it.getExpiryDate(),
                            it.getSellUnitMode().name(),
                            it.getQuantity(),
                            it.getUnitsPerPack(),
                            it.getBaseUnitsDeducted(),
                            it.getUnitMrpPerPack(),
                            it.getLineGrossAmount(),
                            it.getDiscountPercent(),
                            it.getDiscountAmount(),
                            it.getTaxableAmount(),
                            it.getTaxRatePercent(),
                            it.getTaxAmount(),
                            it.getLineTotal(),
                            it.getCourseDays()
                    ))
                    .toList();
            List<SyncDtos.PeerBillPaymentRecord> paySplits = b.getPayments().stream()
                    .map(pm -> new SyncDtos.PeerBillPaymentRecord(
                            pm.getPaymentMode().name(),
                            pm.getAmount(),
                            pm.getReferenceNo()
                    ))
                    .toList();

            invRecords.add(new SyncDtos.PeerInvoiceRecord(
                    invKey,
                    invNo,
                    b.getCustomerId() != null ? syncKeyByCustId.get(b.getCustomerId()) : null,
                    b.getCustomerPhone(),
                    b.getCustomerName(),
                    b.getTerminalCode(),
                    b.getTerminalDisplayName(),
                    b.getCashierUsername(),
                    b.getSubtotalAmount(),
                    b.getLineDiscountTotal(),
                    b.getBillDiscountPercent(),
                    b.getBillDiscountAmount(),
                    b.getTaxableAmount(),
                    b.getTaxAmount(),
                    b.getGrandTotal(),
                    b.getPaidAmount(),
                    b.getChangeAmount(),
                    b.getNotes(),
                    b.getFinalizedAt(),
                    b.getCreatedAt(),
                    itemRecords,
                    paySplits
            ));
        }

        return new SyncDtos.WorkspaceSnapshotDto(
                tenantId,
                tenantSlug,
                store.storeName(),
                Instant.now(),
                medRecords,
                custRecords,
                payRecords,
                invRecords
        );
    }

    @Transactional
    public SyncDtos.PeerReconcileResponse reconcilePeerSnapshot(SyncDtos.PeerReconcileRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        TenantDtos.StoreSettingsDto store = tenantService.getStoreSettings();
        SyncDtos.WorkspaceSnapshotDto snap = request.snapshot();

        if (snap == null) {
            return new SyncDtos.PeerReconcileResponse(
                    store.storeName(), 0, 0, 0, 0, 0, 0, exportWorkspaceSnapshot(null)
            );
        }

        int medsAdded = 0;
        int custAdded = 0;
        int custMerged = 0;
        int invImported = 0;
        int payImported = 0;
        int dupSkipped = 0;

        // 1. Reconcile catalog medicines by SKU
        Map<String, MedicineItem> medBySku = new HashMap<>();
        for (MedicineItem m : medicineItemRepository.findByTenantIdOrderByIdAsc(tenantId)) {
            medBySku.put(m.getSku().trim().toUpperCase(Locale.ROOT), m);
        }
        for (SyncDtos.PeerMedicineRecord pm : snap.medicines()) {
            String skuKey = pm.sku().trim().toUpperCase(Locale.ROOT);
            if (medBySku.containsKey(skuKey)) {
                continue;
            }
            MedicineItem createdMed = new MedicineItem();
            createdMed.setTenantId(tenantId);
            createdMed.setSku(pm.sku().trim());
            if (pm.barcode() != null && !pm.barcode().isBlank()
                    && !medicineItemRepository.existsByTenantIdAndBarcodeIgnoreCase(tenantId, pm.barcode().trim())) {
                createdMed.setBarcode(pm.barcode().trim());
            }
            createdMed.setBrandName(pm.brandName());
            createdMed.setGenericSalt(pm.genericSalt());
            createdMed.setSaltComponentsJson(pm.saltComponentsJson() != null ? pm.saltComponentsJson() : "[]");
            createdMed.setSaltNotApplicable(pm.saltNotApplicable());
            createdMed.setDefaultCourseDays(pm.defaultCourseDays());
            createdMed.setManufacturer(pm.manufacturer() != null ? pm.manufacturer() : "");
            createdMed.setDosageForm(safeEnum(DosageForm.class, pm.dosageForm(), DosageForm.TABLET));
            createdMed.setUnitType(safeEnum(UnitType.class, pm.unitType(), UnitType.STRIP));
            createdMed.setUnitsPerPack(Math.max(1, pm.unitsPerPack()));
            createdMed.setHsnOrCategoryCode(pm.hsnOrCategoryCode() != null ? pm.hsnOrCategoryCode() : "");
            createdMed.setTaxRatePercent(pm.taxRatePercent() != null ? pm.taxRatePercent() : BigDecimal.ZERO);
            createdMed.setDrugSchedule(safeEnum(DrugSchedule.class, pm.drugSchedule(), DrugSchedule.GENERAL));
            createdMed.setReorderLevelBaseUnits(Math.max(0, pm.reorderLevelBaseUnits()));
            createdMed.setActive(pm.active());
            createdMed.setCreatedAt(Instant.now());
            createdMed.setUpdatedAt(pm.updatedAt() != null ? pm.updatedAt() : Instant.now());
            MedicineItem saved = medicineItemRepository.save(createdMed);
            medBySku.put(skuKey, saved);
            medsAdded++;
        }

        // 2. Reconcile customers idempotently by syncKey / normalized phone / name
        List<Customer> existingCustomers = customerRepository.findByTenantIdOrderByIdAsc(tenantId);
        Map<String, Customer> custBySyncKey = new HashMap<>();
        Map<String, Customer> custByPhone = new HashMap<>();
        Map<String, Customer> custByName = new HashMap<>();
        for (Customer c : existingCustomers) {
            if (c.getClientMutationId() != null && !c.getClientMutationId().isBlank()) {
                custBySyncKey.put(c.getClientMutationId(), c);
            }
            String pNorm = normalizePhoneKey(c.getPhone());
            if (!pNorm.isEmpty()) {
                custByPhone.put(pNorm, c);
            }
            custByName.putIfAbsent(c.getName().trim().toLowerCase(Locale.ROOT), c);
        }

        Map<Long, BigDecimal> newCustomerFallbackCredit = new LinkedHashMap<>();
        for (SyncDtos.PeerCustomerRecord pc : snap.customers()) {
            Customer matched = findMatchingPeerCustomer(pc, custBySyncKey, custByPhone, custByName);
            if (matched == null) {
                Customer created = new Customer();
                created.setTenantId(tenantId);
                created.setClientMutationId(pc.syncKey());
                created.setName(pc.name());
                created.setPhone(pc.phone() != null ? pc.phone() : "");
                created.setPhoneCountryCode(pc.phoneCountryCode() != null && !pc.phoneCountryCode().isBlank()
                        ? pc.phoneCountryCode() : "+977");
                created.setIdDocumentType(pc.idDocumentType());
                created.setIdDocumentNumber(pc.idDocumentNumber());
                created.setAddress(pc.address() != null ? pc.address() : "");
                created.setCreditLimit(pc.creditLimit() != null ? pc.creditLimit() : new BigDecimal("5000.00"));
                created.setCreditBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                created.setChronicNotes(pc.chronicNotes() != null ? pc.chronicNotes() : "");
                created.setActive(pc.active());
                created.setDeletedAt(pc.deletedAt());
                created.setCreatedAt(Instant.now());
                created.setUpdatedAt(pc.updatedAt() != null ? pc.updatedAt() : Instant.now());
                Customer saved = customerRepository.save(created);
                custBySyncKey.put(pc.syncKey(), saved);
                String pNorm = normalizePhoneKey(saved.getPhone());
                if (!pNorm.isEmpty()) custByPhone.put(pNorm, saved);
                custByName.putIfAbsent(saved.getName().trim().toLowerCase(Locale.ROOT), saved);
                if (saved.getId() != null && pc.creditBalance() != null && pc.creditBalance().compareTo(BigDecimal.ZERO) > 0) {
                    newCustomerFallbackCredit.put(saved.getId(), pc.creditBalance().setScale(2, RoundingMode.HALF_UP));
                }
                custAdded++;
            } else if (pc.updatedAt() != null && pc.updatedAt().isAfter(matched.getUpdatedAt())) {
                boolean changed = false;
                if ((matched.getIdDocumentType() == null || matched.getIdDocumentType().isBlank()) && pc.idDocumentType() != null) {
                    matched.setIdDocumentType(pc.idDocumentType());
                    matched.setIdDocumentNumber(pc.idDocumentNumber());
                    changed = true;
                }
                if (matched.getAddress().isBlank() && pc.address() != null && !pc.address().isBlank()) {
                    matched.setAddress(pc.address());
                    changed = true;
                }
                if (matched.getChronicNotes().isBlank() && pc.chronicNotes() != null && !pc.chronicNotes().isBlank()) {
                    matched.setChronicNotes(pc.chronicNotes());
                    changed = true;
                }
                if (changed) {
                    matched.setUpdatedAt(pc.updatedAt());
                    customerRepository.save(matched);
                    custMerged++;
                }
                if (pc.syncKey() != null) {
                    custBySyncKey.putIfAbsent(pc.syncKey(), matched);
                }
            } else if (pc.syncKey() != null) {
                custBySyncKey.putIfAbsent(pc.syncKey(), matched);
            }
        }

        // 3. Reconcile Khata debits & repayments idempotently
        Map<Long, Boolean> importedAnyLedgerForCustomer = new HashMap<>();
        for (SyncDtos.PeerRepaymentRecord pr : snap.repayments()) {
            String key = pr.syncKey();
            if (receiptRepository.existsByTenantIdAndClientMutationId(tenantId, key)
                    || paymentRepository.findByTenantIdAndClientMutationId(tenantId, key).isPresent()) {
                dupSkipped++;
                continue;
            }
            Customer targetCustomer = resolvePeerCustomer(pr.customerSyncKey(), pr.customerPhone(), pr.customerName(),
                    custBySyncKey, custByPhone, custByName);
            if (targetCustomer == null || targetCustomer.getId() == null) {
                continue;
            }

            CustomerCreditPayment p = new CustomerCreditPayment();
            p.setTenantId(tenantId);
            p.setCustomerId(targetCustomer.getId());
            p.setAmount(pr.amount().setScale(2, RoundingMode.HALF_UP));
            p.setPaymentMode(pr.paymentMode());
            p.setTransactionType(pr.transactionType() != null ? pr.transactionType() : "REPAYMENT");
            p.setReferenceNo(pr.referenceNo() != null ? pr.referenceNo() : "");
            p.setNotes(pr.notes() != null ? pr.notes() : "");
            p.setReceivedBy(pr.receivedBy() != null ? pr.receivedBy() : "sync");
            p.setTerminalCode(pr.terminalCode() != null ? pr.terminalCode() : "SYNC");
            p.setTerminalDisplayName(pr.terminalDisplayName() != null ? pr.terminalDisplayName() : "Peer Sync");
            p.setClientMutationId(key);
            p.setCreatedAt(pr.createdAt() != null ? pr.createdAt() : Instant.now());
            CustomerCreditPayment savedPay = paymentRepository.save(p);

            BigDecimal delta = "KHATA_DEBIT".equalsIgnoreCase(p.getTransactionType())
                    ? p.getAmount()
                    : p.getAmount().negate();
            BigDecimal nextBal = targetCustomer.getCreditBalance().add(delta).max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            targetCustomer.setCreditBalance(nextBal);
            targetCustomer.setUpdatedAt(Instant.now());
            customerRepository.save(targetCustomer);
            importedAnyLedgerForCustomer.put(targetCustomer.getId(), true);

            recordReceipt(tenantId, key, "PEER_REPAYMENT", String.valueOf(savedPay.getId()));
            payImported++;
        }

        for (Map.Entry<Long, BigDecimal> e : newCustomerFallbackCredit.entrySet()) {
            if (!Boolean.TRUE.equals(importedAnyLedgerForCustomer.get(e.getKey()))) {
                customerRepository.findByIdAndTenantId(e.getKey(), tenantId).ifPresent(c -> {
                    c.setCreditBalance(e.getValue());
                    customerRepository.save(c);
                });
            }
        }

        // 4. Reconcile finalized invoices idempotently without colliding invoice numbers
        List<SalesBill> existingBills = salesBillRepository.findByTenantIdAndStatusOrderByFinalizedAtAscIdAsc(
                tenantId,
                BillStatus.FINALIZED
        );
        for (SyncDtos.PeerInvoiceRecord pi : snap.invoices()) {
            String key = pi.syncKey();
            if (receiptRepository.existsByTenantIdAndClientMutationId(tenantId, key)
                    || salesBillRepository.findByTenantIdAndClientMutationId(tenantId, key).isPresent()) {
                dupSkipped++;
                continue;
            }
            boolean sameLocalInvoice = existingBills.stream().anyMatch(b ->
                    pi.originInvoiceNumber().equalsIgnoreCase(b.getInvoiceNumber() != null ? b.getInvoiceNumber() : "")
                            && b.getGrandTotal().compareTo(pi.grandTotal()) == 0
                            && pi.customerName().equalsIgnoreCase(b.getCustomerName())
            );
            if (sameLocalInvoice) {
                dupSkipped++;
                recordReceipt(tenantId, key, "PEER_INVOICE", pi.originInvoiceNumber());
                continue;
            }

            Customer billCust = resolvePeerCustomer(pi.customerSyncKey(), pi.customerPhone(), pi.customerName(),
                    custBySyncKey, custByPhone, custByName);

            String invoiceNo = pi.originInvoiceNumber();
            if (invoiceNo == null || invoiceNo.isBlank()
                    || salesBillRepository.existsByTenantIdAndInvoiceNumber(tenantId, invoiceNo)) {
                Long seq = salesBillRepository.nextInvoiceSequenceForTenant(tenantId);
                invoiceNo = "INV-" + store.fiscalYearCode() + "-" + String.format("%06d", seq);
            }

            SalesBill bill = new SalesBill();
            bill.setTenantId(tenantId);
            bill.setInvoiceNumber(invoiceNo);
            bill.setStatus(BillStatus.FINALIZED);
            bill.setTerminalCode(pi.terminalCode() != null ? pi.terminalCode() : "SYNC");
            bill.setTerminalDisplayName(pi.terminalDisplayName() != null ? pi.terminalDisplayName() : "Peer Sync");
            bill.setCashierUsername(pi.cashierUsername() != null ? pi.cashierUsername() : "sync");
            bill.setCustomerId(billCust != null ? billCust.getId() : null);
            bill.setCustomerName(pi.customerName() != null ? pi.customerName() : "Walk-in Customer");
            bill.setCustomerPhone(pi.customerPhone() != null ? pi.customerPhone() : "");
            bill.setSubtotalAmount(pi.subtotalAmount());
            bill.setLineDiscountTotal(pi.lineDiscountTotal());
            bill.setBillDiscountPercent(pi.billDiscountPercent());
            bill.setBillDiscountAmount(pi.billDiscountAmount());
            bill.setTaxableAmount(pi.taxableAmount());
            bill.setTaxAmount(pi.taxAmount());
            bill.setGrandTotal(pi.grandTotal());
            bill.setPaidAmount(pi.paidAmount());
            bill.setChangeAmount(pi.changeAmount());
            String baseNotes = pi.notes() != null ? pi.notes().trim() : "";
            String peerTag = pi.originInvoiceNumber() != null && !pi.originInvoiceNumber().equals(invoiceNo)
                    ? "[Peer #" + pi.originInvoiceNumber() + "]" : "";
            bill.setNotes((baseNotes + (peerTag.isEmpty() ? "" : (baseNotes.isEmpty() ? peerTag : " " + peerTag))));
            bill.setClientMutationId(key);
            bill.setFinalizedAt(pi.finalizedAt() != null ? pi.finalizedAt() : Instant.now());
            bill.setCreatedAt(pi.createdAt() != null ? pi.createdAt() : Instant.now());
            bill.setUpdatedAt(Instant.now());

            for (SyncDtos.PeerBillItemRecord ir : pi.items()) {
                MedicineItem matchedMed = ir.sku() != null
                        ? medBySku.get(ir.sku().trim().toUpperCase(Locale.ROOT))
                        : null;
                Long itemId = matchedMed != null && matchedMed.getId() != null ? matchedMed.getId() : 0L;
                SalesBillItem line = new SalesBillItem();
                line.setTenantId(tenantId);
                line.setItemId(itemId);
                line.setItemBrandName(ir.itemBrandName());
                line.setItemGenericSalt(ir.itemGenericSalt());
                line.setDosageForm(safeEnum(DosageForm.class, ir.dosageForm(), DosageForm.TABLET));
                line.setUnitType(safeEnum(UnitType.class, ir.unitType(), UnitType.STRIP));
                line.setDrugSchedule(safeEnum(DrugSchedule.class, ir.drugSchedule(), DrugSchedule.GENERAL));
                line.setBatchNumber(ir.batchNumber());
                line.setExpiryDate(ir.expiryDate());
                line.setSellUnitMode(safeEnum(SellUnitMode.class, ir.sellUnitMode(), SellUnitMode.PACK));
                line.setQuantity(Math.max(1, ir.quantity()));
                line.setUnitsPerPack(Math.max(1, ir.unitsPerPack()));
                line.setBaseUnitsDeducted(Math.max(1L, ir.baseUnitsDeducted()));
                line.setReturnedBaseUnits(0L);
                line.setUnitMrpPerPack(ir.unitMrpPerPack());
                line.setLineGrossAmount(ir.lineGrossAmount());
                line.setDiscountPercent(ir.discountPercent());
                line.setDiscountAmount(ir.discountAmount());
                line.setTaxableAmount(ir.taxableAmount());
                line.setTaxRatePercent(ir.taxRatePercent());
                line.setTaxAmount(ir.taxAmount());
                line.setLineTotal(ir.lineTotal());
                line.setCourseDays(ir.courseDays());
                bill.addItem(line);
            }
            for (SyncDtos.PeerBillPaymentRecord pr : pi.payments()) {
                BillPayment bp = new BillPayment();
                bp.setTenantId(tenantId);
                bp.setPaymentMode(safeEnum(PaymentMode.class, pr.paymentMode(), PaymentMode.CASH));
                bp.setAmount(pr.amount());
                bp.setReferenceNo(pr.referenceNo() != null ? pr.referenceNo() : "");
                bill.addPayment(bp);
            }

            SalesBill savedBill = salesBillRepository.save(bill);
            existingBills.add(savedBill);
            recordReceipt(tenantId, key, "PEER_INVOICE", String.valueOf(savedBill.getId()));
            invImported++;
        }

        if (medsAdded + custAdded + custMerged + invImported + payImported > 0) {
            realtimeSyncService.dispatch(
                    tenantId,
                    List.of("CUSTOMERS", "INVENTORY", "SALES", "POS", "RECONNECTED"),
                    "PEER_RECONCILED"
            );
        }

        return new SyncDtos.PeerReconcileResponse(
                store.storeName(),
                medsAdded,
                custAdded,
                custMerged,
                invImported,
                payImported,
                dupSkipped,
                exportWorkspaceSnapshot(null)
        );
    }

    private void recordReceipt(UUID tenantId, String key, String opType, String entityId) {
        SyncOutboxReceipt receipt = new SyncOutboxReceipt();
        receipt.setId(UUID.randomUUID());
        receipt.setTenantId(tenantId);
        receipt.setClientMutationId(key);
        receipt.setOperationType(opType);
        receipt.setEntityId(entityId);
        receipt.setResponseJson("{\"entityId\":\"" + entityId + "\"}");
        receipt.setProcessedAt(Instant.now());
        receiptRepository.save(receipt);
    }

    private static @Nullable Long resolveCustomerRef(@Nullable Long rawId, Map<Long, Long> tempMap) {
        if (rawId == null) return null;
        if (rawId < 0 && tempMap.containsKey(rawId)) {
            return tempMap.get(rawId);
        }
        return rawId;
    }

    private static String buildCustomerSyncKey(String tenantSlug, Customer c) {
        String p = normalizePhoneKey(c.getPhone());
        if (!p.isEmpty()) {
            return "CUST_P:" + tenantSlug + ":" + p;
        }
        return "CUST_N:" + tenantSlug + ":" + c.getName().trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizePhoneKey(@Nullable String phone) {
        if (phone == null) return "";
        return phone.replaceAll("[^0-9]", "");
    }

    private static @Nullable Customer findMatchingPeerCustomer(
            SyncDtos.PeerCustomerRecord pc,
            Map<String, Customer> bySyncKey,
            Map<String, Customer> byPhone,
            Map<String, Customer> byName
    ) {
        if (pc.syncKey() != null && bySyncKey.containsKey(pc.syncKey())) {
            return bySyncKey.get(pc.syncKey());
        }
        String p = normalizePhoneKey(pc.phone());
        if (!p.isEmpty() && byPhone.containsKey(p)) {
            return byPhone.get(p);
        }
        return byName.get(pc.name().trim().toLowerCase(Locale.ROOT));
    }

    private static @Nullable Customer resolvePeerCustomer(
            @Nullable String syncKey,
            @Nullable String phone,
            @Nullable String name,
            Map<String, Customer> bySyncKey,
            Map<String, Customer> byPhone,
            Map<String, Customer> byName
    ) {
        if (syncKey != null && bySyncKey.containsKey(syncKey)) {
            return bySyncKey.get(syncKey);
        }
        String p = normalizePhoneKey(phone);
        if (!p.isEmpty() && byPhone.containsKey(p)) {
            return byPhone.get(p);
        }
        if (name != null && !name.isBlank()) {
            return byName.get(name.trim().toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private static <E extends Enum<E>> E safeEnum(Class<E> enumType, @Nullable String raw, E fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private @Nullable JsonNode safeParseTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            return null;
        }
    }
}
