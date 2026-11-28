import React, { useCallback, useEffect, useState } from 'react';
import {
  Check,
  Cloud,
  Database,
  Download,
  Edit3,
  Lock,
  Monitor,
  Plus,
  RefreshCw,
  RotateCcw,
  Save,
  Server,
  Settings,
  Users,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { DesktopRuntimeStatus } from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import {
  BackupOverviewDto,
  CalendarMode,
  PaperSize,
  StoreSettingsDto,
  TerminalDto,
  TerminalType,
  UserAccountDto,
  UserRole,
} from '../types';
import { formatDualDate } from '../utils/dateCalendar';
import { formatBytes } from '../utils/formatters';

interface AdminSettingsViewProps {
  storeSettings: StoreSettingsDto;
  onSettingsUpdated: (updated: StoreSettingsDto) => void;
  onTerminalsUpdated: (terminals: TerminalDto[]) => void;
  desktopStatus?: DesktopRuntimeStatus | null;
  onOpenDesktopSettings?: () => void;
}

export const AdminSettingsView: React.FC<AdminSettingsViewProps> = ({
  storeSettings,
  onSettingsUpdated,
  onTerminalsUpdated,
  desktopStatus,
  onOpenDesktopSettings,
}) => {
  const [form, setForm] = useState({
    storeName: storeSettings.storeName,
    legalName: storeSettings.legalName,
    tagline: storeSettings.tagline,
    logoUrl: storeSettings.logoUrl,
    licenseNumber: storeSettings.licenseNumber,
    taxRegistrationNo: storeSettings.taxRegistrationNo,
    address: storeSettings.address,
    phone: storeSettings.phone,
    email: storeSettings.email,
    receiptFooter: storeSettings.receiptFooter,
    receiptPaperSize: storeSettings.receiptPaperSize,
    calendarMode: storeSettings.calendarMode,
    fiscalYearCode: storeSettings.fiscalYearCode,
    currencySymbol: storeSettings.currencySymbol,
  });

  const [backups, setBackups] = useState<BackupOverviewDto | null>(null);
  const [terminals, setTerminals] = useState<TerminalDto[]>([]);
  const [users, setUsers] = useState<UserAccountDto[]>([]);
  const [savingSettings, setSavingSettings] = useState(false);
  const [runningBackup, setRunningBackup] = useState(false);
  const [restoringId, setRestoringId] = useState<number | null>(null);
  const [confirmRestoreId, setConfirmRestoreId] = useState<number | null>(null);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  // New & Inline-Edit Terminal state
  const [newTermCode, setNewTermCode] = useState('');
  const [newTermName, setNewTermName] = useState('');
  const [newTermType, setNewTermType] = useState<TerminalType>('HYBRID');
  const [newTermPaper, setNewTermPaper] = useState<PaperSize | ''>('');
  const [editingTermId, setEditingTermId] = useState<number | null>(null);
  const [editTermName, setEditTermName] = useState('');
  const [editTermType, setEditTermType] = useState<TerminalType>('HYBRID');
  const [editTermPaper, setEditTermPaper] = useState<PaperSize | ''>('');

  // New User form
  const [newUsername, setNewUsername] = useState('');
  const [newFullName, setNewFullName] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newPin, setNewPin] = useState('');
  const [newRole, setNewRole] = useState<UserRole>('CASHIER');

  const loadAdminData = useCallback(async () => {
    try {
      const [bk, terms, usr] = await Promise.all([
        pharmaApi.getBackups(),
        pharmaApi.listTerminals(),
        pharmaApi.listUsers(),
      ]);
      setBackups(bk);
      setTerminals(terms);
      setUsers(usr);
      onTerminalsUpdated(terms);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to load admin configuration',
      });
    }
  }, [onTerminalsUpdated]);

  useEffect(() => {
    void loadAdminData();
  }, [loadAdminData]);

  const handleSaveSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingSettings(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.updateSettings(form);
      onSettingsUpdated(updated);
      setFeedback({
        kind: 'success',
        text: `Updated white-label store profile for "${updated.storeName}".`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update store settings',
      });
    } finally {
      setSavingSettings(false);
    }
  };

  const handleTriggerBackup = async () => {
    setRunningBackup(true);
    setFeedback(null);
    try {
      const created = await pharmaApi.triggerBackup('Manual admin snapshot');
      setFeedback({
        kind: 'success',
        text: `Encrypted ${created.encryptionAlgorithm} snapshot ${created.filename} saved (${formatBytes(created.fileSizeBytes)}, SHA-256 verified).`,
      });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Backup snapshot failed',
      });
    } finally {
      setRunningBackup(false);
    }
  };

  const handleRestoreBackup = async (backupId: number) => {
    setRestoringId(backupId);
    setFeedback(null);
    try {
      const res = await pharmaApi.restoreBackup(backupId);
      setConfirmRestoreId(null);
      const updatedSettings = await pharmaApi.getSettings().catch(() => null);
      if (updatedSettings) onSettingsUpdated(updatedSettings);
      await loadAdminData();
      setFeedback({
        kind: 'success',
        text: `Restored ${res.restoredRows} rows across ${res.restoredTables} tables from ${res.filename}.`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Snapshot restore failed',
      });
    } finally {
      setRestoringId(null);
    }
  };

  const handleCreateTerminal = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const created = await pharmaApi.createTerminal({
        code: newTermCode.trim() || null,
        displayName: newTermName.trim(),
        terminalType: newTermType,
        receiptPaperSize: newTermPaper || null,
      });
      setNewTermCode('');
      setNewTermName('');
      setNewTermPaper('');
      setFeedback({
        kind: 'success',
        text: `Added counter "${created.displayName}" (${created.code}).`,
      });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to add counter terminal',
      });
    }
  };

  const handleSaveEditTerminal = async (id: number) => {
    try {
      const updated = await pharmaApi.updateTerminal(id, {
        displayName: editTermName.trim(),
        terminalType: editTermType,
        receiptPaperSize: editTermPaper || null,
      });
      setEditingTermId(null);
      setFeedback({
        kind: 'success',
        text: `Updated counter "${updated.displayName}".`,
      });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update counter terminal',
      });
    }
  };

  const handleSetTerminalStatus = async (id: number, active: boolean) => {
    try {
      await pharmaApi.updateTerminalStatus(id, active);
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update counter status',
      });
    }
  };

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await pharmaApi.createUser({
        username: newUsername.trim(),
        fullName: newFullName.trim(),
        password: newPassword,
        pin: newPin.trim() || null,
        role: newRole,
      });
      setNewUsername('');
      setNewFullName('');
      setNewPassword('');
      setNewPin('');
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to create staff user',
      });
    }
  };

  const handleToggleUser = async (u: UserAccountDto) => {
    try {
      await pharmaApi.updateUser(u.id, {
        fullName: u.fullName,
        role: u.role,
        active: !u.active,
        password: null,
        pin: null,
      });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update user',
      });
    }
  };

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-4">
      {feedback && (
        <div
          className={`px-3 py-2 rounded border text-xs font-medium flex items-center justify-between ${
            feedback.kind === 'error'
              ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
              : 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
          }`}
        >
          <span>{feedback.text}</span>
          <button type="button" onClick={() => setFeedback(null)} className="cursor-pointer">
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {desktopStatus && (
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-4 py-3 flex flex-wrap items-center justify-between gap-3 text-xs">
          <div className="flex items-center gap-3 min-w-0">
            <Server className="w-4 h-4 text-[#0F766E] shrink-0" />
            <div className="min-w-0">
              <div className="font-semibold text-[#0F172A]">
                macOS Desktop Runtime ·{' '}
                {desktopStatus.mode === 'STANDALONE'
                  ? 'Mode A: Standalone Local Server'
                  : 'Mode B: Secondary Counter LAN Client'}
              </div>
              <div className="font-mono-num text-[11px] text-[#64748B] truncate">
                API: {desktopStatus.serverUrl}
                {desktopStatus.localLanUrl ? ` · LAN Clients: ${desktopStatus.localLanUrl}` : ''}
                {' · '}Printer: {desktopStatus.defaultPrinter ?? 'Native Print Sheet (80mm/58mm/A4)'}
              </div>
            </div>
          </div>
          {onOpenDesktopSettings && (
            <button
              type="button"
              onClick={onOpenDesktopSettings}
              className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] font-medium text-[#0F172A] cursor-pointer"
            >
              Configure Server & Printers
            </button>
          )}
        </div>
      )}

      <div className="grid grid-cols-1 xl:grid-cols-12 gap-4 items-start">
        {/* LEFT (7 cols): White-Label Store Profile */}
        <form
          onSubmit={handleSaveSettings}
          className="xl:col-span-7 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden"
        >
          <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Settings className="w-4 h-4 text-[#0F766E]" />
              <h2 className="text-sm font-semibold text-[#0F172A]">
                White-Label Store & Receipt Configuration
              </h2>
            </div>
            <button
              type="submit"
              disabled={savingSettings}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
            >
              <Save className="w-3.5 h-3.5" />
              <span>{savingSettings ? 'Saving...' : 'Save Store Profile'}</span>
            </button>
          </div>

          <div className="p-4 grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Pharmacy Display Name *</label>
              <input
                type="text"
                required
                value={form.storeName}
                onChange={(e) => setForm({ ...form, storeName: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Registered Legal Name *</label>
              <input
                type="text"
                required
                value={form.legalName}
                onChange={(e) => setForm({ ...form, legalName: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Tagline</label>
              <input
                type="text"
                value={form.tagline}
                onChange={(e) => setForm({ ...form, tagline: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Logo URL *</label>
              <input
                type="text"
                required
                value={form.logoUrl}
                onChange={(e) => setForm({ ...form, logoUrl: e.target.value })}
                className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Pharmacy License No. *</label>
              <input
                type="text"
                required
                value={form.licenseNumber}
                onChange={(e) => setForm({ ...form, licenseNumber: e.target.value })}
                className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Tax Registration No. *</label>
              <input
                type="text"
                required
                value={form.taxRegistrationNo}
                onChange={(e) => setForm({ ...form, taxRegistrationNo: e.target.value })}
                className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
            </div>
            <div className="sm:col-span-2">
              <label className="block font-medium text-[#334155] mb-1">Store Address *</label>
              <input
                type="text"
                required
                value={form.address}
                onChange={(e) => setForm({ ...form, address: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Phone *</label>
              <input
                type="text"
                required
                value={form.phone}
                onChange={(e) => setForm({ ...form, phone: e.target.value })}
                className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Email</label>
              <input
                type="email"
                value={form.email}
                onChange={(e) => setForm({ ...form, email: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 sm:col-span-2">
              <div>
                <label className="block font-medium text-[#334155] mb-1">Paper Size</label>
                <select
                  value={form.receiptPaperSize}
                  onChange={(e) =>
                    setForm({ ...form, receiptPaperSize: e.target.value as PaperSize })
                  }
                  className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                >
                  <option value="80MM">80MM Thermal</option>
                  <option value="58MM">58MM Thermal</option>
                  <option value="A4">A4 Invoice</option>
                </select>
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Calendar Mode</label>
                <select
                  value={form.calendarMode}
                  onChange={(e) =>
                    setForm({ ...form, calendarMode: e.target.value as CalendarMode })
                  }
                  className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                >
                  <option value="AD_ONLY">AD Only</option>
                  <option value="BS_AND_AD">Dual BS & AD</option>
                </select>
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Fiscal Year *</label>
                <input
                  type="text"
                  required
                  value={form.fiscalYearCode}
                  onChange={(e) => setForm({ ...form, fiscalYearCode: e.target.value })}
                  className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Currency *</label>
                <input
                  type="text"
                  required
                  maxLength={12}
                  value={form.currencySymbol}
                  onChange={(e) => setForm({ ...form, currencySymbol: e.target.value })}
                  className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
            </div>

            <div className="sm:col-span-2">
              <label className="block font-medium text-[#334155] mb-1">Receipt Footer Notice *</label>
              <textarea
                rows={2}
                required
                value={form.receiptFooter}
                onChange={(e) => setForm({ ...form, receiptFooter: e.target.value })}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
          </div>
        </form>

        {/* RIGHT (5 cols): Multi-Cloud Encrypted Backup Engine & Restore */}
        <div className="xl:col-span-5 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden flex flex-col">
          <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <Database className="w-4 h-4 text-[#0F766E]" />
              <div>
                <h2 className="text-sm font-semibold text-[#0F172A]">Multi-Cloud Encrypted Backups</h2>
                <p className="text-[10px] font-mono-num text-[#64748B]">
                  Cipher: {backups?.encryptionAlgorithm ?? 'AES-256-GCM'} · Scope: @{storeSettings.tenantSlug}
                </p>
              </div>
            </div>

            <button
              type="button"
              disabled={runningBackup}
              onClick={() => void handleTriggerBackup()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-xs font-medium cursor-pointer"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${runningBackup ? 'animate-spin' : ''}`} />
              <span>{runningBackup ? 'Encrypting...' : 'Trigger Backup Now'}</span>
            </button>
          </div>

          {/* Cloud Storage Targets Matrix */}
          {backups?.targets && backups.targets.length > 0 && (
            <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC]/60">
              <div className="text-[10px] font-semibold uppercase tracking-wider text-[#64748B] mb-2 flex items-center gap-1">
                <Cloud className="w-3 h-3 text-[#0F766E]" />
                <span>Storage Targets & Fan-Out Pipeline</span>
              </div>
              <div className="grid grid-cols-2 gap-2">
                {backups.targets.map((target) => {
                  const isActive = target.configured && target.status === 'ACTIVE';
                  return (
                    <div
                      key={target.providerCode}
                      className="px-2.5 py-1.5 rounded border border-[#E2E8F0] bg-white text-[11px] flex items-center justify-between gap-1.5"
                    >
                      <div className="min-w-0">
                        <div className="font-semibold text-[#0F172A] truncate">
                          {target.displayName}
                        </div>
                        <div className="font-mono-num text-[10px] text-[#64748B] truncate">
                          {target.bucket}
                        </div>
                      </div>
                      <span
                        className={`shrink-0 px-1.5 py-0.5 rounded text-[9px] font-semibold border ${
                          isActive
                            ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                            : 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                        }`}
                      >
                        {isActive ? 'ACTIVE' : 'AWAITING KEYS'}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          <div className="divide-y divide-[#E2E8F0] max-h-[380px] overflow-y-auto">
            {!backups || backups.history.length === 0 ? (
              <div className="p-6 text-center text-xs text-[#64748B]">
                No encrypted snapshots created yet. Click <strong>Trigger Backup Now</strong> to export a GZIP + AES-256-GCM tenant snapshot to <code>./backups/{storeSettings.tenantSlug}/</code>.
              </div>
            ) : (
              backups.history.map((bk) => {
                const dt = formatDualDate(bk.createdAt, storeSettings.calendarMode);
                const confirming = confirmRestoreId === bk.id;
                const restoring = restoringId === bk.id;
                const syncBadgeStyle = (st: string) => {
                  if (st === 'UPLOADED' || st === 'COMPLETED') {
                    return 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]';
                  }
                  if (st === 'FAILED') {
                    return 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]';
                  }
                  if (st === 'PENDING' || st === 'UPLOADING') {
                    return 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]';
                  }
                  return 'bg-[#F8FAFC] text-[#64748B] border-[#E2E8F0]';
                };
                return (
                  <div key={bk.id} className="p-3 text-xs space-y-2">
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-mono-num font-semibold text-[#0F172A] truncate max-w-[230px]">
                            {bk.filename}
                          </span>
                          <span
                            className={`text-[10px] font-semibold px-1.5 py-0.5 rounded border ${
                              bk.status === 'COMPLETED'
                                ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                : 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                            }`}
                          >
                            {bk.status}
                          </span>
                          <span className="inline-flex items-center gap-0.5 text-[10px] font-mono-num px-1.5 py-0.5 rounded bg-[#F0FDFA] text-[#0F766E] border border-[#99F6E4]">
                            <Lock className="w-2.5 h-2.5" />
                            {bk.encryptionAlgorithm}
                          </span>
                        </div>
                        <div className="font-mono-num text-[10px] text-[#64748B] truncate mt-0.5">
                          {formatBytes(bk.fileSizeBytes)} · SHA256: {bk.sha256Checksum.slice(0, 12)}... · {dt.primary}
                        </div>
                      </div>
                    </div>

                    {/* Per-provider replication status pills */}
                    <div className="flex flex-wrap items-center gap-1 text-[10px] font-mono-num">
                      <span className={`px-1.5 py-0.5 rounded border ${syncBadgeStyle(bk.localStatus)}`}>
                        Local: {bk.localStatus}
                      </span>
                      <span className={`px-1.5 py-0.5 rounded border ${syncBadgeStyle(bk.r2Status)}`}>
                        R2: {bk.r2Status}
                      </span>
                      <span className={`px-1.5 py-0.5 rounded border ${syncBadgeStyle(bk.b2Status)}`}>
                        B2: {bk.b2Status}
                      </span>
                      <span className={`px-1.5 py-0.5 rounded border ${syncBadgeStyle(bk.s3Status)}`}>
                        S3: {bk.s3Status}
                      </span>
                    </div>

                    {bk.status === 'COMPLETED' && (
                      <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                        <button
                          type="button"
                          onClick={() => void pharmaApi.downloadBackup(bk.id, bk.filename)}
                          className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Download className="w-3 h-3 text-[#0F766E]" />
                          <span>Encrypted .enc</span>
                        </button>
                        <button
                          type="button"
                          onClick={() =>
                            void pharmaApi.downloadDecryptedBackup(
                              bk.id,
                              bk.filename.replace(/\.pfbackup\.enc$/, '.json')
                            )
                          }
                          className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Download className="w-3 h-3 text-[#475569]" />
                          <span>Decrypted .json</span>
                        </button>

                        {confirming ? (
                          <div className="inline-flex items-center gap-1 ml-auto">
                            <button
                              type="button"
                              disabled={restoring}
                              onClick={() => void handleRestoreBackup(bk.id)}
                              className="inline-flex items-center gap-1 px-2 py-1 rounded bg-[#B91C1C] hover:bg-[#991B1B] text-white text-[11px] font-semibold cursor-pointer"
                            >
                              <RotateCcw className={`w-3 h-3 ${restoring ? 'animate-spin' : ''}`} />
                              <span>{restoring ? 'Restoring...' : 'Confirm Restore'}</span>
                            </button>
                            <button
                              type="button"
                              disabled={restoring}
                              onClick={() => setConfirmRestoreId(null)}
                              className="px-2 py-1 rounded border border-[#CBD5E1] bg-white text-[11px] font-medium text-[#475569] cursor-pointer"
                            >
                              Cancel
                            </button>
                          </div>
                        ) : (
                          <button
                            type="button"
                            onClick={() => setConfirmRestoreId(bk.id)}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-amber-300 bg-amber-50 hover:bg-amber-100 text-[#B45309] text-[11px] font-semibold ml-auto cursor-pointer"
                          >
                            <RotateCcw className="w-3 h-3" />
                            <span>Restore</span>
                          </button>
                        )}
                      </div>
                    )}
                  </div>
                );
              })
            )}
          </div>
        </div>
      </div>

      {/* Multi-Counter Terminals & RBAC Staff Management */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Terminals */}
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <Monitor className="w-4 h-4 text-[#0F766E]" />
              <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
                Terminals & Custom Counters ({terminals.length})
              </h3>
            </div>
            <span className="text-[10px] text-[#64748B]">
              Per-window selection isolated in sessionStorage
            </span>
          </div>
          <form onSubmit={handleCreateTerminal} className="p-3 border-b border-[#E2E8F0] grid grid-cols-1 sm:grid-cols-12 gap-2 text-xs">
            <input
              type="text"
              required
              value={newTermName}
              onChange={(e) => setNewTermName(e.target.value)}
              placeholder='Counter Name (e.g. "Suman - Front Desk")'
              className="sm:col-span-5 px-2.5 py-1.5 border border-[#CBD5E1] rounded"
            />
            <input
              type="text"
              value={newTermCode}
              onChange={(e) => setNewTermCode(e.target.value)}
              placeholder="Short Code (Auto)"
              className="sm:col-span-2 px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
            <select
              value={newTermType}
              onChange={(e) => setNewTermType(e.target.value as TerminalType)}
              className="sm:col-span-2 px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
            >
              <option value="HYBRID">Hybrid</option>
              <option value="POS_COUNTER">POS Counter</option>
              <option value="DATA_ENTRY">Data Entry</option>
              <option value="SUPERVISOR">Supervisor</option>
            </select>
            <select
              value={newTermPaper}
              onChange={(e) => setNewTermPaper(e.target.value as PaperSize | '')}
              className="sm:col-span-2 px-1.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
              title="Optional Paper Override"
            >
              <option value="">Paper: Store</option>
              <option value="80MM">80MM</option>
              <option value="58MM">58MM</option>
              <option value="A4">A4</option>
            </select>
            <button
              type="submit"
              className="sm:col-span-1 inline-flex items-center justify-center gap-1 px-2 py-1.5 bg-[#0F766E] text-white rounded font-medium cursor-pointer"
              title="Add Counter"
            >
              <Plus className="w-3.5 h-3.5" />
            </button>
          </form>
          <div className="divide-y divide-[#E2E8F0] text-xs">
            {terminals.map((t) => {
              const isEditing = editingTermId === t.id;
              return (
                <div key={t.id} className="px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2">
                  {isEditing ? (
                    <div className="flex flex-wrap items-center gap-2 flex-1">
                      <input
                        type="text"
                        value={editTermName}
                        onChange={(e) => setEditTermName(e.target.value)}
                        className="flex-1 min-w-[140px] px-2 py-1 border border-[#0F766E] rounded text-xs"
                      />
                      <select
                        value={editTermType}
                        onChange={(e) => setEditTermType(e.target.value as TerminalType)}
                        className="px-2 py-1 border border-[#CBD5E1] rounded bg-white text-xs"
                      >
                        <option value="HYBRID">HYBRID</option>
                        <option value="POS_COUNTER">POS_COUNTER</option>
                        <option value="DATA_ENTRY">DATA_ENTRY</option>
                        <option value="SUPERVISOR">SUPERVISOR</option>
                      </select>
                      <select
                        value={editTermPaper}
                        onChange={(e) => setEditTermPaper(e.target.value as PaperSize | '')}
                        className="px-2 py-1 border border-[#CBD5E1] rounded bg-white text-xs"
                      >
                        <option value="">Store Paper</option>
                        <option value="80MM">80MM</option>
                        <option value="58MM">58MM</option>
                        <option value="A4">A4</option>
                      </select>
                      <button
                        type="button"
                        onClick={() => void handleSaveEditTerminal(t.id)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded bg-[#0F766E] text-white text-[11px] font-medium cursor-pointer"
                      >
                        <Check className="w-3 h-3" />
                        <span>Save</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => setEditingTermId(null)}
                        className="px-2 py-1 rounded border border-[#CBD5E1] text-[11px] cursor-pointer"
                      >
                        Cancel
                      </button>
                    </div>
                  ) : (
                    <>
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-semibold text-[#0F172A]">{t.displayName}</span>
                          <span className="font-mono-num text-[10px] px-1.5 py-0.5 rounded bg-[#F8FAFC] border border-[#E2E8F0] text-[#475569]">
                            {t.code}
                          </span>
                          <span className="text-[10px] text-[#64748B] font-mono-num">
                            {t.terminalType}
                            {t.receiptPaperSize ? ` · ${t.receiptPaperSize}` : ''}
                          </span>
                        </div>
                      </div>
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => {
                            setEditingTermId(t.id);
                            setEditTermName(t.displayName);
                            setEditTermType(t.terminalType);
                            setEditTermPaper(t.receiptPaperSize ?? '');
                          }}
                          className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Edit3 className="w-3 h-3 text-[#0F766E]" />
                          <span>Rename</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleSetTerminalStatus(t.id, !t.active)}
                          className={`px-2 py-0.5 rounded border text-[11px] font-medium cursor-pointer ${
                            t.active
                              ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                              : 'bg-[#F8FAFC] text-[#64748B] border-[#CBD5E1]'
                          }`}
                        >
                          {t.active ? 'Active' : 'Disabled'}
                        </button>
                      </div>
                    </>
                  )}
                </div>
              );
            })}
          </div>
        </div>

        {/* Users & RBAC */}
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center gap-2">
            <Users className="w-4 h-4 text-[#0F766E]" />
            <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
              Staff Accounts & RBAC
            </h3>
          </div>
          <form onSubmit={handleCreateUser} className="p-3 border-b border-[#E2E8F0] grid grid-cols-2 sm:grid-cols-5 gap-2 text-xs">
            <input
              type="text"
              required
              minLength={3}
              value={newUsername}
              onChange={(e) => setNewUsername(e.target.value)}
              placeholder="Username"
              className="px-2 py-1.5 border border-[#CBD5E1] rounded"
            />
            <input
              type="text"
              required
              value={newFullName}
              onChange={(e) => setNewFullName(e.target.value)}
              placeholder="Full Name"
              className="px-2 py-1.5 border border-[#CBD5E1] rounded"
            />
            <input
              type="password"
              required
              minLength={4}
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              placeholder="Password"
              className="px-2 py-1.5 border border-[#CBD5E1] rounded"
            />
            <input
              type="text"
              value={newPin}
              onChange={(e) => setNewPin(e.target.value)}
              placeholder="PIN (opt)"
              className="px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
            <div className="col-span-2 sm:col-span-1 flex gap-1">
              <select
                value={newRole}
                onChange={(e) => setNewRole(e.target.value as UserRole)}
                className="flex-1 px-1.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
              >
                <option value="CASHIER">Cashier</option>
                <option value="PHARMACIST">Pharm</option>
                <option value="ADMIN">Admin</option>
              </select>
              <button
                type="submit"
                className="px-2.5 py-1.5 bg-[#0F766E] text-white rounded font-medium cursor-pointer"
              >
                Add
              </button>
            </div>
          </form>
          <div className="divide-y divide-[#E2E8F0] text-xs">
            {users.map((u) => (
              <div key={u.id} className="px-4 py-2.5 flex items-center justify-between">
                <div>
                  <span className="font-mono-num font-semibold text-[#0F172A]">{u.username}</span>
                  <span className="text-[#475569] ml-2">{u.fullName}</span>
                  <span className="ml-2 text-[10px] font-semibold px-1.5 py-0.5 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[#0F766E]">
                    {u.role}
                  </span>
                </div>
                <button
                  type="button"
                  disabled={u.username === 'admin'}
                  onClick={() => void handleToggleUser(u)}
                  className={`px-2 py-0.5 rounded border text-[11px] font-medium cursor-pointer disabled:opacity-50 ${
                    u.active
                      ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                      : 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                  }`}
                >
                  {u.active ? 'Active' : 'Inactive'}
                </button>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
