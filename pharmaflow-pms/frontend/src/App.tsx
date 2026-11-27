import React, { useCallback, useEffect, useState } from 'react';
import { LoginView } from './components/LoginView';
import { AppView, TopBar } from './components/TopBar';
import { PosBillingView } from './components/PosBillingView';
import { PurchaseEntryView } from './components/PurchaseEntryView';
import { InventoryView } from './components/InventoryView';
import { SalesComplianceView } from './components/SalesComplianceView';
import { CustomersView } from './components/CustomersView';
import { AdminSettingsView } from './components/AdminSettingsView';
import { PlatformAdminView } from './components/PlatformAdminView';
import { ShiftZReportModal } from './components/ShiftZReportModal';
import { STORAGE_KEYS, storageAdapter } from './platform/storage';
import { pharmaApi } from './services/pharmaApi';
import {
  ActiveShiftStatusDto,
  BackupOverviewDto,
  HealthResponse,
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
    setActiveView('pos');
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
    if (!token) return;
    try {
      const currentUser = await pharmaApi.me();
      setUser(currentUser);
      storageAdapter.setJson(STORAGE_KEYS.AUTH_USER, currentUser);

      if (currentUser.role === 'SUPER_ADMIN') {
        const hlth = await pharmaApi.health().catch(() => null);
        if (hlth) setHealth(hlth);
        setActiveView('platform');
        return;
      }

      const [settings, terms, hlth, bks, activeShift] = await Promise.all([
        pharmaApi.getSettings(),
        pharmaApi.listTerminals(),
        pharmaApi.health().catch(() => null),
        pharmaApi.getBackups().catch(() => null),
        pharmaApi.getActiveShiftStatus().catch(() => null),
      ]);
      setStoreSettings(settings);
      storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, settings);
      setTerminals(terms);
      if (hlth) setHealth(hlth);
      if (bks) setBackupOverview(bks);
      if (activeShift) setShiftStatus(activeShift);

      // Ensure per-window sessionStorage captures matching terminalId
      const matched = terms.find((t) => t.code === terminalCode) ?? terms.find((t) => t.active);
      if (matched) {
        storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, matched.code);
        storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_ID, String(matched.id));
        if (matched.code !== terminalCode) {
          setTerminalCode(matched.code);
        }
      }
    } catch {
      handleLogout();
    }
  }, [token, terminalCode, handleLogout]);

  useEffect(() => {
    void refreshSystemContext();
  }, [refreshSystemContext]);

  // Periodic health & terminal heartbeat (every 25s)
  useEffect(() => {
    if (!token) return;
    const timer = window.setInterval(() => {
      void pharmaApi.health().then(setHealth).catch(() => null);
      if (user?.role !== 'SUPER_ADMIN') {
        void pharmaApi.heartbeat(terminalCode).catch(() => null);
      }
    }, 25000);
    return () => window.clearInterval(timer);
  }, [token, terminalCode, user?.role]);

  const handleLoggedIn = (res: LoginResponse) => {
    storageAdapter.setItem(STORAGE_KEYS.AUTH_TOKEN, res.token);
    storageAdapter.setJson(STORAGE_KEYS.AUTH_USER, res.user);
    storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, res.terminalCode);
    storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, res.storeSettings);

    setToken(res.token);
    setUser(res.user);
    setTerminalCode(res.terminalCode);
    setStoreSettings(res.storeSettings);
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
    return <LoginView onLoggedIn={handleLoggedIn} />;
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
        onLogout={handleLogout}
      />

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
          <PurchaseEntryView storeSettings={storeSettings} userRole={user.role} />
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
        {activeView === 'settings' && user.role === 'ADMIN' && (
          <AdminSettingsView
            storeSettings={storeSettings}
            onSettingsUpdated={handleSettingsUpdated}
            onTerminalsUpdated={setTerminals}
          />
        )}
      </main>

      {showShiftModal && (
        <ShiftZReportModal
          onClose={() => setShowShiftModal(false)}
          onShiftChanged={() => void refreshShiftStatus()}
        />
      )}
    </div>
  );
};

export default App;
