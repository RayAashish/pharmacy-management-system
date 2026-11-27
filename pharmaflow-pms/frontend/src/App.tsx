import React, { useCallback, useEffect, useState } from 'react';
import { LoginView } from './components/LoginView';
import { AppView, TopBar } from './components/TopBar';
import { PosBillingView } from './components/PosBillingView';
import { PurchaseEntryView } from './components/PurchaseEntryView';
import { InventoryView } from './components/InventoryView';
import { SalesComplianceView } from './components/SalesComplianceView';
import { AdminSettingsView } from './components/AdminSettingsView';
import { PlatformAdminView } from './components/PlatformAdminView';
import { STORAGE_KEYS, storageAdapter } from './platform/storage';
import { pharmaApi } from './services/pharmaApi';
import {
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
    () => storageAdapter.getItem(STORAGE_KEYS.TERMINAL_CODE) ?? 'Counter-1'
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

  const handleLogout = useCallback(() => {
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_TOKEN);
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_USER);
    storageAdapter.removeItem(STORAGE_KEYS.STORE_SETTINGS);
    setToken(null);
    setUser(null);
    setStoreSettings(null);
    setActiveView('pos');
  }, []);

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

      const [settings, terms, hlth, bks] = await Promise.all([
        pharmaApi.getSettings(),
        pharmaApi.listTerminals(),
        pharmaApi.health().catch(() => null),
        pharmaApi.getBackups().catch(() => null),
      ]);
      setStoreSettings(settings);
      storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, settings);
      setTerminals(terms);
      if (hlth) setHealth(hlth);
      if (bks) setBackupOverview(bks);
    } catch {
      handleLogout();
    }
  }, [token, handleLogout]);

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
    storageAdapter.setItem(STORAGE_KEYS.TERMINAL_CODE, res.terminalCode);
    storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, res.storeSettings);

    setToken(res.token);
    setUser(res.user);
    setTerminalCode(res.terminalCode);
    setStoreSettings(res.storeSettings);
    setActiveView(res.user.role === 'SUPER_ADMIN' ? 'platform' : 'pos');
  };

  const handleSwitchTerminal = (code: string) => {
    setTerminalCode(code);
    storageAdapter.setItem(STORAGE_KEYS.TERMINAL_CODE, code);
    void pharmaApi.heartbeat(code).catch(() => null);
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
        onLogout={handleLogout}
      />

      <main className="flex-1">
        {activeView === 'platform' && user.role === 'SUPER_ADMIN' && <PlatformAdminView />}
        {user.role !== 'SUPER_ADMIN' && activeView === 'pos' && (
          <PosBillingView storeSettings={storeSettings} />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'purchases' && (
          <PurchaseEntryView storeSettings={storeSettings} userRole={user.role} />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'inventory' && (
          <InventoryView storeSettings={storeSettings} userRole={user.role} />
        )}
        {user.role !== 'SUPER_ADMIN' && activeView === 'sales' && (
          <SalesComplianceView storeSettings={storeSettings} userRole={user.role} />
        )}
        {activeView === 'settings' && user.role === 'ADMIN' && (
          <AdminSettingsView
            storeSettings={storeSettings}
            onSettingsUpdated={handleSettingsUpdated}
            onTerminalsUpdated={setTerminals}
          />
        )}
      </main>
    </div>
  );
};

export default App;
