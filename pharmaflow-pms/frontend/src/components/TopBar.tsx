import React from 'react';
import {
  Activity,
  Building2,
  ClipboardList,
  LogOut,
  Monitor,
  Package,
  Receipt,
  Settings,
  ShieldCheck,
  Truck,
} from 'lucide-react';
import { BrandLogo } from './BrandLogo';
import { BackupOverviewDto, HealthResponse, StoreSettingsDto, TerminalDto, UserAccountDto } from '../types';

export type AppView = 'pos' | 'purchases' | 'inventory' | 'sales' | 'settings' | 'platform';

interface TopBarProps {
  activeView: AppView;
  onSelectView: (view: AppView) => void;
  user: UserAccountDto;
  terminalCode: string;
  terminals: TerminalDto[];
  onSwitchTerminal: (code: string) => void;
  storeSettings: StoreSettingsDto;
  health: HealthResponse | null;
  backupOverview: BackupOverviewDto | null;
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
  onLogout,
}) => {
  const isSuperAdmin = user.role === 'SUPER_ADMIN';

  const navItems: Array<{
    id: AppView;
    label: string;
    icon: React.ReactNode;
    adminOnly?: boolean;
    superAdminOnly?: boolean;
  }> = [
    { id: 'platform', label: 'Platform SaaS', icon: <Building2 className="w-4 h-4" />, superAdminOnly: true },
    { id: 'pos', label: 'POS Billing', icon: <Receipt className="w-4 h-4" /> },
    { id: 'purchases', label: 'Purchase Entry', icon: <Truck className="w-4 h-4" /> },
    { id: 'inventory', label: 'Inventory & Expiry', icon: <Package className="w-4 h-4" /> },
    { id: 'sales', label: 'Sales & Compliance', icon: <ClipboardList className="w-4 h-4" /> },
    { id: 'settings', label: 'Store & Backups', icon: <Settings className="w-4 h-4" />, adminOnly: true },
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

  return (
    <header className="sticky top-0 z-30 bg-white border-b border-[#E2E8F0]">
      <div className="max-w-[1920px] mx-auto px-3 sm:px-4 h-12 flex items-center justify-between gap-2">
        {/* Left: Brand + Store Name */}
        <div className="flex items-center gap-2.5 min-w-0 shrink-0">
          {storeSettings.logoUrl && storeSettings.logoUrl !== '/logo.svg' ? (
            <img
              src={storeSettings.logoUrl}
              alt={storeSettings.storeName}
              className="w-6 h-6 rounded object-cover border border-[#E2E8F0]"
            />
          ) : (
            <BrandLogo size={22} />
          )}
          <div className="leading-tight min-w-0">
            <div className="text-sm font-semibold text-[#0F172A] truncate max-w-[180px] sm:max-w-[230px]">
              {isSuperAdmin ? 'PharmaFlow SaaS Console' : storeSettings.storeName}
            </div>
            <div className="hidden xl:block text-[10px] text-[#64748B] tracking-wide uppercase">
              {isSuperAdmin
                ? 'MULTI-TENANT PLATFORM CONTROL'
                : `@${storeSettings.tenantSlug} · FY ${storeSettings.fiscalYearCode} · ${storeSettings.receiptPaperSize}`}
            </div>
          </div>
        </div>

        {/* Center: Primary Navigation */}
        <nav className="hidden md:flex items-center gap-1 overflow-x-auto">
          {visibleNavItems.map((item) => {
              const active = activeView === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => onSelectView(item.id)}
                  className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md text-xs font-medium transition-colors whitespace-nowrap cursor-pointer ${
                    active
                      ? 'bg-[#F0FDFA] text-[#0F766E] border border-[#99F6E4]'
                      : 'text-[#475569] hover:text-[#0F172A] hover:bg-[#F8FAFC] border border-transparent'
                  }`}
                >
                  {item.icon}
                  <span>{item.label}</span>
                </button>
              );
            })}
        </nav>

        {/* Right: Health, Shortcuts, Terminal, User */}
        <div className="flex items-center gap-2 shrink-0">
          {/* Quick Keyboard Shortcut Hint */}
          {activeView === 'pos' && (
            <div className="hidden 2xl:flex items-center gap-1.5 px-2 py-1 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[11px] text-[#475569]">
              <kbd className="font-mono-num px-1 bg-white border border-[#E2E8F0] rounded text-[10px]">/</kbd>
              <span>Search</span>
              <span className="text-[#CBD5E1]">·</span>
              <kbd className="font-mono-num px-1 bg-white border border-[#E2E8F0] rounded text-[10px]">F4</kbd>
              <span>Hold</span>
              <span className="text-[#CBD5E1]">·</span>
              <kbd className="font-mono-num px-1 bg-white border border-[#E2E8F0] rounded text-[10px]">F9</kbd>
              <span>Held</span>
              <span className="text-[#CBD5E1]">·</span>
              <kbd className="font-mono-num px-1 bg-white border border-[#E2E8F0] rounded text-[10px]">F12</kbd>
              <span>Print</span>
            </div>
          )}

          {/* Live Health Dot */}
          <div
            title={healthLabel}
            className="hidden sm:inline-flex items-center gap-1.5 px-2 py-1 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[11px] text-[#475569]"
          >
            <span className={`w-2 h-2 rounded-full ${healthDotColor}`} />
            <Activity className="w-3 h-3 text-[#64748B]" />
            <span className="hidden lg:inline">{healthLabel}</span>
          </div>

          {/* Active Terminal Selector */}
          {isSuperAdmin ? (
            <div className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-xs font-medium text-[#0F766E]">
              <Monitor className="w-3.5 h-3.5" />
              <span>Platform-Console</span>
            </div>
          ) : (
            <div className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#E2E8F0] bg-white text-xs">
              <Monitor className="w-3.5 h-3.5 text-[#0F766E]" />
              <select
                aria-label="Active Terminal"
                value={terminalCode}
                onChange={(e) => onSwitchTerminal(e.target.value)}
                className="bg-transparent text-xs font-medium text-[#0F172A] focus:outline-none cursor-pointer"
              >
                {terminals
                  .filter((t) => t.active)
                  .map((t) => (
                    <option key={t.code} value={t.code}>
                      {t.code}
                    </option>
                  ))}
                {!terminals.some((t) => t.code === terminalCode) && (
                  <option value={terminalCode}>{terminalCode}</option>
                )}
              </select>
            </div>
          )}

          {/* User Badge + Logout */}
          <div className="flex items-center gap-1.5 pl-1 border-l border-[#E2E8F0]">
            <div className="hidden sm:flex flex-col items-end leading-none">
              <span className="text-xs font-medium text-[#0F172A] max-w-[130px] truncate">
                {user.username}
              </span>
              <span className="inline-flex items-center gap-0.5 text-[10px] font-medium text-[#0F766E]">
                <ShieldCheck className="w-2.5 h-2.5" />
                {user.role}
              </span>
            </div>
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
