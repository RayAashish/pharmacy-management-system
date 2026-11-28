package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.event.TenantDataChangedEvent;
import com.raysi.pharmaflow.common.event.TenantRegisteredEvent;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.model.Tenant;
import com.raysi.pharmaflow.tenant.repository.TenantRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Per-tenant debounced Virtual Thread backup coordinator.
 * Ensures newly onboarded pharmacies get an immediate baseline encrypted snapshot and
 * continuously replicates local/cloud snapshots ~3s after critical POS/inventory/Khata commits
 * without adding latency to checkout transactions.
 */
@Service
public class TenantAutoBackupCoordinator {

    private static final Logger log = LoggerFactory.getLogger(TenantAutoBackupCoordinator.class);
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC);

    private static final Set<AuditLogEvent.AuditActionType> AUTO_SNAPSHOT_AUDIT_ACTIONS = EnumSet.of(
            AuditLogEvent.AuditActionType.BILL_FINALIZED,
            AuditLogEvent.AuditActionType.BILL_VOIDED,
            AuditLogEvent.AuditActionType.PURCHASE_ADDED,
            AuditLogEvent.AuditActionType.STOCK_ADJUSTED,
            AuditLogEvent.AuditActionType.SALES_RETURN,
            AuditLogEvent.AuditActionType.SUPPLIER_RETURN,
            AuditLogEvent.AuditActionType.CUSTOMER_CREDIT_REPAYMENT,
            AuditLogEvent.AuditActionType.SETTINGS_UPDATED,
            AuditLogEvent.AuditActionType.TERMINAL_UPDATED,
            AuditLogEvent.AuditActionType.STAFF_CREATED,
            AuditLogEvent.AuditActionType.STAFF_UPDATED,
            AuditLogEvent.AuditActionType.AI_INVOICE_COMMITTED
    );

    private final BackupService backupService;
    private final TenantRepository tenantRepository;
    private final long debounceMs;
    private final long maxWaitMs;
    private final int maxLocalSnapshots;

    private final ScheduledExecutorService timerExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pharmaflow-auto-backup-timer");
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentHashMap<UUID, TenantSchedulerState> states = new ConcurrentHashMap<>();
    private volatile boolean shuttingDown = false;

    public TenantAutoBackupCoordinator(
            BackupService backupService,
            TenantRepository tenantRepository,
            @Value("${pharmaflow.backup.auto-debounce-ms:3000}") long debounceMs,
            @Value("${pharmaflow.backup.auto-max-wait-ms:15000}") long maxWaitMs,
            @Value("${pharmaflow.backup.max-local-snapshots:15}") int maxLocalSnapshots
    ) {
        this.backupService = backupService;
        this.tenantRepository = tenantRepository;
        this.debounceMs = Math.max(50, debounceMs);
        this.maxWaitMs = Math.max(this.debounceMs, maxWaitMs);
        this.maxLocalSnapshots = Math.max(3, maxLocalSnapshots);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTenantRegistered(TenantRegisteredEvent event) {
        if (shuttingDown || TenantContext.PLATFORM_TENANT_ID.equals(event.tenantId())) {
            return;
        }
        Thread.startVirtualThread(() -> runSnapshotSafe(
                event.tenantId(),
                event.tenantSlug(),
                "AUTO_INIT",
                "Initial baseline encrypted snapshot on workspace registration",
                event.tenantSlug() + "_init_" + FILE_TS.format(Instant.now()) + ".pfbackup.enc"
        ));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTenantDataChanged(TenantDataChangedEvent event) {
        scheduleAutoSnapshot(event.tenantId(), event.reason());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuditEvent(AuditLogEvent event) {
        if (AUTO_SNAPSHOT_AUDIT_ACTIONS.contains(event.actionType())) {
            scheduleAutoSnapshot(event.tenantId(), event.actionType().name());
        }
    }

    public void scheduleAutoSnapshot(UUID tenantId, String reason) {
        if (shuttingDown || TenantContext.PLATFORM_TENANT_ID.equals(tenantId)) {
            return;
        }
        TenantSchedulerState state = states.computeIfAbsent(tenantId, ignored -> new TenantSchedulerState());
        synchronized (state) {
            long now = System.currentTimeMillis();
            state.latestReason = reason;
            if (state.inFlight) {
                state.rerunAfterFinish = true;
                return;
            }
            if (state.firstQueuedAtMs == 0L) {
                state.firstQueuedAtMs = now;
            }
            long deadlineMs = state.firstQueuedAtMs + maxWaitMs;
            long targetDelayMs = Math.max(20L, Math.min(debounceMs, deadlineMs - now));

            if (state.scheduledTask != null) {
                state.scheduledTask.cancel(false);
            }
            state.scheduledTask = timerExecutor.schedule(
                    () -> dispatchVirtualBackup(tenantId, state),
                    targetDelayMs,
                    TimeUnit.MILLISECONDS
            );
        }
    }

    private void dispatchVirtualBackup(UUID tenantId, TenantSchedulerState state) {
        if (shuttingDown) {
            return;
        }
        String reasonSnapshot;
        synchronized (state) {
            if (state.inFlight || shuttingDown) {
                state.rerunAfterFinish = true;
                return;
            }
            state.inFlight = true;
            state.firstQueuedAtMs = 0L;
            state.scheduledTask = null;
            reasonSnapshot = state.latestReason;
        }

        Thread.startVirtualThread(() -> {
            try {
                Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
                if (tenant != null && !TenantContext.PLATFORM_TENANT_SLUG.equals(tenant.getTenantSlug())) {
                    String note = "Real-time auto-snapshot (" + reasonSnapshot + ")";
                    String filename = tenant.getTenantSlug() + "_auto_"
                            + FILE_TS.format(Instant.now()) + "_" + (System.nanoTime() % 10_000) + ".pfbackup.enc";
                    runSnapshotSafe(tenantId, tenant.getTenantSlug(), "AUTO_SYNC", note, filename);
                    TenantContext.runWithTenant(tenantId, tenant.getTenantSlug(), () -> {
                        backupService.pruneAutoSnapshots(tenantId, maxLocalSnapshots);
                        return null;
                    });
                }
            } finally {
                boolean shouldReschedule;
                synchronized (state) {
                    state.inFlight = false;
                    shouldReschedule = state.rerunAfterFinish && !shuttingDown;
                    state.rerunAfterFinish = false;
                }
                if (shouldReschedule) {
                    scheduleAutoSnapshot(tenantId, "TRAILING_UPDATE");
                }
            }
        });
    }

    private void runSnapshotSafe(
            UUID tenantId,
            String tenantSlug,
            String triggeredBy,
            String notes,
            String filename
    ) {
        try {
            TenantContext.runWithTenant(tenantId, tenantSlug, () -> {
                backupService.triggerBackupForTenant(tenantId, tenantSlug, triggeredBy, notes, filename, false);
                return null;
            });
        } catch (Exception ex) {
            log.warn("Background auto-backup skipped/failed for tenant {}: {}", tenantSlug, ex.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        shuttingDown = true;
        timerExecutor.shutdownNow();
    }

    private static final class TenantSchedulerState {
        boolean inFlight = false;
        boolean rerunAfterFinish = false;
        long firstQueuedAtMs = 0L;
        String latestReason = "MUTATION";
        ScheduledFuture<?> scheduledTask = null;
    }
}
