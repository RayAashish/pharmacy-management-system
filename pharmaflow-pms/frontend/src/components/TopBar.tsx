import React from 'react';
import {
  Activity,
  Banknote,
  Building2,
  ClipboardList,
  Lock,
  LogOut,
  Monitor,
  Package,
  Receipt,
  Settings,
  Server,
  ShieldCheck,
  TrendingUp,
  Truck,
  Users,
} from 'lucide-react';
import { StoreLogo } from './StoreLogo';
import { DesktopRuntimeStatus } from '../platform/tauriBridge';
import {
  ActiveShiftStatusDto,
  BackupOverviewDto,
  HealthResponse,
  StoreSettingsDto,
  TerminalDto,
  UserAccountDto,
} from '../types';

export type AppView =
  | 'pos'
  | 'purchases'
  | 'inventory'
  | 'sales'
  | 'customers'
  | 'insights'
  | 'settings'
  | 'platform';

interface TopBarProps {
  activeView: AppView;
  onSelectView: (view: AppView) => void;
  user: UserAccountDto;
  terminalCode: string;
  terminals: TerminalDto[];
  onSwitchTerminal: (terminal: TerminalDto) => void;
  storeSettings: StoreSettingsDto;
  health: HealthResponse | null;
  backupOverview: BackupOverviewDto | null;
  shiftStatus: ActiveShiftStatusDto | null;
  onOpenShiftModal: () => void;
  desktopStatus?: DesktopRuntimeStatus | null;
  serverReconnecting?: boolean;
  realtimeConnected?: boolean;
  pendingOutboxCount?: number;
  onSyncNow?: () => void;
  onOpenDesktopSettings?: () => void;
  onOpenProfileSecurity?: () => void;
  onLogout: () => void;
}

