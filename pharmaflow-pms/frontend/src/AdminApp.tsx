import React, { useCallback, useEffect, useState } from 'react';
import { Loader2, LogOut, ShieldCheck } from 'lucide-react';
import { PlatformAdminView } from './components/PlatformAdminView';
import { PlatformEndpointPopover } from './components/PlatformEndpointPopover';
import { PlatformLoginView } from './components/PlatformLoginView';
import { StoreLogo } from './components/StoreLogo';
import { ApiError, apiClient } from './platform/apiClient';
import { STORAGE_KEYS, storageAdapter } from './platform/storage';
import { useTenantRealtimeSync } from './hooks/useTenantRealtimeSync';
import { pharmaApi } from './services/pharmaApi';
import { emitRealtimeTopics } from './services/realtimeSync';
import type { HealthResponse, LoginResponse, UserAccountDto } from './types';

export const AdminApp: React.FC = () => {
  const [token, setToken] = useState<string | null>(() =>
    storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN)
  );
  const [user, setUser] = useState<UserAccountDto | null>(() => {
    const saved = storageAdapter.getJson<UserAccountDto>(STORAGE_KEYS.AUTH_USER);
    return saved?.role === 'SUPER_ADMIN' ? saved : null;
  });
  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [reconnecting, setReconnecting] = useState(false);
  const [booting, setBooting] = useState<boolean>(() =>
    Boolean(storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN))
  );

  const handleLogout = useCallback(() => {
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_TOKEN);
    storageAdapter.removeItem(STORAGE_KEYS.AUTH_USER);
    storageAdapter.removeItem(STORAGE_KEYS.STORE_SETTINGS);
    storageAdapter.removeSessionItem(STORAGE_KEYS.TERMINAL_CODE);
    storageAdapter.removeSessionItem(STORAGE_KEYS.TERMINAL_ID);
    setToken(null);
    setUser(null);
    setHealth(null);
    setBooting(false);
    setReconnecting(false);
  }, []);

  useEffect(() => {
    apiClient.setUnauthorizedHandler(() => {
      handleLogout();
    });
    return () => apiClient.setUnauthorizedHandler(undefined);
  }, [handleLogout]);

  const verifySession = useCallback(async () => {
    const activeToken = storageAdapter.getItem(STORAGE_KEYS.AUTH_TOKEN);
    if (!activeToken) {
      setBooting(false);
      return false;
    }
    try {
      const [hlth, refreshed] = await Promise.all([
        pharmaApi.health(),
        pharmaApi.refreshSession(),
      ]);
      if (refreshed.user.role !== 'SUPER_ADMIN') {
        handleLogout();
        return false;
      }
      storageAdapter.setItem(STORAGE_KEYS.AUTH_TOKEN, refreshed.token);
      storageAdapter.setJson(STORAGE_KEYS.AUTH_USER, refreshed.user);
      setToken(refreshed.token);
      setUser(refreshed.user);
      setHealth(hlth);
      setReconnecting(false);
      setBooting(false);
      return true;
    } catch (err) {
      if (err instanceof ApiError && (err.status === 401 || err.status === 403)) {
        handleLogout();
      } else {
        setReconnecting(true);
        setBooting(false);
      }
      return false;
    }
  }, [handleLogout]);

  useEffect(() => {
    if (token) {
      void verifySession();
    } else {
      setBooting(false);
    }
  }, [token, verifySession]);

  useTenantRealtimeSync({
    enabled: Boolean(token && user?.role === 'SUPER_ADMIN' && !booting),
    onConnectionChange: useCallback((connected: boolean) => {
      setReconnecting(!connected);
    }, []),
    onUnauthorized: handleLogout,
  });

  const handleLoggedIn = (res: LoginResponse) => {
    if (res.user.role !== 'SUPER_ADMIN') {
      handleLogout();
      return;
    }
    storageAdapter.setItem(STORAGE_KEYS.AUTH_TOKEN, res.token);
    storageAdapter.setJson(STORAGE_KEYS.AUTH_USER, res.user);
    storageAdapter.setJson(STORAGE_KEYS.STORE_SETTINGS, res.storeSettings);
    storageAdapter.setSessionItem(STORAGE_KEYS.TERMINAL_CODE, res.terminalCode);
    setToken(res.token);
    setUser(res.user);
    setBooting(false);
  };

  if (!token || !user || user.role !== 'SUPER_ADMIN') {
    return <PlatformLoginView onLoggedIn={handleLoggedIn} />;
  }

  if (booting) {
    return (
      <div className="min-h-screen bg-[#020617] text-slate-100 flex items-center justify-center p-4">
        <div className="bg-[#0F172A] border border-slate-800 rounded-xl p-6 max-w-sm w-full text-center space-y-3">
          <Loader2 className="w-6 h-6 animate-spin text-emerald-400 mx-auto" />
          <div className="text-sm font-semibold">Connecting to NepalPharma Control Plane...</div>
          <button
            type="button"
            onClick={handleLogout}
            className="text-xs text-slate-400 hover:text-white underline cursor-pointer"
          >
            Return to 2FA Sign In
          </button>
        </div>
      </div>
    );
  }

  const dbOnline = health?.database === 'UP';

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A] flex flex-col">
      <header className="sticky top-0 z-30 bg-[#0F172A] text-white border-b border-slate-800">
        <div className="max-w-[1920px] mx-auto px-3 sm:px-5 h-14 flex items-center justify-between gap-2">
          <div className="flex items-center gap-2.5 min-w-0">
            <StoreLogo logoUrl="/logo.svg" storeName="NepalPharma Control" size={28} />
            <div className="min-w-0">
              <div className="text-sm font-bold tracking-tight text-white truncate">
                NepalPharma Control
              </div>
              <div className="text-[10px] text-emerald-300 flex items-center gap-1.5">
                <span
                  className={`w-2 h-2 rounded-full ${
                    reconnecting ? 'bg-amber-400' : dbOnline ? 'bg-emerald-400' : 'bg-red-400'
                  }`}
                />
                <span>{reconnecting ? 'Reconnecting' : dbOnline ? 'Central API Ready' : 'API Connected'}</span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <PlatformEndpointPopover
              variant="dark"
              onEndpointChanged={() => {
                void verifySession().then(() => {
                  emitRealtimeTopics(['PLATFORM', 'RECONNECTED'], 'ADMIN_ENDPOINT_CHANGED');
                });
              }}
            />

            <div className="hidden sm:flex items-center gap-1.5 px-2.5 py-1 rounded bg-slate-800 border border-slate-700 text-[11px] text-slate-200">
              <ShieldCheck className="w-3.5 h-3.5 text-emerald-400" />
              <span className="font-mono-num">@{user.username}</span>
            </div>

            <button
              type="button"
              onClick={handleLogout}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-slate-700 bg-slate-800 hover:bg-slate-700 text-xs font-medium text-slate-100 cursor-pointer"
            >
              <LogOut className="w-3.5 h-3.5 text-red-400" />
              <span className="hidden sm:inline">Sign Out</span>
            </button>
          </div>
        </div>
      </header>

      <main className="flex-1 pb-6">
        <PlatformAdminView />
      </main>
    </div>
  );
};

export default AdminApp;
