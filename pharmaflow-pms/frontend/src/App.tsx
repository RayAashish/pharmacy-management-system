import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Loader2, Server, ShieldAlert } from 'lucide-react';
import { LoginView } from './components/LoginView';
import { AppView, TopBar } from './components/TopBar';
import { PosBillingView } from './components/PosBillingView';
import { PurchaseEntryView } from './components/PurchaseEntryView';
import { InventoryView } from './components/InventoryView';
import { SalesComplianceView } from './components/SalesComplianceView';
import { CustomersView } from './components/CustomersView';
import { InsightsView } from './components/InsightsView';
import { AdminSettingsView } from './components/AdminSettingsView';
import { PlatformAdminView } from './components/PlatformAdminView';
import { ShiftZReportModal } from './components/ShiftZReportModal';
import { DesktopConnectionModal } from './components/DesktopConnectionModal';
import { ProfileSecurityModal } from './components/ProfileSecurityModal';
import { StoreLogo } from './components/StoreLogo';
import { ApiError, apiClient } from './platform/apiClient';
import { platformRuntime } from './platform/runtime';
import { STORAGE_KEYS, storageAdapter } from './platform/storage';
import { subscribeOutboxCount } from './platform/offlineOutbox';
import {
  DesktopRuntimeStatus,
  fetchDesktopRuntimeStatus,
  isTauriRuntime,
  listenNativeEvent,
} from './platform/tauriBridge';
import { pharmaApi } from './services/pharmaApi';
import { drainOfflineOutbox, reconcileHostPeers } from './services/offlineSyncEngine';
import {
  emitRealtimeTopics,
  subscribeRealtime,
} from './services/realtimeSync';
import { useTenantRealtimeSync } from './hooks/useTenantRealtimeSync';
import { AppToastMessage, subscribeAppToast } from './utils/openExternalUrl';
import {
  ActiveShiftStatusDto,
  BackupOverviewDto,
  HealthResponse,
  InsightsExpiryRiskBatch,
  LoginResponse,
  StoreSettingsDto,
  TerminalDto,
  UserAccountDto,
} from './types';