export const TopBar: React.FC<TopBarProps> = ({
  activeView,
  onSelectView,
  user,
  terminalCode,
  terminals,
  onSwitchTerminal,
  storeSettings,
  health,
  backupOverview,
  shiftStatus,
  onOpenShiftModal,
  desktopStatus,
  serverReconnecting = false,
  realtimeConnected = false,
  pendingOutboxCount = 0,
  onSyncNow,
  onOpenDesktopSettings,
  onOpenProfileSecurity,
  onLogout,
}) => {
  const isSuperAdmin = user.role === 'SUPER_ADMIN';
  const currency = storeSettings.currencySymbol || '$';

  const navItems: Array<{
    id: AppView;
    label: string;
    compactLabel: string;
    icon: React.ReactNode;
    adminOnly?: boolean;
    superAdminOnly?: boolean;
  }> = [
    { id: 'platform', label: 'Platform SaaS', compactLabel: 'Platform', icon: <Building2 className="w-3.5 h-3.5" />, superAdminOnly: true },
    { id: 'pos', label: 'POS Billing', compactLabel: 'POS', icon: <Receipt className="w-3.5 h-3.5" /> },
    { id: 'purchases', label: 'Purchases & Debit', compactLabel: 'Purchases', icon: <Truck className="w-3.5 h-3.5" /> },
    { id: 'inventory', label: 'Inventory', compactLabel: 'Inventory', icon: <Package className="w-3.5 h-3.5" /> },
    { id: 'sales', label: 'Sales & Returns', compactLabel: 'Sales', icon: <ClipboardList className="w-3.5 h-3.5" /> },
    { id: 'customers', label: 'Customers & Khata', compactLabel: 'Customers', icon: <Users className="w-3.5 h-3.5" /> },
    { id: 'insights', label: 'Insights & Finance', compactLabel: 'Insights', icon: <TrendingUp className="w-3.5 h-3.5" />, adminOnly: true },
    { id: 'settings', label: 'Store & Backups', compactLabel: 'Settings', icon: <Settings className="w-3.5 h-3.5" />, adminOnly: true },
  ];

  const visibleNavItems = navItems.filter((item) => {
    if (isSuperAdmin) return Boolean(item.superAdminOnly);
    if (item.superAdminOnly) return false;
    return !item.adminOnly || user.role === 'ADMIN';
  });

  const dbUp = health?.database === 'UP';
  const backupHealthy = backupOverview?.latestBackup?.status === 'COMPLETED';
  const healthDotColor = !dbUp
    ? 'bg-[#B91C1C]'
    : isSuperAdmin || backupHealthy
      ? 'bg-[#047857]'
      : 'bg-[#B45309]';
  const healthLabel = !dbUp
    ? 'DB Offline'
    : isSuperAdmin
      ? 'Platform DB Online'
      : backupHealthy
        ? 'DB & Backup OK'
        : 'DB Online · Snapshot Pending';

  const activeTerminals = terminals.filter((t) => t.active);
  const openShift = shiftStatus?.hasOpenShift ? shiftStatus.activeShift : null;

  return (
    <header className="sticky top-0 z-30 bg-white border-b border-[#E2E8F0]">
      <div className="max-w-[1920px] mx-auto px-3 sm:px-4 h-12 flex items-center justify-between gap-2">
        {/* Left: Brand + Store Name */}
        <div className="flex items-center gap-2 min-w-0 shrink-0">
          <StoreLogo
            logoUrl={isSuperAdmin ? '/logo.svg' : storeSettings.logoUrl}
            storeName={storeSettings.storeName}
            size={24}
          />
          <div className="leading-tight min-w-0">
            <div className="text-xs xl:text-sm font-semibold text-[#0F172A] truncate max-w-[92px] xl:max-w-[140px]">
              {isSuperAdmin ? 'PharmaFlow SaaS Console' : storeSettings.storeName}
            </div>
            <div className="hidden 2xl:block text-[10px] text-[#64748B] tracking-wide uppercase">
              {isSuperAdmin
                ? 'MULTI-TENANT PLATFORM CONTROL'
                : `@${storeSettings.tenantSlug} · FY ${storeSettings.fiscalYearCode} · ${storeSettings.receiptPaperSize}`}
            </div>
          </div>
        </div>

        {/* Center: Primary Navigation */}
        <nav className="hidden md:flex flex-1 min-w-0 items-center gap-0.5 overflow-x-auto no-scrollbar px-0.5">
          {visibleNavItems.map((item) => {
            const active = activeView === item.id;
            return (
              <button
                key={item.id}
                type="button"
                title={item.label}
                onClick={() => onSelectView(item.id)}
                className={`inline-flex items-center gap-1 px-1.5 xl:px-2 py-1 rounded-md text-[11px] xl:text-xs font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                  active
                    ? 'bg-[#F0FDFA] text-[#0F766E] border border-[#99F6E4]'
                    : 'text-[#475569] hover:text-[#0F172A] hover:bg-[#F8FAFC] border border-transparent'
                }`}
              >
                {item.icon}
                <span className="hidden 2xl:inline">{item.label}</span>
                <span className="2xl:hidden">{item.compactLabel}</span>
              </button>
            );
          })}
        </nav>

        {/* Right: Health, Shift, Terminal, User */}
        <div className="flex items-center gap-1 shrink-0">
          {pendingOutboxCount > 0 && (
            <button
              type="button"
              onClick={onSyncNow}
              title="Offline records waiting to sync automatically when server responds — click to sync now"
              className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#FCD34D] bg-[#FEF3C7] text-[#92400E] text-[10.5px] font-semibold whitespace-nowrap cursor-pointer"
            >
              <span className="w-1.5 h-1.5 rounded-full bg-[#D97706] animate-ping" />
              <span>Outbox {pendingOutboxCount}</span>
            </button>
          )}
          {serverReconnecting && (
            <div className="inline-flex items-center gap-1 px-1.5 py-1 rounded border border-[#FDE68A] bg-[#FFFBEB] text-[#B45309] text-[10.5px] font-medium whitespace-nowrap animate-pulse">
              <Activity className="w-3 h-3" />
              <span>Reconnecting...</span>
            </div>
          )}

          {/* Live Health Dot */}
          <div
            title={`${healthLabel}${realtimeConnected ? ' · Real-Time Sync Active' : ''}`}
            className="hidden 2xl:inline-flex items-center gap-1.5 px-2 py-1 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[11px] text-[#475569] whitespace-nowrap"
          >
            <span className={`w-2 h-2 rounded-full ${healthDotColor}`} />
            <Activity className="w-3 h-3 text-[#64748B]" />
            <span>{healthLabel}</span>
            {realtimeConnected && <span className="text-[#047857] font-semibold">· Live</span>}
          </div>

          {/* Protected Native Desktop Host / LAN Client Switcher Pill */}
          {desktopStatus && onOpenDesktopSettings && (
            <button
              type="button"
              onClick={onOpenDesktopSettings}
              title={`Protected Host/LAN Controls · ${desktopStatus.message}`}
              className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium text-[#334155] whitespace-nowrap cursor-pointer"
            >
              <Server className="w-3 h-3 text-[#0F766E]" />
              <span className="hidden lg:inline font-mono-num">
                {desktopStatus.mode === 'STANDALONE'
                  ? `Host :${desktopStatus.backendPort ?? 18080}`
                  : 'LAN Client'}
              </span>
              <Lock className="w-2.5 h-2.5 text-[#64748B]" />
            </button>
          )}

          {/* Shift / Z-Report Trigger */}
          {!isSuperAdmin && (
            <button
              type="button"
              onClick={onOpenShiftModal}
              title="Open/Close Counter Cash Shift & Z-Report"
              className={`inline-flex items-center gap-1.5 px-2 py-1 rounded border text-[11px] font-medium cursor-pointer ${
                openShift
                  ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                  : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
              }`}
            >
              <Banknote className="w-3.5 h-3.5" />
              <span className="hidden sm:inline font-mono-num">
                {openShift ? `Drawer ${currency}${openShift.expectedCash.toFixed(0)}` : 'Open Shift'}
              </span>
            </button>
          )}

          {/* Active Terminal Selector + Live Sync Pulse */}
          {isSuperAdmin ? (
            <div className="inline-flex items-center gap-1.5 px-2 py-1 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-xs font-medium text-[#0F766E]">
              <Monitor className="w-3.5 h-3.5" />
              <span>Platform-Console</span>
              <span
                title={realtimeConnected ? 'Real-Time Multi-Counter Sync Active' : 'Real-Time Sync Reconnecting'}
                className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded border text-[10px] font-medium whitespace-nowrap ${
                  realtimeConnected
                    ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                    : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                }`}
              >
                <span
                  className={`w-1.5 h-1.5 rounded-full ${
                    realtimeConnected ? 'bg-[#10B981] animate-pulse' : 'bg-[#F59E0B] animate-pulse'
                  }`}
                />
                <span className="hidden xl:inline">{realtimeConnected ? 'Live Sync' : 'Syncing'}</span>
              </span>
            </div>
          ) : (
            <div className="inline-flex items-center gap-1.5">
              <div className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#E2E8F0] bg-white text-xs">
                <Monitor className="w-3.5 h-3.5 text-[#0F766E]" />
                <select
                  aria-label="Active Terminal"
                  value={terminalCode}
                  onChange={(e) => {
                    const chosen = activeTerminals.find((t) => t.code === e.target.value);
                    if (chosen) onSwitchTerminal(chosen);
                  }}
                  className="bg-transparent text-xs font-medium text-[#0F172A] focus:outline-none cursor-pointer max-w-[92px] xl:max-w-[125px]"
                >
                  {activeTerminals.map((t) => (
                    <option key={t.id} value={t.code}>
                      {t.displayName || t.name}
                    </option>
                  ))}
                  {!activeTerminals.some((t) => t.code === terminalCode) && (
                    <option value={terminalCode}>{terminalCode}</option>
                  )}
                </select>
              </div>
              <span
                title={realtimeConnected ? 'Real-Time Multi-Counter Sync Active' : 'Real-Time Sync Reconnecting'}
                className={`inline-flex items-center gap-1 px-1.5 py-1 rounded border text-[10px] font-medium whitespace-nowrap ${
                  realtimeConnected
                    ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                    : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                }`}
              >
                <span
                  className={`w-1.5 h-1.5 rounded-full ${
                    realtimeConnected ? 'bg-[#10B981] animate-pulse' : 'bg-[#F59E0B] animate-pulse'
                  }`}
                />
                <span className="hidden xl:inline">{realtimeConnected ? 'Live Sync' : 'Syncing'}</span>
              </span>
            </div>
          )}

          {/* User Badge + My Profile Security + Logout */}
          <div className="flex items-center gap-1.5 pl-1 border-l border-[#E2E8F0]">
            <button
              type="button"
              onClick={onOpenProfileSecurity}
              title="My Profile &amp; Credential Security"
              className="hidden sm:flex flex-col items-end leading-none px-1.5 py-0.5 rounded hover:bg-[#F8FAFC] transition-colors cursor-pointer"
            >
              <span className="text-xs font-medium text-[#0F172A] max-w-[110px] truncate">
                {user.username}
              </span>
              <span className="inline-flex items-center gap-0.5 text-[10px] font-medium text-[#0F766E]">
                <ShieldCheck className="w-2.5 h-2.5" />
                {user.role}
              </span>
            </button>
            <button
              type="button"
              onClick={onLogout}
              title="Switch User / Logout"
              className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#E2E8F0] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#475569] hover:text-[#0F172A] cursor-pointer"
            >
              <LogOut className="w-3.5 h-3.5" />
              <span className="hidden lg:inline">Switch</span>
            </button>
          </div>
        </div>
      </div>

      {/* Mobile / Small-Tablet Sub-Nav */}
      <nav className="flex md:hidden items-center gap-1 px-3 py-1.5 border-t border-[#E2E8F0] bg-[#F8FAFC] overflow-x-auto">
        {visibleNavItems.map((item) => {
          const active = activeView === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelectView(item.id)}
              className={`inline-flex items-center gap-1 px-2.5 py-1 rounded text-xs font-medium whitespace-nowrap cursor-pointer ${
                active
                  ? 'bg-[#0F766E] text-white'
                  : 'bg-white text-[#475569] border border-[#E2E8F0]'
              }`}
            >
              {item.icon}
              <span>{item.label}</span>
            </button>
          );
        })}
      </nav>
    </header>
  );
};
