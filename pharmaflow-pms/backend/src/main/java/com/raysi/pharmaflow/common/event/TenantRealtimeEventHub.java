package com.raysi.pharmaflow.common.event;

import com.raysi.pharmaflow.billing.dto.BillingDtos;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.inventory.dto.InventoryDtos;
import jakarta.annotation.PreDestroy;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
public class TenantRealtimeEventHub {

    private static final long EMITTER_TIMEOUT_MS = 5 * 60 * 1000L;

    public record SyncPayload(
            UUID tenantId,
            String eventType,
            List<String> topics,
            String reason,
            Map<String, Object> data,
            Instant timestamp
    ) {}

    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByTenant =
            new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pharmaflow-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });

    public TenantRealtimeEventHub() {
        heartbeatExecutor.scheduleAtFixedRate(this::sendHeartbeats, 25, 25, TimeUnit.SECONDS);
    }

    public SseEmitter subscribe(UUID tenantId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = emittersByTenant.computeIfAbsent(
                tenantId,
                ignored -> new CopyOnWriteArrayList<>()
        );
        list.add(emitter);

        Runnable cleanup = () -> removeEmitter(tenantId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            emitter.complete();
            cleanup.run();
        });
        emitter.onError(ignored -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(
                            new SyncPayload(
                                    tenantId,
                                    "CONNECTED",
                                    List.of("CONNECTED"),
                                    "SSE_CONNECTED",
                                    Map.of("connected", true),
                                    Instant.now()
                            ),
                            MediaType.APPLICATION_JSON
                    ));
        } catch (Exception ex) {
            cleanup.run();
        }
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTenantDataChanged(TenantDataChangedEvent event) {
        if (event.tenantId() == null) {
            return;
        }
        String r = event.reason() != null ? event.reason().toUpperCase(Locale.ROOT) : "MUTATION";
        Set<String> topics = new LinkedHashSet<>();
        String eventType = "TENANT_DATA_UPDATED";
        if (r.contains("BILL") || r.contains("HOLD")) {
            topics.addAll(List.of("POS", "SALES", "INVENTORY", "SHIFTS", "CUSTOMERS"));
            eventType = r.contains("BILL") ? "INVOICE_FINALIZED" : "STOCK_UPDATED";
        }
        if (r.contains("STOCK") || r.contains("QUARANTINE")) {
            topics.addAll(List.of("INVENTORY", "POS", "PURCHASES"));
            eventType = "STOCK_UPDATED";
        }
        if (r.contains("PURCHASE") || r.contains("CATALOG") || r.contains("SUPPLIER")) {
            topics.addAll(List.of("INVENTORY", "POS", "PURCHASES"));
            if ("TENANT_DATA_UPDATED".equals(eventType)) {
                eventType = "PURCHASE_RECEIVED";
            }
        }
        if (r.contains("RETURN")) {
            topics.addAll(List.of("SALES", "INVENTORY", "POS", "PURCHASES", "SHIFTS", "CUSTOMERS"));
            eventType = "SALES_RETURN_CREATED";
        }
        if (r.contains("CUSTOMER") || r.contains("KHATA") || r.contains("REPAYMENT")) {
            topics.addAll(List.of("CUSTOMERS", "POS", "SHIFTS"));
            eventType = "KHATA_UPDATED";
        }
        if (r.contains("SHIFT")) {
            topics.addAll(List.of("SHIFTS", "POS", "SALES"));
            eventType = "SHIFT_UPDATED";
        }
        if (r.contains("TERMINAL")) {
            topics.addAll(List.of("TERMINALS", "SETTINGS"));
            eventType = "TERMINAL_UPDATED";
        }
        if (r.contains("SETTINGS") || r.contains("LOGO") || r.contains("STAFF")) {
            topics.add("SETTINGS");
        }
        if (topics.isEmpty()) {
            topics.addAll(List.of("POS", "INVENTORY", "SALES", "CUSTOMERS", "SETTINGS"));
        }
        dispatch(event.tenantId(), eventType, List.copyOf(topics), r, Map.of("reason", r));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuditEvent(AuditLogEvent event) {
        if (event.tenantId() == null) {
            return;
        }
        List<String> topics = switch (event.actionType()) {
            case BILL_FINALIZED, BILL_VOIDED -> List.of("POS", "SALES", "INVENTORY", "SHIFTS", "CUSTOMERS", "PLATFORM");
            case PURCHASE_ADDED, PURCHASE_UPDATED, SUPPLIER_UPDATED, AI_INVOICE_COMMITTED, SUPPLIER_PAYMENT_RECORDED -> List.of("PURCHASES", "INVENTORY", "POS");
            case STOCK_ADJUSTED, BATCH_UPDATED, MEDICINE_CREATED, MEDICINE_UPDATED, QUARANTINE_LOGGED -> List.of("INVENTORY", "POS", "PURCHASES");
            case SALES_RETURN -> List.of("SALES", "INVENTORY", "POS", "CUSTOMERS", "SHIFTS");
            case SUPPLIER_RETURN -> List.of("PURCHASES", "INVENTORY", "POS");
            case CUSTOMER_CREDIT_REPAYMENT, CUSTOMER_UPDATED, CUSTOMER_SOFT_DELETED,
                 CUSTOMER_RESTORED, REFILL_REMINDER_LOGGED -> List.of("CUSTOMERS", "POS", "SHIFTS");
            case SHIFT_OPENED, SHIFT_CLOSED -> List.of("SHIFTS", "POS", "SALES");
            case TERMINAL_UPDATED -> List.of("TERMINALS", "SETTINGS", "PLATFORM");
            case SETTINGS_UPDATED, STORE_PROFILE_UPDATED, EXCHANGE_RATE_UPDATED, STAFF_CREATED, STAFF_UPDATED,
                 STAFF_PASSWORD_RESET_BY_ADMIN, PASSWORD_CHANGED, ADMIN_CREDENTIAL_RECOVERY -> List.of("SETTINGS", "POS", "PLATFORM");
            case BACKUP_CREATED, BACKUP_RESTORED -> List.of("BACKUPS", "SETTINGS", "POS", "INVENTORY", "PLATFORM");
            case TENANT_SUSPENDED, TENANT_ACTIVATED, TIER_CHANGED, QUOTA_UPDATED,
                 PLATFORM_OTP_DISPATCHED, PLATFORM_2FA_LOGIN -> List.of("PLATFORM");
        };

        String eventType = switch (event.actionType()) {
            case BILL_FINALIZED -> "INVOICE_FINALIZED";
            case BILL_VOIDED, STOCK_ADJUSTED, BATCH_UPDATED, MEDICINE_CREATED, MEDICINE_UPDATED, QUARANTINE_LOGGED, SUPPLIER_RETURN -> "STOCK_UPDATED";
            case PURCHASE_ADDED, PURCHASE_UPDATED, SUPPLIER_UPDATED, AI_INVOICE_COMMITTED, SUPPLIER_PAYMENT_RECORDED -> "PURCHASE_RECEIVED";
            case SALES_RETURN -> "SALES_RETURN_CREATED";
            case CUSTOMER_CREDIT_REPAYMENT, CUSTOMER_UPDATED, CUSTOMER_SOFT_DELETED,
                 CUSTOMER_RESTORED, REFILL_REMINDER_LOGGED -> "KHATA_UPDATED";
            case TERMINAL_UPDATED -> "TERMINAL_UPDATED";
            case SHIFT_OPENED, SHIFT_CLOSED -> "SHIFT_UPDATED";
            case BACKUP_CREATED, BACKUP_RESTORED -> "BACKUP_COMPLETED";
            default -> "TENANT_DATA_UPDATED";
        };

        Map<String, Object> payloadData = buildEventData(event);

        if (!TenantContext.PLATFORM_TENANT_ID.equals(event.tenantId())) {
            List<String> tenantTopics = topics.stream().filter(t -> !"PLATFORM".equals(t)).toList();
            if (!tenantTopics.isEmpty()) {
                dispatch(event.tenantId(), eventType, tenantTopics, event.actionType().name(), payloadData);
            }
        }
        if (topics.contains("PLATFORM")) {
            dispatch(TenantContext.PLATFORM_TENANT_ID, eventType, List.of("PLATFORM"), event.actionType().name(), payloadData);
        }
    }

    @EventListener
    public void onBackupCompleted(BackupCompletedEvent event) {
        Map<String, Object> data = Map.of(
                "filename", event.filename(),
                "cloudStatus", event.status()
        );
        dispatch(event.tenantId(), "BACKUP_COMPLETED", List.of("BACKUPS", "SETTINGS"), "BACKUP_" + event.status(), data);
        dispatch(TenantContext.PLATFORM_TENANT_ID, "BACKUP_COMPLETED", List.of("PLATFORM"), "TENANT_BACKUP_" + event.status(), data);
    }

    public void dispatch(UUID tenantId, List<String> topics, String reason) {
        dispatch(tenantId, "TENANT_DATA_UPDATED", topics, reason, Map.of("reason", reason));
    }

    public void dispatch(
            UUID tenantId,
            String eventType,
            List<String> topics,
            String reason,
            @Nullable Map<String, Object> data
    ) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByTenant.get(tenantId);
        if (list == null || list.isEmpty()) {
            return;
        }
        SyncPayload payload = new SyncPayload(
                tenantId,
                eventType,
                topics,
                reason,
                data != null ? data : Map.of(),
                Instant.now()
        );
        List<SseEmitter> dead = new ArrayList<>();
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("sync").data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                dead.add(emitter);
            }
        }
        if (!dead.isEmpty()) {
            list.removeAll(dead);
        }
    }

    public int activeSubscriberCount(UUID tenantId) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByTenant.get(tenantId);
        return list == null ? 0 : list.size();
    }

    private Map<String, Object> buildEventData(AuditLogEvent event) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entityType", event.entityType());
        data.put("entityId", event.entityId());
        data.put("actor", event.actorUsername());
        data.put("terminalCode", event.terminalCode());

        Object after = event.afterState();
        if (after instanceof BillingDtos.SalesBillDto bill) {
            data.put("invoiceNumber", bill.invoiceNumber());
            data.put("grandTotal", bill.grandTotal());
            List<Long> itemIds = bill.items().stream()
                    .map(BillingDtos.SalesBillItemDto::itemId)
                    .distinct()
                    .toList();
            data.put("affectedItemIds", itemIds);
        } else if (after instanceof InventoryDtos.PurchaseInvoiceDto pi) {
            data.put("invoiceNumber", pi.invoiceNumber());
            List<Long> itemIds = pi.items().stream()
                    .map(InventoryDtos.PurchaseItemDto::itemId)
                    .distinct()
                    .toList();
            data.put("affectedItemIds", itemIds);
        } else if (after instanceof Map<?, ?> map) {
            Object batchId = map.get("batchId");
            Object avail = map.get("baseUnitsAvailable");
            if (batchId != null) {
                data.put("batchId", batchId);
            }
            if (avail != null) {
                data.put("baseUnitsAvailable", avail);
            }
        }
        return data;
    }

    private void sendHeartbeats() {
        Map<String, Object> pingData = Map.of("status", "ok", "timestamp", Instant.now().toString());
        emittersByTenant.forEach((tenantId, list) -> {
            if (list.isEmpty()) {
                return;
            }
            List<SseEmitter> dead = new ArrayList<>();
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("ping")
                            .data(pingData, MediaType.APPLICATION_JSON));
                } catch (Exception ex) {
                    dead.add(emitter);
                }
            }
            if (!dead.isEmpty()) {
                list.removeAll(dead);
            }
        });
    }

    private void removeEmitter(UUID tenantId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByTenant.get(tenantId);
        if (list != null) {
            list.remove(emitter);
        }
    }

    @PreDestroy
    public void shutdown() {
        heartbeatExecutor.shutdownNow();
        emittersByTenant.values().forEach(list -> list.forEach(emitter -> {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }));
        emittersByTenant.clear();
    }
}