export const App: React.FC = () => {
  const [token, setToken] = useState<string | null>(() =>
    storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)
  );
  const [user, setUser] = useState<UserAccountDto | null>(() =>
    storageAdapter.getJson<UserAccountDto>(STORAGE_KEYS.AUTH_USER)
  );
  const [terminalCode, setTerminalCode] = useState<string>(
    () =>
      storageAdapter.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ??
      storageAdapter.getItem(STORAGE_KEYS.TERMINAL_CODE) ??
      'Counter-1'
  );
  const [storeSettings, setStoreSettings] = useState<StoreSettingsDto | null>(() =>
    storageAdapter.getJson<StoreSettingsDto>(STORAGE_KEYS.STORE_SETTINGS)
  );

  const [activeView, setActiveView] = useState<AppView>(() => {
    const savedUser = storageAdapter.getJson<UserAccountDto>(STORAGE_KEYS.AUTH_USER);
    return savedUser?.role === 'SUPER_ADMIN' ? 'platform' : 'pos';
  });
  const [terminals, setTerminals] = useState<TerminalDto[]>([]);
  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [backupOverview, setBackupOverview] = useState<BackupOverviewDto | null>(null);
  const [shiftStatus, setShiftStatus] = useState<ActiveShiftStatusDto | null>(null);
  const [showShiftModal, setShowShiftModal] = useState(false);
  const [pendingRefillCustomerId, setPendingRefillCustomerId] = useState<number | null>(null);
  const [pendingPrnBatch, setPendingPrnBatch] = useState<InsightsExpiryRiskBatch | null>(null);
  const [desktopStatus, setDesktopStatus] = useState<DesktopRuntimeStatus | null>(null);
  const [showDesktopModal, setShowDesktopModal] = useState(false);
  const [showProfileModal, setShowProfileModal] = useState(false);
  const [trayFeedback, setTrayFeedback] = useState<string | null>(null);
  const [toastBanner, setToastBanner] = useState<AppToastMessage | null>(null);
  const [pendingOutboxCount, setPendingOutboxCount] = useState(0);

  // Server connection & auto-recovery gates so restarted desktop/web apps wait cleanly
  // until backend + session refresh succeed instead of showing transient network errors.
  const [serverBooting, setServerBooting] = useState<boolean>(() => Boolean(storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)));
  const [serverReconnecting, setServerReconnecting] = useState(false);
  const [realtimeConnected, setRealtimeConnected] = useState(false);
  const bootAttemptsRef = useRef(0);
  const wasDisconnectedRef = useRef(false);
  const pendingOutboxCountRef = useRef(0);
  pendingOutboxCountRef.current = pendingOutboxCount;

  const handleLogout = useCallback(() => {
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_TOKEN);
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_USER);
    storageAdapter.removeItem(STORAGE_KEYS.STORE_SETTINGS);
    storageAdapter.removeSessionItem(STORAGE_KEYS.TERMINAL_CODE);
    storageAdapter.removeSessionItem(STORAGE_KEYS.TERMINAL_ID);
    setToken(null);
    setUser(null);
    setStoreSettings(null);
    setShiftStatus(null);
    setBackupOverview(null);
    setTerminals([]);
    setHealth(null);
    setRealtimeConnected(false);
    setServerBooting(false);
    setServerReconnecting(false);
    setActiveView('pos');
  }, []);

  useEffect(() => {
    apiClient.setUnauthorizedHandler(() => {
      handleLogout();
    });
    return () => apiClient.setUnauthorizedHandler(undefined);
  }, [handleLogout]);

  useEffect(() => {
    let timer: number | null = null;
    const unsubToast = subscribeAppToast((toast) => {
      setToastBanner(toast);
      if (timer !== null) window.clearTimeout(timer);
      timer = window.setTimeout(() => setToastBanner(null), 5000);
    });
    const unsubCount = subscribeOutboxCount((count) => {
      setPendingOutboxCount(count);
    });
    return () => {
      if (timer !== null) window.clearTimeout(timer);
      unsubToast();
      unsubCount();
    };
  }, []);

  const applyLoginSession = useCallback((res: LoginResponse) => {
    storageAdapter.setItem(STORAGE_KEYS.AUTH_TOKEN, res.token);
    storageAdapter.setJson(STORAGE_KEYS.AUTH_USER, res.user);
    storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, res.terminalCode);
    storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, res.storeSettings);
    setToken(res.token);
    setUser(res.user);
    setTerminalCode(res.terminalCode);
    setStoreSettings(res.storeSettings);
  }, []);

  const refreshShiftStatus = useCallback(async () => {
    if (!token) return;
    try {
      const s = await pharmaApi.getActiveShiftStatus();
      setShiftStatus(s);
    } catch {
      // ignore on super admin
    }
  }, [token]);

  const refreshSystemContext = useCallback(async () => {
    const activeToken = storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN);
    if (!activeToken) return false;
    try {
      const hlth = await pharmaApi.health();
      setHealth(hlth);

      const refreshed = await pharmaApi.refreshSession();
      applyLoginSession(refreshed);

      if (refreshed.user.role === 'SUPER_ADMIN') {
        setActiveView((prev) => (prev === 'platform' ? prev : 'platform'));
        return true;
      }

      const [settings, terms, bks, activeShift] = await Promise.all([
        pharmaApi.getSettings(),
        pharmaApi.listTerminals(),
        pharmaApi.getBackups().catch(() => null),
        pharmaApi.getActiveShiftStatus().catch(() => null),
      ]);
      setStoreSettings(settings);
      storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, settings);
      setTerminals(terms);
      if (bks) setBackupOverview(bks);
      if (activeShift) setShiftStatus(activeShift);

      const currentTerm =
        storageAdapter.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ?? refreshed.terminalCode;
      const matched = terms.find((t) => t.code === currentTerm) ?? terms.find((t) => t.active);
      if (matched) {
        storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, matched.code);
        storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_ID, String(matched.id));
        if (matched.code !== currentTerm) {
          setTerminalCode(matched.code);
        }
      }
      return true;
    } catch (err) {
      if (err instanceof ApiError && (err.status === 401 || err.status === 403)) {
        handleLogout();
        return false;
      }
      return false;
    }
  }, [applyLoginSession, handleLogout]);

  const runDeferredReconcileAndOutboxDrain = useCallback(async () => {
    const activeToken = storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN);
    if (!activeToken) return;
    await drainOfflineOutbox({ includeAllTargets: true });

    const pendingPeerUrl = storageAdapter.getItem(STORAGE_KEYS.PENDING_PEER_SYNC_URL);
    if (pendingPeerUrl) {
      storageAdapter.removeItem(STORAGE_KEYS.PENDING_PEER_SYNC_URL);
      const currentBase = platformRuntime.networkResolver.resolveBaseUrl().replace(/\/+$/, '');
      if (pendingPeerUrl.replace(/\/+$/, '') !== currentBase) {
        await reconcileHostPeers({
          sourceBaseUrl: pendingPeerUrl,
          targetBaseUrl: currentBase,
          sourceLabel: pendingPeerUrl,
          bidirectional: true,
        }).catch(() => null);
      }
    }
  }, []);

  // Startup / Boot Readiness Gate: waits cleanly until local/LAN server is reachable & session refreshed
  useEffect(() => {
    if (!token) {
      setServerBooting(false);
      return;
    }
    if (!serverBooting) return;

    let cancelled = false;
    let timer: number | null = null;

    const tryBoot = async () => {
      if (cancelled) return;
      bootAttemptsRef.current += 1;
      const ok = await refreshSystemContext();
      if (cancelled) return;
      if (ok) {
        wasDisconnectedRef.current = false;
        setServerReconnecting(false);
        setServerBooting(false);
        await runDeferredReconcileAndOutboxDrain();
        emitRealtimeTopics(
          [
            'RECONNECTED',
            'POS',
            'INVENTORY',
            'PURCHASES',
            'SALES',
            'CUSTOMERS',
            'SETTINGS',
            'BACKUPS',
            'SHIFTS',
            'TERMINALS',
            'PLATFORM',
          ],
          'APP_STARTUP_READY'
        );
      } else if (storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)) {
        const delay = bootAttemptsRef.current < 15 ? 400 : 1200;
        timer = window.setTimeout(() => {
          void tryBoot();
        }, delay);
      }
    };

    void tryBoot();

    return () => {
      cancelled = true;
      if (timer !== null) window.clearTimeout(timer);
    };
  }, [token, serverBooting, desktopStatus?.serverUrl, desktopStatus?.state, refreshSystemContext, runDeferredReconcileAndOutboxDrain]);

  // macOS Desktop runtime status + native tray event wiring
  useEffect(() => {
    if (!isTauriRuntime()) return;

    let active = true;
    const syncDesktopStatus = (next: DesktopRuntimeStatus) => {
      if (!active) return;
      setDesktopStatus(next);
      if (next.serverUrl) {
        const prevUrl = storageAdapter.getItem(STORAGE_KEYS.API_BASE_URL);
        storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, next.serverUrl);
        if (prevUrl && prevUrl !== next.serverUrl && storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)) {
          setServerBooting(true);
        }
      }
      if (next.state === 'READY' && storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)) {
        void refreshSystemContext().then(async (ok) => {
          if (ok && active) {
            setServerBooting(false);
            setServerReconnecting(false);
            await runDeferredReconcileAndOutboxDrain();
            emitRealtimeTopics(
              ['RECONNECTED', 'POS', 'INVENTORY', 'PURCHASES', 'SALES', 'CUSTOMERS', 'SETTINGS', 'BACKUPS', 'SHIFTS', 'TERMINALS'],
              'DESKTOP_READY'
            );
          }
        });
      }
    };

    void fetchDesktopRuntimeStatus().then((st) => {
      if (st) syncDesktopStatus(st);
    });

    const unlisteners: Array<() => void> = [];
    void listenNativeEvent<DesktopRuntimeStatus>('pharmaflow://runtime-status', syncDesktopStatus).then((fn) =>
      unlisteners.push(fn)
    );
    void listenNativeEvent('pharmaflow://navigate-pos', () => {
      if (token && user?.role !== 'SUPER_ADMIN') {
        setActiveView('pos');
      }
    }).then((fn) => unlisteners.push(fn));
    void listenNativeEvent('pharmaflow://trigger-backup', () => {
      if (token && user?.role === 'ADMIN') {
        setTrayFeedback('Encrypting snapshot & triggering Multi-Cloud backup...');
        void pharmaApi
          .triggerBackup('macOS Tray Menu Quick Backup')
          .then((bk) => {
            setTrayFeedback(`Backup ${bk.filename} (${bk.encryptionAlgorithm}) saved.`);
            window.setTimeout(() => setTrayFeedback(null), 5000);
            void refreshSystemContext();
          })
          .catch(() => {
            setTrayFeedback('Backup trigger failed. Check Store & Backups.');
            window.setTimeout(() => setTrayFeedback(null), 5000);
          });
      }
    }).then((fn) => unlisteners.push(fn));

    return () => {
      active = false;
      unlisteners.forEach((fn) => fn());
    };
  }, [token, user?.role, refreshSystemContext]);

  // Real-time SSE stream + auto-reconnect when backend restarts mid-session
  useTenantRealtimeSync({
    enabled: Boolean(token && !serverBooting),
    onConnectionChange: useCallback(
      (connected: boolean) => {
        setRealtimeConnected(connected);
        if (connected && (wasDisconnectedRef.current || pendingOutboxCountRef.current > 0)) {
          wasDisconnectedRef.current = false;
          setServerReconnecting(false);
          void runDeferredReconcileAndOutboxDrain().then(() => refreshSystemContext());
        }
      },
      [refreshSystemContext, runDeferredReconcileAndOutboxDrain]
    ),
    onUnauthorized: handleLogout,
  });

  useEffect(() => {
    if (!token || serverBooting) return;

    const unsubscribeApp = subscribeRealtime(
      ['SETTINGS', 'TERMINALS', 'BACKUPS', 'SHIFTS', 'RECONNECTED'],
      () => {
        void (async () => {
          if (!storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)) return;
          if (user?.role === 'SUPER_ADMIN') {
            const hlth = await pharmaApi.health().catch(() => null);
            if (hlth) setHealth(hlth);
            return;
          }
          const [settings, terms, bks, activeShift] = await Promise.all([
            pharmaApi.getSettings().catch(() => null),
            pharmaApi.listTerminals().catch(() => null),
            pharmaApi.getBackups().catch(() => null),
            pharmaApi.getActiveShiftStatus().catch(() => null),
          ]);
          if (settings) {
            setStoreSettings(settings);
            storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, settings);
          }
          if (terms) setTerminals(terms);
          if (bks) setBackupOverview(bks);
          if (activeShift) setShiftStatus(activeShift);
        })();
      }
    );

    return () => {
      unsubscribeApp();
    };
  }, [token, serverBooting, user?.role, handleLogout, refreshSystemContext]);

  // Periodic health & terminal heartbeat + focus auto-recovery
  useEffect(() => {
    if (!token || serverBooting) return;

    let timer: number | null = null;
    let cancelled = false;

    const checkConnectivity = async () => {
      if (cancelled) return;
      try {
        const hlth = await pharmaApi.health();
        setHealth(hlth);
        const hadPendingOutbox = pendingOutboxCountRef.current > 0;
        if (wasDisconnectedRef.current || hadPendingOutbox) {
          wasDisconnectedRef.current = false;
          setServerReconnecting(false);
          await runDeferredReconcileAndOutboxDrain();
          const recovered = await refreshSystemContext();
          if (recovered) {
            emitRealtimeTopics(
              [
                'RECONNECTED',
                'POS',
                'INVENTORY',
                'PURCHASES',
                'SALES',
                'CUSTOMERS',
                'SETTINGS',
                'BACKUPS',
                'SHIFTS',
                'TERMINALS',
                'PLATFORM',
              ],
              'HEALTH_RECOVERED'
            );
          }
        } else if (user?.role !== 'SUPER_ADMIN') {
          void pharmaApi.heartbeat(terminalCode).catch(() => null);
        }
      } catch {
        wasDisconnectedRef.current = true;
        setServerReconnecting(true);
        setHealth((prev) =>
          prev ? { ...prev, status: 'DOWN', database: 'DOWN' } : null
        );
      } finally {
        if (!cancelled) {
          const nextDelay = wasDisconnectedRef.current || pendingOutboxCountRef.current > 0 ? 2000 : 15000;
          timer = window.setTimeout(() => {
            void checkConnectivity();
          }, nextDelay);
        }
      }
    };

    timer = window.setTimeout(() => {
      void checkConnectivity();
    }, pendingOutboxCountRef.current > 0 ? 2000 : 15000);

    const handleResume = () => {
      if (document.visibilityState === 'visible') {
        void checkConnectivity();
      }
    };
    const handleOnline = () => {
      void checkConnectivity();
    };
    window.addEventListener('online', handleOnline);
    window.addEventListener('focus', handleResume);
    document.addEventListener('visibilitychange', handleResume);

    return () => {
      cancelled = true;
      if (timer !== null) window.clearTimeout(timer);
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('focus', handleResume);
      document.removeEventListener('visibilitychange', handleResume);
    };
  }, [token, serverBooting, terminalCode, user?.role, refreshSystemContext, runDeferredReconcileAndOutboxDrain]);

  const handleLoggedIn = (res: LoginResponse) => {
    applyLoginSession(res);
    setServerBooting(false);
    setServerReconnecting(false);
    setActiveView(res.user.role === 'SUPER_ADMIN' ? 'platform' : 'pos');
  };

  const handleSwitchTerminal = (terminal: TerminalDto) => {
    setTerminalCode(terminal.code);
    storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, terminal.code);
    storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_ID, String(terminal.id));
    void pharmaApi.heartbeat(terminal.code).catch(() => null);
    void refreshShiftStatus();
  };

  const handleSettingsUpdated = (updated: StoreSettingsDto) => {
    setStoreSettings(updated);
    storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, updated);
  };

  if (!token || !user || !storeSettings) {
    return (
      <LoginView
        onLoggedIn={handleLoggedIn}
        desktopStatus={desktopStatus}
        onDesktopStatusChanged={(next) => {
          setDesktopStatus(next);
          if (next.serverUrl) {
            storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, next.serverUrl);
          }
        }}
      />
    );
  }

  if (token && serverBooting) {
    return (
      <div className="min-h-screen bg-[#F8FAFC] flex items-center justify-center p-4">
        <div className="bg-white border border-[#E2E8F0] rounded-xl shadow-sm p-6 w-full max-w-md text-center space-y-4">
          <div className="flex justify-center">
            <StoreLogo
              logoUrl={storeSettings?.logoUrl ?? '/logo.svg'}
              storeName={storeSettings?.storeName ?? 'PharmaFlow'}
              size={44}
            />
          </div>
          <div>
            <h1 className="text-base font-semibold text-[#0F172A]">
              {storeSettings?.storeName ?? 'PharmaFlow'}
            </h1>
            <p className="text-xs text-[#64748B] mt-1">
              Restoring active session (@{user?.username ?? 'operator'}) · Starting local services...
            </p>
          </div>
          <div className="px-3 py-2.5 rounded-lg bg-[#F0FDFA] border border-[#99F6E4] text-[#0F766E] text-xs font-medium flex items-center justify-center gap-2">
            <Loader2 className="w-4 h-4 animate-spin shrink-0" />
            <span>{desktopStatus?.message ?? 'Connecting to PharmaFlow API server...'}</span>
          </div>
          {desktopStatus?.state === 'ERROR' && (
            <div className="px-3 py-2 rounded-lg bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] text-xs flex items-center gap-2 text-left">
              <ShieldAlert className="w-4 h-4 shrink-0" />
              <span>{desktopStatus.message}</span>
            </div>
          )}
          <div className="flex items-center justify-center gap-2 pt-1">
            {desktopStatus && (
              <button
                type="button"
                onClick={() => setShowDesktopModal(true)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
              >
                <Server className="w-3.5 h-3.5 text-[#0F766E]" />
                <span>Server / Mode</span>
              </button>
            )}
            <button
              type="button"
              onClick={handleLogout}
              className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#475569] cursor-pointer"
            >
              Switch User / Logout
            </button>
          </div>
        </div>

        {showDesktopModal && desktopStatus && (
          <DesktopConnectionModal
            status={desktopStatus}
            isAuthenticated
            currentUsername={user?.username}
            tenantSlug={user?.tenantSlug}
            onStatusChanged={(next) => {
              setDesktopStatus(next);
              if (next.serverUrl) {
                storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, next.serverUrl);
              }
            }}
            onClose={() => setShowDesktopModal(false)}
          />
        )}
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A] flex flex-col">
      <TopBar
        activeView={activeView}
        onSelectView={setActiveView}
        user={user}
        terminalCode={terminalCode}
        terminals={terminals}
        onSwitchTerminal={handleSwitchTerminal}
        storeSettings={storeSettings}
        health={health}
        backupOverview={backupOverview}
        shiftStatus={shiftStatus}
        onOpenShiftModal={() => setShowShiftModal(true)}
        desktopStatus={desktopStatus}
        serverReconnecting={serverReconnecting}
        realtimeConnected={realtimeConnected}
        pendingOutboxCount={pendingOutboxCount}
        onSyncNow={() => {
          void runDeferredReconcileAndOutboxDrain().then(() => refreshSystemContext());
        }}
        onOpenDesktopSettings={() => setShowDesktopModal(true)}
        onOpenProfileSecurity={() => setShowProfileModal(true)}
        onLogout={handleLogout}
      />

      {desktopStatus && desktopStatus.state !== 'READY' && (
        <div
          className={`border-b text-xs font-medium px-4 py-1.5 flex items-center justify-center gap-2 ${
            desktopStatus.state === 'ERROR'
              ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
              : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
          }`}
        >
          <span>{desktopStatus.message}</span>
          <button
            type="button"
            onClick={() => setShowDesktopModal(true)}
            className="underline font-semibold cursor-pointer"
          >
            Configure
          </button>
        </div>
      )}

      {toastBanner && (
        <div
          className={`fixed bottom-4 right-4 z-50 max-w-md px-3.5 py-2.5 rounded-lg border shadow-md text-xs font-medium flex items-center gap-2 ${
            toastBanner.kind === 'error'
              ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
              : toastBanner.kind === 'warning'
                ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                : toastBanner.kind === 'success'
                  ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                  : 'bg-[#F0FDFA] border-[#99F6E4] text-[#0F766E]'
          }`}
        >
          <span>{toastBanner.text}</span>
          <button
            type="button"
            onClick={() => setToastBanner(null)}
            className="ml-1 text-[11px] font-bold opacity-75 hover:opacity-100 cursor-pointer"
          >
            ×
          </button>
        </div>
      )}

      {trayFeedback && (
        <div className="bg-[#ECFDF5] border-b border-[#A7F3D0] text-[#047857] text-xs font-medium px-4 py-1.5 text-center">
          {trayFeedback}
        </div>
      )}

      <main className="flex-1">
        {activeView === 'platform' && user.role === 'SUPER_ADMIN' && <PlatformAdminView />}
        {user.role !== 'SUPER_ADMIN' && activeView === 'pos' && (
          <PosBillingView
            storeSettings={storeSettings}
            pendingRefillCustomerId={pendingRefillCustomerId}
            onClearPendingRefill={() => setPendingRefillCustomerId(null)}
            onSaleCompleted={() => void refreshShiftStatus()}
          />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'purchases' && (
          <PurchaseEntryView
            storeSettings={storeSettings}
            userRole={user.role}
            pendingPrnBatch={pendingPrnBatch}
            onClearPendingPrnBatch={() => setPendingPrnBatch(null)}
          />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'inventory' && (
          <InventoryView storeSettings={storeSettings} userRole={user.role} />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'sales' && (
          <SalesComplianceView
            storeSettings={storeSettings}
            userRole={user.role}
            onReturnCompleted={() => void refreshShiftStatus()}
          />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'customers' && (
          <CustomersView
            storeSettings={storeSettings}
            onTriggerPosRefill={(custId) => {
              setPendingRefillCustomerId(custId);
              setActiveView('pos');
            }}
          />
        )}
        {activeView === 'insights' && user.role === 'ADMIN' && (
          <InsightsView
            storeSettings={storeSettings}
            onJumpToSupplierReturn={(batch) => {
              setPendingPrnBatch(batch);
              setActiveView('purchases');
            }}
            onJumpToCustomersRefills={() => setActiveView('customers')}
          />
        )}
        {activeView === 'settings' && user.role === 'ADMIN' && (
          <AdminSettingsView
            storeSettings={storeSettings}
            onSettingsUpdated={handleSettingsUpdated}
            onTerminalsUpdated={setTerminals}
            desktopStatus={desktopStatus}
            onOpenDesktopSettings={() => setShowDesktopModal(true)}
          />
        )}
      </main>

      {showShiftModal && (
        <ShiftZReportModal
          onClose={() => setShowShiftModal(false)}
          onShiftChanged={() => void refreshShiftStatus()}
        />
      )}

      {showDesktopModal && desktopStatus && (
        <DesktopConnectionModal
          status={desktopStatus}
          isAuthenticated
          currentUsername={user.username}
          tenantSlug={user.tenantSlug}
          onStatusChanged={(next) => {
            setDesktopStatus(next);
            if (next.serverUrl) {
              storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, next.serverUrl);
            }
          }}
          onClose={() => setShowDesktopModal(false)}
        />
      )}

      {showProfileModal && (
        <ProfileSecurityModal
          user={user}
          onSessionUpdated={handleLoggedIn}
          onClose={() => setShowProfileModal(false)}
        />
      )}
    </div>
  );
};

export default App;
