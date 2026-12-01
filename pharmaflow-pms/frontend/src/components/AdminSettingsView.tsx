import React, { useCallback, useEffect, useState } from 'react';
import {
  Check,
  CheckCircle2,
  Cloud,
  Database,
  Download,
  Edit3,
  Eye,
  EyeOff,
  Globe2,
  History,
  KeyRound,
  Lock,
  Monitor,
  Plus,
  RefreshCw,
  RotateCcw,
  Save,
  Server,
  Settings,
  ShieldCheck,
  Sparkles,
  Upload,
  Users,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { DesktopRuntimeStatus } from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  AiScannerSettingsDto,
  AiScannerTestResponse,
  AuditEntityType,
  BackupOverviewDto,
  CalendarMode,
  EntityRevisionDto,
  LiveFxRateResponse,
  PaperSize,
  StoreSettingsDto,
  TerminalDto,
  TerminalType,
  UserAccountDto,
  UserRole,
} from '../types';
import { EntityHistoryDrawer } from './EntityHistoryDrawer';
import { StoreLogo } from './StoreLogo';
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
    autoRefillRemindersEnabled: storeSettings.autoRefillRemindersEnabled ?? false,
  });

  const [showProfileConfirmModal, setShowProfileConfirmModal] = useState(false);
  const [profileConfirmPassword, setProfileConfirmPassword] = useState('');
  const [profileConfirmError, setProfileConfirmError] = useState<string | null>(null);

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

  // New User form & Staff Editing / Credential Reset state
  const [newUsername, setNewUsername] = useState('');
  const [newEmail, setNewEmail] = useState('');
  const [newFullName, setNewFullName] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newPin, setNewPin] = useState('');
  const [newRole, setNewRole] = useState<UserRole>('CASHIER');

  const [editingUserId, setEditingUserId] = useState<number | null>(null);
  const [editUserFullName, setEditUserFullName] = useState('');
  const [editUserEmail, setEditUserEmail] = useState('');
  const [editUserRole, setEditUserRole] = useState<UserRole>('CASHIER');
  const [editUserActive, setEditUserActive] = useState(true);
  const [editUserPin, setEditUserPin] = useState('');
  const [editUserConfirmPin, setEditUserConfirmPin] = useState('');
  const [savingUserEdit, setSavingUserEdit] = useState(false);

  const [resetTargetUser, setResetTargetUser] = useState<UserAccountDto | null>(null);
  const [resetAdminCurrentPassword, setResetAdminCurrentPassword] = useState('');
  const [resetNewPassword, setResetNewPassword] = useState('');
  const [resetConfirmPassword, setResetConfirmPassword] = useState('');
  const [resetNewPin, setResetNewPin] = useState('');
  const [resetConfirmPin, setResetConfirmPin] = useState('');
  const [resettingCredentials, setResettingCredentials] = useState(false);

  // Multi-Currency NPR <-> INR FX Settings
  const [fxBaseCurrency, setFxBaseCurrency] = useState(storeSettings.baseCurrency ?? 'NPR');
  const [fxSecondaryEnabled, setFxSecondaryEnabled] = useState(
    storeSettings.secondaryCurrencyEnabled !== false
  );
  const [fxSecondaryCode, setFxSecondaryCode] = useState(
    storeSettings.secondaryCurrencyCode ?? 'INR'
  );
  const [fxMode, setFxMode] = useState<'PEGGED_OFFICIAL' | 'LIVE_AUTO' | 'CUSTOM' | string>(
    storeSettings.fxRateMode ?? 'PEGGED_OFFICIAL'
  );
  const [fxOfficialRate, setFxOfficialRate] = useState(
    String(storeSettings.officialPeggedRate ?? 1.6)
  );
  const [fxCustomRate, setFxCustomRate] = useState(String(storeSettings.customFxRate ?? 1.6));
  const [fxAllowCashierOverride, setFxAllowCashierOverride] = useState(
    storeSettings.allowCashierFxOverride !== false
  );
  const [fxReason, setFxReason] = useState('');
  const [savingFx, setSavingFx] = useState(false);
  const [fetchingLiveFx, setFetchingLiveFx] = useState(false);
  const [liveFxResult, setLiveFxResult] = useState<LiveFxRateResponse | null>(null);

  // Universal Audit History Drawer & Tenant-wide Recent Log
  const [recentRevisions, setRecentRevisions] = useState<EntityRevisionDto[]>([]);
  const [historyDrawer, setHistoryDrawer] = useState<{
    entityType: AuditEntityType | string;
    entityId: string | number;
    title: string;
    subtitle?: string;
  } | null>(null);

  // Logo Uploader state
  const [uploadingLogo, setUploadingLogo] = useState(false);

  // AI Invoice Scanner Settings state
  const [aiSettings, setAiSettings] = useState<AiScannerSettingsDto | null>(null);
  const [aiEnabled, setAiEnabled] = useState(true);
  const [aiModel, setAiModel] = useState('gemini-3.5-flash');
  const [aiKeyInput, setAiKeyInput] = useState('');
  const [showAiKey, setShowAiKey] = useState(false);
  const [clearCustomAiKey, setClearCustomAiKey] = useState(false);
  const [savingAi, setSavingAi] = useState(false);
  const [testingAi, setTestingAi] = useState(false);
  const [aiTestResult, setAiTestResult] = useState<AiScannerTestResponse | null>(null);

  const loadAdminData = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    try {
      const [bk, terms, usr, ai, revPage] = await Promise.all([
        pharmaApi.getBackups(),
        pharmaApi.listTerminals(),
        pharmaApi.listUsers(),
        pharmaApi.getAiSettings().catch(() => null),
        pharmaApi.getRecentRevisions(0, 20).catch(() => null),
      ]);
      setBackups(bk);
      setTerminals(terms);
      setUsers(usr);
      onTerminalsUpdated(terms);
      if (ai) {
        setAiSettings(ai);
        if (!silent) {
          setAiEnabled(ai.aiScannerEnabled);
          setAiModel(ai.preferredVisionModel || 'gemini-3.5-flash');
        }
      }
      if (revPage) {
        setRecentRevisions(revPage.content);
      }
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load admin configuration',
        });
      }
    }
  }, [onTerminalsUpdated]);

  useEffect(() => {
    void loadAdminData();
    return subscribeRealtime(['BACKUPS', 'TERMINALS', 'SETTINGS', 'RECONNECTED'], () => {
      void loadAdminData({ silent: true });
    });
  }, [loadAdminData]);

  const handleFetchLiveFxRate = async () => {
    setFetchingLiveFx(true);
    setFeedback(null);
    try {
      const live = await pharmaApi.getLiveFxRate(fxSecondaryCode || 'INR', fxBaseCurrency || 'NPR');
      setLiveFxResult(live);
      if (live.liveFetched && live.rate > 0) {
        setFxCustomRate(live.rate.toFixed(4));
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to fetch FX reference',
      });
    } finally {
      setFetchingLiveFx(false);
    }
  };

  const handleSaveFxSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingFx(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.updateFxSettings({
        baseCurrency: fxBaseCurrency.trim().toUpperCase() || 'NPR',
        secondaryCurrencyEnabled: fxSecondaryEnabled,
        secondaryCurrencyCode: fxSecondaryCode.trim().toUpperCase() || 'INR',
        fxRateMode: fxMode,
        officialPeggedRate: Number.parseFloat(fxOfficialRate) || 1.6,
        customFxRate: Number.parseFloat(fxCustomRate) || 1.6,
        allowCashierFxOverride: fxAllowCashierOverride,
        reason: fxReason.trim() || null,
      });
      onSettingsUpdated(updated);
      setFxReason('');
      setFeedback({
        kind: 'success',
        text: `Updated Cross-Border Currency settings (${updated.secondaryCurrencyCode ?? 'INR'} -> ${updated.baseCurrency ?? 'NPR'} @ ${updated.fxRateMode}, audit logged).`,
      });
      await loadAdminData({ silent: true });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to save currency exchange settings',
      });
    } finally {
      setSavingFx(false);
    }
  };

  const handleSaveSettings = (e: React.FormEvent) => {
    e.preventDefault();
    setFeedback(null);
    setProfileConfirmPassword('');
    setProfileConfirmError(null);
    setShowProfileConfirmModal(true);
  };

  const handleConfirmProfileSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profileConfirmPassword.trim()) {
      setProfileConfirmError('Enter your current Admin password to confirm changes.');
      return;
    }
    setSavingSettings(true);
    setProfileConfirmError(null);
    setFeedback(null);
    try {
      await pharmaApi.verifyCredentials({ password: profileConfirmPassword });
      const updated = await pharmaApi.updateSettings({
        ...form,
        currentPassword: profileConfirmPassword,
      });
      onSettingsUpdated(updated);
      setShowProfileConfirmModal(false);
      setProfileConfirmPassword('');
      setFeedback({
        kind: 'success',
        text: `Updated white-label store profile for "${updated.storeName}" (password verified & audit logged).`,
      });
    } catch (err) {
      setProfileConfirmError(
        err instanceof ApiError ? err.message : 'Password verification failed or store profile update rejected.'
      );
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

  const handleLogoFileSelected = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) {
      setFeedback({ kind: 'error', text: 'Logo file exceeds 2 MB limit.' });
      return;
    }
    setUploadingLogo(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.uploadLogo(file);
      setForm((prev) => ({ ...prev, logoUrl: updated.logoUrl }));
      onSettingsUpdated(updated);
      setFeedback({ kind: 'success', text: `Uploaded custom store logo for "${updated.storeName}".` });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to upload store logo',
      });
    } finally {
      setUploadingLogo(false);
    }
  };

  const handleResetLogo = async () => {
    setUploadingLogo(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.resetLogo();
      setForm((prev) => ({ ...prev, logoUrl: updated.logoUrl }));
      onSettingsUpdated(updated);
      setFeedback({ kind: 'success', text: 'Restored default NepalPharma geometric logo.' });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to reset store logo',
      });
    } finally {
      setUploadingLogo(false);
    }
  };

  const handleSaveAiSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingAi(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.updateAiSettings({
        aiScannerEnabled: aiEnabled,
        geminiApiKey: aiKeyInput.trim() || null,
        clearCustomKey: clearCustomAiKey,
        preferredVisionModel: aiModel,
      });
      setAiSettings(updated);
      setAiKeyInput('');
      setClearCustomAiKey(false);
      setAiTestResult(null);
      setFeedback({
        kind: 'success',
        text: 'Saved tenant AI Invoice Scanner settings (Gemini API key encrypted with AES-256-GCM).',
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to save AI settings',
      });
    } finally {
      setSavingAi(false);
    }
  };

  const handleTestAiKey = async () => {
    setTestingAi(true);
    setAiTestResult(null);
    try {
      const res = await pharmaApi.testAiSettings(aiKeyInput.trim() || null);
      setAiTestResult(res);
    } catch (err) {
      setAiTestResult({
        ok: false,
        source: 'ERROR',
        model: aiModel,
        message: err instanceof ApiError ? err.message : 'Gemini connectivity test failed',
      });
    } finally {
      setTestingAi(false);
    }
  };

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await pharmaApi.createUser({
        username: newUsername.trim(),
        email: newEmail.trim() || null,
        fullName: newFullName.trim(),
        password: newPassword,
        pin: newPin.trim() || null,
        role: newRole,
      });
      setNewUsername('');
      setNewEmail('');
      setNewFullName('');
      setNewPassword('');
      setNewPin('');
      setFeedback({ kind: 'success', text: `Created staff account @${newUsername.trim()}.` });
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
        email: u.email,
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

  const openEditUser = (u: UserAccountDto) => {
    setEditingUserId(u.id);
    setEditUserFullName(u.fullName);
    setEditUserEmail(u.email ?? '');
    setEditUserRole(u.role);
    setEditUserActive(u.active);
    setEditUserPin('');
    setEditUserConfirmPin('');
  };

  const handleSaveEditUser = async (u: UserAccountDto) => {
    if (editUserPin.trim() && editUserPin.trim() !== editUserConfirmPin.trim()) {
      setFeedback({ kind: 'error', text: 'Staff Quick PIN and confirmation PIN must match.' });
      return;
    }
    setSavingUserEdit(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.updateUser(u.id, {
        fullName: editUserFullName.trim(),
        email: editUserEmail.trim() || null,
        role: editUserRole,
        active: editUserActive,
        password: null,
        pin: editUserPin.trim() || null,
        confirmPin: editUserPin.trim() ? editUserConfirmPin.trim() : null,
      });
      setEditingUserId(null);
      setFeedback({ kind: 'success', text: `Updated staff account @${updated.username}.` });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to save staff account changes',
      });
    } finally {
      setSavingUserEdit(false);
    }
  };

  const openResetCredentialsModal = (u: UserAccountDto) => {
    setResetTargetUser(u);
    setResetAdminCurrentPassword('');
    setResetNewPassword('');
    setResetConfirmPassword('');
    setResetNewPin('');
    setResetConfirmPin('');
  };

  const handleSubmitResetCredentials = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!resetTargetUser) return;
    if (!resetNewPassword.trim() && !resetNewPin.trim()) {
      setFeedback({ kind: 'error', text: 'Enter a new password or a new Quick PIN to reset.' });
      return;
    }
    if (resetNewPassword.trim() && resetNewPassword !== resetConfirmPassword) {
      setFeedback({ kind: 'error', text: 'New password and confirmation do not match.' });
      return;
    }
    if (resetNewPin.trim() && resetNewPin.trim() !== resetConfirmPin.trim()) {
      setFeedback({ kind: 'error', text: 'New Quick PIN and confirmation do not match.' });
      return;
    }
    setResettingCredentials(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.resetStaffCredentials(resetTargetUser.id, {
        adminCurrentPassword: resetAdminCurrentPassword,
        newPassword: resetNewPassword.trim() || null,
        confirmNewPassword: resetNewPassword.trim() ? resetConfirmPassword : null,
        newPin: resetNewPin.trim() || null,
        confirmNewPin: resetNewPin.trim() ? resetConfirmPin.trim() : null,
      });
      setResetTargetUser(null);
      setFeedback({
        kind: 'success',
        text: `Reset credentials for @${updated.username}. Prior sessions have been revoked.`,
      });
      await loadAdminData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Credential reset failed',
      });
    } finally {
      setResettingCredentials(false);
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
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() =>
                  setHistoryDrawer({
                    entityType: 'STORE_SETTINGS',
                    entityId: storeSettings.tenantId,
                    title: `Store Profile Audit · ${storeSettings.storeName}`,
                    subtitle: `@${storeSettings.tenantSlug}`,
                  })
                }
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-xs font-medium text-[#0F766E] cursor-pointer"
              >
                <History className="w-3.5 h-3.5" />
                <span>History</span>
              </button>
              <button
                type="submit"
                disabled={savingSettings}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
              >
                <Save className="w-3.5 h-3.5" />
                <span>{savingSettings ? 'Saving...' : 'Save Store Profile'}</span>
              </button>
            </div>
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
            <div className="sm:col-span-2 bg-[#F8FAFC] border border-[#E2E8F0] rounded-lg p-3 flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-3 min-w-0">
                <StoreLogo logoUrl={form.logoUrl} storeName={form.storeName} size={44} />
                <div className="min-w-0">
                  <div className="font-semibold text-[#0F172A]">Store Brand Logo</div>
                  <div className="text-[11px] font-mono-num text-[#64748B] truncate max-w-[260px]">
                    {form.logoUrl === '/logo.svg' ? 'Default NepalPharma clinical SVG mark' : form.logoUrl}
                  </div>
                  <div className="text-[10px] text-[#64748B]">
                    PNG, JPG, SVG or WEBP up to 2 MB · Shown in header & printed 80mm/58mm/A4 receipts
                  </div>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer">
                  <Upload className="w-3.5 h-3.5" />
                  <span>{uploadingLogo ? 'Uploading...' : 'Upload Logo File'}</span>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/svg+xml,image/webp"
                    disabled={uploadingLogo}
                    onChange={(e) => void handleLogoFileSelected(e)}
                    className="hidden"
                  />
                </label>
                {form.logoUrl !== '/logo.svg' && (
                  <button
                    type="button"
                    disabled={uploadingLogo}
                    onClick={() => void handleResetLogo()}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-xs font-medium text-[#334155] cursor-pointer"
                  >
                    <RotateCcw className="w-3 h-3" />
                    <span>Reset to Default</span>
                  </button>
                )}
              </div>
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
              <label className="flex items-start gap-2.5 p-2.5 rounded border border-[#E2E8F0] bg-[#F8FAFC] cursor-pointer">
                <input
                  type="checkbox"
                  checked={Boolean(form.autoRefillRemindersEnabled)}
                  onChange={(e) =>
                    setForm({ ...form, autoRefillRemindersEnabled: e.target.checked })
                  }
                  className="mt-0.5 rounded border-[#CBD5E1] text-[#0F766E] focus:ring-[#0F766E]"
                />
                <span>
                  <span className="block font-medium text-[#0F172A]">
                    Automated Refill Alerts (Scheduled Dispatch Readiness)
                  </span>
                  <span className="block text-[11px] text-[#64748B]">
                    Pre-compute 3-day refill queue daily; one-click WhatsApp links remain active anytime.
                  </span>
                </span>
              </label>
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
                          {isActive && target.displayName.includes('Tigris')
                            ? `${target.displayName} (Active)`
                            : target.displayName}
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
                  if (
                    st === 'UPLOADED' ||
                    st === 'COMPLETED' ||
                    st === 'LOCAL_SAVED' ||
                    st === 'LOCAL_WRITTEN' ||
                    st.endsWith('_SYNCED')
                  ) {
                    return 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]';
                  }
                  if (st === 'FAILED') {
                    return 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]';
                  }
                  if (st === 'PENDING' || st === 'UPLOADING' || st === 'SYNCING') {
                    return 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]';
                  }
                  return 'bg-[#F8FAFC] text-[#64748B] border-[#E2E8F0]';
                };
                const s3TargetLabel = backups.targets
                  .find((t) => t.providerCode === 'AWS_S3')
                  ?.displayName.includes('Tigris')
                  ? 'Tigris S3'
                  : 'S3';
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
                        {s3TargetLabel}: {bk.s3Status}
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

      {/* AI Purchase Invoice Scanner Settings */}
      <form
        onSubmit={handleSaveAiSettings}
        className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden"
      >
        <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Sparkles className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
                Hybrid AI Purchase Invoice Scanner (PDFBox + Gemini Vision)
              </h3>
              <p className="text-[10px] text-[#64748B]">
                Each pharmacy key is encrypted at rest via AES-256-GCM and never returned in plain text.
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2 text-[11px]">
            {aiSettings && (
              <>
                <span className="font-mono-num px-2 py-0.5 rounded bg-white border border-[#E2E8F0] text-[#334155]">
                  Scans this month: <strong>{aiSettings.monthlyScanCount}</strong>
                </span>
                <span
                  className={`font-medium px-2 py-0.5 rounded border ${
                    aiSettings.hasCustomKey
                      ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                      : aiSettings.usingEnvFallback
                        ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                        : 'bg-[#F8FAFC] border-[#CBD5E1] text-[#64748B]'
                  }`}
                >
                  {aiSettings.hasCustomKey
                    ? `Store Key (${aiSettings.maskedKeyHint ?? 'Saved'})`
                    : aiSettings.usingEnvFallback
                      ? 'Using Platform .env Fallback Key'
                      : 'Digital PDFBox Only (No Gemini Key)'}
                </span>
              </>
            )}
            <button
              type="button"
              disabled={testingAi}
              onClick={() => void handleTestAiKey()}
              className="px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#0F172A] font-medium cursor-pointer"
            >
              {testingAi ? 'Testing...' : 'Test Gemini Key'}
            </button>
            <button
              type="submit"
              disabled={savingAi}
              className="inline-flex items-center gap-1 px-3 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-medium cursor-pointer"
            >
              <Save className="w-3.5 h-3.5" />
              <span>{savingAi ? 'Saving...' : 'Save AI Settings'}</span>
            </button>
          </div>
        </div>

        {aiSettings && !aiSettings.platformEnabled && (
          <div className="px-4 py-2 bg-[#FFFBEB] border-b border-[#FDE68A] text-[11px] text-[#B45309] font-medium">
            Platform Super Admin currently disabled AI Scanner quota for this pharmacy workspace. Digital PDFs remain available where allowed, or contact platform support.
          </div>
        )}

        <div className="p-4 grid grid-cols-1 md:grid-cols-12 gap-3 text-xs items-end">
          <div className="md:col-span-3">
            <label className="flex items-center gap-2 font-medium text-[#0F172A] cursor-pointer py-1.5">
              <input
                type="checkbox"
                checked={aiEnabled}
                onChange={(e) => setAiEnabled(e.target.checked)}
                className="accent-[#0F766E]"
              />
              <span>Enable AI Scanner for Pharmacy</span>
            </label>
          </div>

          <div className="md:col-span-3">
            <label className="block font-medium text-[#334155] mb-1">Preferred Gemini Model</label>
            <select
              value={aiModel}
              onChange={(e) => setAiModel(e.target.value)}
              className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white font-mono-num"
            >
              <option value="gemini-3.5-flash">gemini-3.5-flash (Recommended Stable OCR)</option>
              <option value="gemini-3-flash-preview">gemini-3-flash-preview (Fast Fallback)</option>
              <option value="gemini-3.1-flash-lite">gemini-3.1-flash-lite (Ultra Fast Lite)</option>
              <option value="gemini-3.8-flash">gemini-3.8-flash (Latest Reasoning Flash)</option>
              <option value="gemini-3.1-pro-preview">gemini-3.1-pro-preview (High Precision)</option>
              <option value="gemini-2.5-flash">gemini-2.5-flash (Legacy Auto-Fallback)</option>
            </select>
          </div>

          <div className="md:col-span-4">
            <label className="block font-medium text-[#334155] mb-1">
              Google AI Studio Gemini API Key {aiSettings?.hasCustomKey ? `(Saved: ${aiSettings.maskedKeyHint})` : ''}
            </label>
            <div className="relative">
              <input
                type={showAiKey ? 'text' : 'password'}
                value={aiKeyInput}
                onChange={(e) => setAiKeyInput(e.target.value)}
                placeholder={
                  aiSettings?.hasCustomKey
                    ? 'Leave blank to keep existing encrypted key'
                    : 'AIza... or AQ.... (optional; falls back to .env if set)'
                }
                className="w-full pl-2.5 pr-8 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
              <button
                type="button"
                onClick={() => setShowAiKey((v) => !v)}
                className="absolute right-2 top-1/2 -translate-y-1/2 text-[#64748B] hover:text-[#0F172A] cursor-pointer"
                title={showAiKey ? 'Hide key' : 'Show key'}
              >
                {showAiKey ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
              </button>
            </div>
          </div>

          <div className="md:col-span-2">
            {aiSettings?.hasCustomKey && (
              <label className="flex items-center gap-1.5 text-[11px] text-[#B91C1C] cursor-pointer py-1.5">
                <input
                  type="checkbox"
                  checked={clearCustomAiKey}
                  onChange={(e) => setClearCustomAiKey(e.target.checked)}
                  className="accent-[#B91C1C]"
                />
                <span>Clear saved key</span>
              </label>
            )}
          </div>

          {aiTestResult && (
            <div
              className={`md:col-span-12 px-3 py-2 rounded border text-xs flex items-center gap-2 ${
                aiTestResult.ok
                  ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                  : 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
              }`}
            >
              <CheckCircle2 className="w-3.5 h-3.5 shrink-0" />
              <span>
                <strong>[{aiTestResult.source} · {aiTestResult.model}]</strong> {aiTestResult.message}
              </span>
            </div>
          )}
        </div>
      </form>

      {/* Cross-Border Multi-Currency & INR FX Configuration */}
      <form
        onSubmit={(e) => void handleSaveFxSettings(e)}
        className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden"
      >
        <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Globe2 className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
                Cross-Border Currency &amp; INR ↔ NPR Exchange Rate
              </h3>
              <p className="text-[11px] text-[#64748B]">
                Accept Indian Rupees (INR) alongside Nepali Rupees (NPR) on POS counters with separate drawer reconciliation
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2 text-xs">
            <button
              type="button"
              onClick={() =>
                setHistoryDrawer({
                  entityType: 'EXCHANGE_RATE',
                  entityId: storeSettings.tenantId,
                  title: 'Exchange Rate Change Audit',
                  subtitle: `${fxSecondaryCode} → ${fxBaseCurrency}`,
                })
              }
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[#0F766E] font-medium cursor-pointer"
            >
              <History className="w-3.5 h-3.5" />
              <span>FX History</span>
            </button>
            <button
              type="button"
              disabled={fetchingLiveFx}
              onClick={() => void handleFetchLiveFxRate()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#0F172A] font-medium cursor-pointer"
            >
              <RefreshCw className={`w-3.5 h-3.5 text-[#0F766E] ${fetchingLiveFx ? 'animate-spin' : ''}`} />
              <span>{fetchingLiveFx ? 'Fetching...' : 'Fetch Latest Ongoing Rate'}</span>
            </button>
            <button
              type="submit"
              disabled={savingFx}
              className="inline-flex items-center gap-1 px-3 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-medium cursor-pointer"
            >
              <Save className="w-3.5 h-3.5" />
              <span>{savingFx ? 'Saving...' : 'Save FX Settings'}</span>
            </button>
          </div>
        </div>

        <div className="p-4 grid grid-cols-1 md:grid-cols-12 gap-3 text-xs items-end">
          <div className="md:col-span-2">
            <label className="block font-medium text-[#334155] mb-1">Base Currency</label>
            <input
              type="text"
              maxLength={8}
              value={fxBaseCurrency}
              onChange={(e) => setFxBaseCurrency(e.target.value.toUpperCase())}
              className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
          </div>
          <div className="md:col-span-2">
            <label className="block font-medium text-[#334155] mb-1">Secondary Currency</label>
            <input
              type="text"
              maxLength={8}
              value={fxSecondaryCode}
              onChange={(e) => setFxSecondaryCode(e.target.value.toUpperCase())}
              className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
          </div>
          <div className="md:col-span-3">
            <label className="block font-medium text-[#334155] mb-1">Active Exchange Mode</label>
            <select
              value={fxMode}
              onChange={(e) => setFxMode(e.target.value)}
              className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
            >
              <option value="PEGGED_OFFICIAL">PEGGED_OFFICIAL (NRB 1 INR = 1.60 NPR)</option>
              <option value="LIVE_AUTO">LIVE_AUTO (Live Reference + 1.60 Fallback)</option>
              <option value="CUSTOM">CUSTOM (Pharmacy Overridden Rate)</option>
            </select>
          </div>
          <div className="md:col-span-2">
            <label className="block font-medium text-[#334155] mb-1">Official Peg (1 INR =)</label>
            <input
              type="number"
              min={0.01}
              step="0.0001"
              value={fxOfficialRate}
              onChange={(e) => setFxOfficialRate(e.target.value)}
              className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
          </div>
          <div className="md:col-span-3">
            <label className="block font-medium text-[#334155] mb-1">
              Active / Custom Rate (1 INR = NPR)
            </label>
            <input
              type="number"
              min={0.01}
              step="0.0001"
              value={fxCustomRate}
              onChange={(e) => setFxCustomRate(e.target.value)}
              className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
            />
          </div>

          <div className="md:col-span-4 flex items-center gap-4 py-1">
            <label className="flex items-center gap-2 font-medium text-[#0F172A] cursor-pointer">
              <input
                type="checkbox"
                checked={fxSecondaryEnabled}
                onChange={(e) => setFxSecondaryEnabled(e.target.checked)}
                className="accent-[#0F766E]"
              />
              <span>Enable {fxSecondaryCode || 'INR'} on POS</span>
            </label>
            <label className="flex items-center gap-2 font-medium text-[#0F172A] cursor-pointer">
              <input
                type="checkbox"
                checked={fxAllowCashierOverride}
                onChange={(e) => setFxAllowCashierOverride(e.target.checked)}
                className="accent-[#0F766E]"
              />
              <span>Allow Cashier POS Rate Edit</span>
            </label>
          </div>

          <div className="md:col-span-8">
            <input
              type="text"
              value={fxReason}
              onChange={(e) => setFxReason(e.target.value)}
              placeholder="Audit reason (optional, e.g. Updated custom border exchange rate)"
              className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
            />
          </div>

          {liveFxResult && (
            <div className="md:col-span-12 px-3 py-2 rounded border border-[#99F6E4] bg-[#F0FDFA] text-[#0F766E] flex flex-wrap items-center justify-between gap-2 font-mono-num">
              <span>
                {liveFxResult.liveFetched ? 'LIVE MARKET RATE:' : 'FALLBACK RATE:'} 1{' '}
                {liveFxResult.fromCurrency} = <strong>{liveFxResult.rate.toFixed(4)}</strong>{' '}
                {liveFxResult.toCurrency}
              </span>
              <span className="font-sans text-[11px]">{liveFxResult.note}</span>
            </div>
          )}
        </div>
      </form>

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
                          onClick={() =>
                            setHistoryDrawer({
                              entityType: 'TERMINAL',
                              entityId: t.id,
                              title: `Terminal Audit · ${t.displayName}`,
                              subtitle: t.code,
                            })
                          }
                          title="Terminal Edit History"
                          className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] text-[#0F766E] cursor-pointer"
                        >
                          <History className="w-3 h-3" />
                        </button>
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
          <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <Users className="w-4 h-4 text-[#0F766E]" />
              <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
                Staff Accounts & RBAC ({users.length})
              </h3>
            </div>
            <span className="text-[10px] text-[#64748B]">
              Credential reset requires Admin password & invalidates old JWTs
            </span>
          </div>
          <form onSubmit={handleCreateUser} className="p-3 border-b border-[#E2E8F0] grid grid-cols-2 sm:grid-cols-6 gap-2 text-xs">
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
              type="email"
              value={newEmail}
              onChange={(e) => setNewEmail(e.target.value)}
              placeholder="Email (optional)"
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
            {users.map((u) => {
              const isEditing = editingUserId === u.id;
              return (
                <div key={u.id} className="px-4 py-2.5">
                  {isEditing ? (
                    <div className="space-y-2 bg-[#F8FAFC] p-2.5 rounded border border-[#CBD5E1]">
                      <div className="flex items-center justify-between">
                        <span className="font-mono-num font-semibold text-[#0F172A]">
                          Editing @{u.username}
                        </span>
                        <label className="inline-flex items-center gap-1 text-[11px] font-medium cursor-pointer">
                          <input
                            type="checkbox"
                            disabled={u.username === 'admin'}
                            checked={editUserActive}
                            onChange={(e) => setEditUserActive(e.target.checked)}
                            className="accent-[#0F766E]"
                          />
                          <span>Account Active</span>
                        </label>
                      </div>
                      <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                        <input
                          type="text"
                          value={editUserFullName}
                          onChange={(e) => setEditUserFullName(e.target.value)}
                          placeholder="Full Name"
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        />
                        <input
                          type="email"
                          value={editUserEmail}
                          onChange={(e) => setEditUserEmail(e.target.value)}
                          placeholder="Email address"
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        />
                        <select
                          value={editUserRole}
                          onChange={(e) => setEditUserRole(e.target.value as UserRole)}
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        >
                          <option value="CASHIER">CASHIER</option>
                          <option value="PHARMACIST">PHARMACIST</option>
                          <option value="ADMIN">ADMIN</option>
                        </select>
                      </div>
                      <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 items-center">
                        <input
                          type="password"
                          inputMode="numeric"
                          maxLength={6}
                          value={editUserPin}
                          onChange={(e) => setEditUserPin(e.target.value)}
                          placeholder="New Quick PIN (leave blank to keep)"
                          className="px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
                        />
                        <input
                          type="password"
                          inputMode="numeric"
                          maxLength={6}
                          value={editUserConfirmPin}
                          onChange={(e) => setEditUserConfirmPin(e.target.value)}
                          placeholder="Confirm New Quick PIN"
                          className="px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
                        />
                        <div className="flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            disabled={savingUserEdit}
                            onClick={() => void handleSaveEditUser(u)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0F766E] text-white text-[11px] font-medium cursor-pointer"
                          >
                            <Check className="w-3 h-3" />
                            <span>{savingUserEdit ? 'Saving...' : 'Save'}</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => setEditingUserId(null)}
                            className="px-2 py-1 rounded border border-[#CBD5E1] bg-white text-[11px] cursor-pointer"
                          >
                            Cancel
                          </button>
                        </div>
                      </div>
                    </div>
                  ) : (
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-mono-num font-semibold text-[#0F172A]">{u.username}</span>
                          <span className="text-[#475569]">{u.fullName}</span>
                          <span className="text-[10px] font-semibold px-1.5 py-0.5 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[#0F766E]">
                            {u.role}
                          </span>
                          <span className="text-[10px] font-mono-num px-1.5 py-0.5 rounded border border-[#E2E8F0] text-[#64748B]">
                            {u.hasPin ? 'PIN Set' : 'No PIN'}
                          </span>
                        </div>
                        {u.email && (
                          <div className="text-[10px] text-[#64748B] font-mono-num truncate">
                            {u.email}
                          </div>
                        )}
                      </div>
                      <div className="flex flex-wrap items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() =>
                            setHistoryDrawer({
                              entityType: 'STAFF_USER',
                              entityId: u.id,
                              title: `Staff Audit · @${u.username}`,
                              subtitle: `${u.fullName} · ${u.role}`,
                            })
                          }
                          title="Staff Edit History"
                          className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] text-[#0F766E] cursor-pointer"
                        >
                          <History className="w-3 h-3" />
                        </button>
                        <button
                          type="button"
                          onClick={() => openEditUser(u)}
                          className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Edit3 className="w-3 h-3 text-[#0F766E]" />
                          <span>Edit</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => openResetCredentialsModal(u)}
                          className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium text-[#334155] cursor-pointer"
                        >
                          <KeyRound className="w-3 h-3 text-[#0F766E]" />
                          <span>Reset Auth</span>
                        </button>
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
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      </div>

      {/* Tenant-Wide Recent Edit Audit Log */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
        <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <History className="w-4 h-4 text-[#0F766E]" />
            <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
              Universal Field-Level Edit Audit Feed ({recentRevisions.length})
            </h3>
          </div>
          <button
            type="button"
            onClick={() => void loadAdminData()}
            className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
          >
            Refresh Feed
          </button>
        </div>
        {recentRevisions.length === 0 ? (
          <div className="p-6 text-center text-xs text-[#64748B]">
            No field-level edit revisions logged yet. Edits to Medicines, Batches, Suppliers, Purchases, Customers, Exchange Rates, Store Profile, Terminals, and Staff appear here.
          </div>
        ) : (
          <div className="divide-y divide-[#F1F5F9] max-h-72 overflow-y-auto text-xs">
            {recentRevisions.map((rev) => (
              <div
                key={rev.id}
                className="px-4 py-2.5 flex flex-wrap items-center justify-between gap-2 hover:bg-[#F8FAFC]"
              >
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="px-1.5 py-0.5 rounded bg-[#F0FDFA] border border-[#99F6E4] text-[#0F766E] text-[10px] font-semibold">
                      {rev.entityType}
                    </span>
                    <span className="font-semibold text-[#0F172A]">{rev.entityLabel}</span>
                    <span className="text-[10px] text-[#64748B] font-mono-num">
                      {rev.actionType}
                    </span>
                  </div>
                  <div className="text-[11px] text-[#64748B] font-mono-num mt-0.5 truncate">
                    @{rev.changedByUsername}
                    {rev.terminalName ? ` · ${rev.terminalName}` : ''} ·{' '}
                    {rev.fieldDiffs.length > 0
                      ? rev.fieldDiffs.map((d) => `${d.label}: ${d.oldValue} → ${d.newValue}`).join(' | ')
                      : rev.changeReason || 'Snapshot captured'}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <span className="text-[10px] font-mono-num text-[#64748B]">
                    {new Date(rev.changedAt).toLocaleString()}
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      setHistoryDrawer({
                        entityType: rev.entityType,
                        entityId: rev.entityId,
                        title: `${rev.entityType} Audit · ${rev.entityLabel}`,
                      })
                    }
                    className="px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] text-[11px] font-medium text-[#0F766E] cursor-pointer"
                  >
                    Inspect
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Admin Re-Auth Staff Password / Quick PIN Reset Modal */}
      {resetTargetUser && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/60 flex items-center justify-center p-4">
          <form
            onSubmit={handleSubmitResetCredentials}
            className="bg-white rounded-lg border border-[#CBD5E1] shadow-xl w-full max-w-md overflow-hidden"
          >
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div className="flex items-center gap-2">
                <ShieldCheck className="w-4 h-4 text-[#0F766E]" />
                <div>
                  <h3 className="text-sm font-semibold text-[#0F172A]">
                    Reset Credentials · @{resetTargetUser.username}
                  </h3>
                  <p className="text-[11px] text-[#64748B]">
                    {resetTargetUser.fullName} ({resetTargetUser.role})
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setResetTargetUser(null)}
                className="text-[#64748B] hover:text-[#0F172A] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-4 space-y-3 text-xs">
              <div className="px-3 py-2 rounded bg-[#FFFBEB] border border-[#FDE68A] text-[#B45309]">
                Admin current password verification is mandatory. Resetting increments token_version and immediately logs out active sessions for this user.
              </div>

              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Your Current Admin Password *
                </label>
                <input
                  type="password"
                  required
                  value={resetAdminCurrentPassword}
                  onChange={(e) => setResetAdminCurrentPassword(e.target.value)}
                  placeholder="Enter your current Admin password"
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">New Password</label>
                  <input
                    type="password"
                    value={resetNewPassword}
                    onChange={(e) => setResetNewPassword(e.target.value)}
                    placeholder="Min 8 chars, letters + numbers"
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Confirm New Password</label>
                  <input
                    type="password"
                    value={resetConfirmPassword}
                    onChange={(e) => setResetConfirmPassword(e.target.value)}
                    placeholder="Repeat new password"
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">New Quick PIN (4-6 digits)</label>
                  <input
                    type="password"
                    inputMode="numeric"
                    maxLength={6}
                    value={resetNewPin}
                    onChange={(e) => setResetNewPin(e.target.value)}
                    placeholder="Optional"
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Confirm New PIN</label>
                  <input
                    type="password"
                    inputMode="numeric"
                    maxLength={6}
                    value={resetConfirmPin}
                    onChange={(e) => setResetConfirmPin(e.target.value)}
                    placeholder="Repeat new PIN"
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
            </div>

            <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setResetTargetUser(null)}
                className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white text-xs font-medium text-[#334155] cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={resettingCredentials}
                className="px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-xs font-semibold cursor-pointer"
              >
                {resettingCredentials ? 'Resetting...' : 'Verify & Reset Credentials'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Password-Protected Store & Receipt Profile Confirmation Modal */}
      {showProfileConfirmModal && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <form
            onSubmit={handleConfirmProfileSave}
            className="bg-white border border-[#E2E8F0] rounded-lg max-w-md w-full overflow-hidden shadow-lg"
          >
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Lock className="w-4 h-4 text-[#0F766E]" />
                <div>
                  <h3 className="text-sm font-semibold text-[#0F172A]">
                    Confirm Admin Password
                  </h3>
                  <p className="text-[11px] text-[#64748B]">
                    Store profile, tax license & receipt footer changes are security audit logged.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowProfileConfirmModal(false)}
                className="text-[#64748B] hover:text-[#0F172A] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-4 space-y-3 text-xs">
              {profileConfirmError && (
                <div className="p-2.5 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
                  {profileConfirmError}
                </div>
              )}

              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Current Admin Password *
                </label>
                <input
                  type="password"
                  required
                  autoFocus
                  value={profileConfirmPassword}
                  onChange={(e) => setProfileConfirmPassword(e.target.value)}
                  placeholder="Enter your current Admin password"
                  className="w-full px-2.5 py-2 border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
            </div>

            <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => {
                  setShowProfileConfirmModal(false);
                  setProfileConfirmPassword('');
                  setProfileConfirmError(null);
                }}
                className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white text-xs font-medium text-[#334155] cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={savingSettings}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-xs font-semibold cursor-pointer"
              >
                <ShieldCheck className="w-3.5 h-3.5" />
                <span>{savingSettings ? 'Verifying & Saving...' : 'Verify & Save Store Profile'}</span>
              </button>
            </div>
          </form>
        </div>
      )}

      {historyDrawer && (
        <EntityHistoryDrawer
          isOpen
          onClose={() => setHistoryDrawer(null)}
          entityType={historyDrawer.entityType}
          entityId={historyDrawer.entityId}
          title={historyDrawer.title}
          subtitle={historyDrawer.subtitle}
        />
      )}
    </div>
  );
};
