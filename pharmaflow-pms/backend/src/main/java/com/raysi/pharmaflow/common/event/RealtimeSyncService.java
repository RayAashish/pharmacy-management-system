package com.raysi.pharmaflow.common.event;

import com.raysi.pharmaflow.common.security.TenantContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
public class RealtimeSyncService {

    private static final Logger log = LoggerFactory.getLogger(RealtimeSyncService.class);
    private static final long EMITTER_TIMEOUT_MS = 5 * 60 * 1000L;

    public record SyncPayload(
            UUID tenantId,
            List<String> topics,
            String reason,
            Instant timestamp
    ) {}

    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByTenant =
            new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pharmaflow-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });

    public RealtimeSyncService() {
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
                    .data(new SyncPayload(tenantId, List.of("CONNECTED"), "SSE_CONNECTED", Instant.now()), MediaType.APPLICATION_JSON));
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
        if (r.contains("BILL") || r.contains("HOLD")) {
            topics.addAll(List.of("POS", "SALES", "INVENTORY", "SHIFTS", "CUSTOMERS"));
        }
        if (r.contains("STOCK") || r.contains("PURCHASE") || r.contains("CATALOG") || r.contains("QUARANTINE")) {
            topics.addAll(List.of("INVENTORY", "POS", "PURCHASES"));
        }
        if (r.contains("RETURN")) {
            topics.addAll(List.of("SALES", "INVENTORY", "POS", "PURCHASES", "SHIFTS", "CUSTOMERS"));
        }
        if (r.contains("CUSTOMER") || r.contains("KHATA") || r.contains("REPAYMENT")) {
            topics.addAll(List.of("CUSTOMERS", "POS", "SHIFTS"));
        }
        if (r.contains("SHIFT")) {
            topics.addAll(List.of("SHIFTS", "POS", "SALES"));
        }
        if (r.contains("TERMINAL")) {
            topics.addAll(List.of("TERMINALS", "SETTINGS"));
        }
        if (r.contains("SETTINGS") || r.contains("LOGO") || r.contains("STAFF")) {
            topics.add("SETTINGS");
        }
        if (topics.isEmpty()) {
            topics.addAll(List.of("POS", "INVENTORY", "SALES", "CUSTOMERS", "SETTINGS"));
        }
        dispatch(event.tenantId(), List.copyOf(topics), r);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuditEvent(AuditLogEvent event) {
        if (event.tenantId() == null) {
            return;
        }
        List<String> topics = switch (event.actionType()) {
            case BILL_FINALIZED, BILL_VOIDED -> List.of("POS", "SALES", "INVENTORY", "SHIFTS", "CUSTOMERS", "PLATFORM");
            case PURCHASE_ADDED, AI_INVOICE_COMMITTED -> List.of("PURCHASES", "INVENTORY", "POS");
            case STOCK_ADJUSTED, QUARANTINE_LOGGED -> List.of("INVENTORY", "POS", "PURCHASES");
            case SALES_RETURN -> List.of("SALES", "INVENTORY", "POS", "CUSTOMERS", "SHIFTS");
            case SUPPLIER_RETURN -> List.of("PURCHASES", "INVENTORY", "POS");
            case CUSTOMER_CREDIT_REPAYMENT -> List.of("CUSTOMERS", "POS", "SHIFTS");
            case SHIFT_OPENED, SHIFT_CLOSED -> List.of("SHIFTS", "POS", "SALES");
            case TERMINAL_UPDATED -> List.of("TERMINALS", "SETTINGS", "PLATFORM");
            case SETTINGS_UPDATED, STAFF_CREATED, STAFF_UPDATED, STAFF_PASSWORD_RESET_BY_ADMIN,
                 PASSWORD_CHANGED, ADMIN_CREDENTIAL_RECOVERY -> List.of("SETTINGS", "PLATFORM");
            case BACKUP_CREATED, BACKUP_RESTORED -> List.of("BACKUPS", "SETTINGS", "POS", "INVENTORY", "PLATFORM");
            case TENANT_SUSPENDED, TENANT_ACTIVATED, TIER_CHANGED, QUOTA_UPDATED,
                 PLATFORM_OTP_DISPATCHED -> List.of("PLATFORM");
        };

        if (!TenantContext.PLATFORM_TENANT_ID.equals(event.tenantId())) {
            List<String> tenantTopics = topics.stream().filter(t -> !"PLATFORM".equals(t)).toList();
            if (!tenantTopics.isEmpty()) {
                dispatch(event.tenantId(), tenantTopics, event.actionType().name());
            }
        }
        if (topics.contains("PLATFORM")) {
            dispatch(TenantContext.PLATFORM_TENANT_ID, List.of("PLATFORM"), event.actionType().name());
        }
    }

    @EventListener
    public void onBackupCompleted(BackupCompletedEvent event) {
        dispatch(event.tenantId(), List.of("BACKUPS", "SETTINGS"), "BACKUP_" + event.status());
        dispatch(TenantContext.PLATFORM_TENANT_ID, List.of("PLATFORM"), "TENANT_BACKUP_" + event.status());
    }

    public void dispatch(UUID tenantId, List<String> topics, String reason) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByTenant.get(tenantId);
        if (list == null || list.isEmpty()) {
            return;
        }
        SyncPayload payload = new SyncPayload(tenantId, topics, reason, Instant.now());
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

    private void sendHeartbeats() {
        emittersByTenant.forEach((tenantId, list) -> {
            if (list.isEmpty()) {
                return;
            }
            List<SseEmitter> dead = new ArrayList<>();
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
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
