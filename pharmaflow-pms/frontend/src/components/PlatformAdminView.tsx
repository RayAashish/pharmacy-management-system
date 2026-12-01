import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Activity,
  Ban,
  Building2,
  CheckCircle2,
  Cloud,
  Database,
  HardDriveDownload,
  KeyRound,
  Mail,
  Monitor,
  RefreshCw,
  Search,
  Server,
  ShieldAlert,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  PlatformControlOverviewDto,
  PlatformTenantDetailDto,
  PlatformTenantSummaryDto,
} from '../types';
import { formatBytes } from '../utils/formatters';

function formatShortDate(iso: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function toDateInputValue(iso: string | null): string {
  if (!iso) return '';
  return iso.slice(0, 10);
}

export const PlatformAdminView: React.FC = () => {
  const [overview, setOverview] = useState<PlatformControlOverviewDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'SUSPENDED'>('ALL');
  const [tierFilter, setTierFilter] = useState<'ALL' | 'TRIAL' | 'STANDARD' | 'PRO' | 'ENTERPRISE'>('ALL');
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  // Selected Tenant Inspector Drawer
  const [selectedTenantId, setSelectedTenantId] = useState<string | null>(null);
  const [detail, setDetail] = useState<PlatformTenantDetailDto | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  // Editable Quota & Plan Controls inside Drawer
  const [ctrlTier, setCtrlTier] = useState('TRIAL');
  const [ctrlTrialDate, setCtrlTrialDate] = useState('');
  const [ctrlMaxTerminals, setCtrlMaxTerminals] = useState(5);
  const [ctrlMaxStaffSeats, setCtrlMaxStaffSeats] = useState(15);
  const [ctrlAiEnabled, setCtrlAiEnabled] = useState(true);
  const [ctrlMultiCloudEnabled, setCtrlMultiCloudEnabled] = useState(true);
  const [savingControls, setSavingControls] = useState(false);

  // Governance Actions
  const [forcingBackup, setForcingBackup] = useState(false);
  const [sendingOtp, setSendingOtp] = useState(false);
  const [suspendModalTenant, setSuspendModalTenant] = useState<PlatformTenantSummaryDto | null>(null);
  const [suspendReason, setSuspendReason] = useState('');
  const [updatingStatus, setUpdatingStatus] = useState(false);

  const loadOverview = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    if (!silent) {
      setLoading(true);
    }
    try {
      const data = await pharmaApi.getPlatformOverview();
      setOverview(data);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load SaaS Control Plane metrics',
        });
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, []);

  const loadTenantDetail = useCallback(async (tenantId: string, opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    setSelectedTenantId(tenantId);
    if (!silent) {
      setLoadingDetail(true);
    }
    try {
      const d = await pharmaApi.getPlatformTenantDetails(tenantId);
      setDetail(d);
      if (!silent) {
        setCtrlTier(d.summary.subscriptionTier);
        setCtrlTrialDate(toDateInputValue(d.summary.trialEndsAt));
        setCtrlMaxTerminals(d.summary.maxTerminals);
        setCtrlMaxStaffSeats(d.summary.maxStaffSeats);
        setCtrlAiEnabled(d.summary.aiScannerEnabled);
        setCtrlMultiCloudEnabled(d.summary.multiCloudBackupEnabled);
      }
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to inspect tenant workspace',
        });
      }
    } finally {
      if (!silent) {
        setLoadingDetail(false);
      }
    }
  }, []);

  useEffect(() => {
    void loadOverview();
  }, [loadOverview]);

  useEffect(() => {
    return subscribeRealtime(['PLATFORM', 'RECONNECTED'], () => {
      void loadOverview({ silent: true });
      if (selectedTenantId) {
        void loadTenantDetail(selectedTenantId, { silent: true });
      }
    });
  }, [loadOverview, loadTenantDetail, selectedTenantId]);

  const filteredTenants = useMemo(() => {
    const tenants = overview?.tenants ?? [];
    const q = searchQuery.trim().toLowerCase();
    return tenants.filter((t) => {
      if (statusFilter !== 'ALL' && t.status !== statusFilter) return false;
      if (tierFilter !== 'ALL' && t.subscriptionTier !== tierFilter) return false;
      if (!q) return true;
      return (
        t.pharmacyName.toLowerCase().includes(q) ||
        t.tenantSlug.toLowerCase().includes(q) ||
        t.legalEntityName.toLowerCase().includes(q) ||
        t.email.toLowerCase().includes(q) ||
        (t.phone ?? '').toLowerCase().includes(q)
      );
    });
  }, [overview?.tenants, searchQuery, statusFilter, tierFilter]);

  const handleSaveControls = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedTenantId) return;
    setSavingControls(true);
    setFeedback(null);
    try {
      const trialEndsAt = ctrlTrialDate ? `${ctrlTrialDate}T23:59:59Z` : null;
      await pharmaApi.updateTenantControls(selectedTenantId, {
        subscriptionTier: ctrlTier,
        trialEndsAt,
        maxTerminals: Math.max(1, Number(ctrlMaxTerminals) || 1),
        maxStaffSeats: Math.max(1, Number(ctrlMaxStaffSeats) || 1),
        aiScannerEnabled: ctrlAiEnabled,
        multiCloudBackupEnabled: ctrlMultiCloudEnabled,
      });
      await Promise.all([loadOverview(), loadTenantDetail(selectedTenantId)]);
      setFeedback({ kind: 'success', text: 'Updated pharmacy subscription tier, quotas, and feature flags.' });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update tenant controls',
      });
    } finally {
      setSavingControls(false);
    }
  };

  const handleForceBackup = async () => {
    if (!selectedTenantId) return;
    setForcingBackup(true);
    setFeedback(null);
    try {
      const bk = await pharmaApi.forceTenantBackup(selectedTenantId);
      setFeedback({
        kind: 'success',
        text: `Forced snapshot ${bk.filename} completed (${formatBytes(bk.fileSizeBytes)}, Local=${bk.localStatus}).`,
      });
      await Promise.all([loadOverview(), loadTenantDetail(selectedTenantId)]);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Forced snapshot failed',
      });
    } finally {
      setForcingBackup(false);
    }
  };

  const handleSendAdminRecoveryOtp = async () => {
    if (!selectedTenantId) return;
    setSendingOtp(true);
    setFeedback(null);
    try {
      const res = await pharmaApi.sendTenantAdminRecoveryOtp(selectedTenantId);
      setFeedback({
        kind: 'success',
        text: `Dispatched Admin recovery OTP to ${res.maskedEmail} (expires in ${Math.round(res.expiresInSeconds / 60)}m).`,
      });
      await loadTenantDetail(selectedTenantId);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to dispatch recovery OTP',
      });
    } finally {
      setSendingOtp(false);
    }
  };

  const handleReactivateTenant = async (tenant: PlatformTenantSummaryDto) => {
    setUpdatingStatus(true);
    setFeedback(null);
    try {
      await pharmaApi.updateTenantStatus(
        tenant.id,
        'ACTIVE',
        'Reactivated from Enterprise SaaS Control Plane'
      );
      setFeedback({ kind: 'success', text: `Reactivated workspace @${tenant.tenantSlug}.` });
      await loadOverview();
      if (selectedTenantId === tenant.id) {
        await loadTenantDetail(tenant.id);
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to reactivate workspace',
      });
    } finally {
      setUpdatingStatus(false);
    }
  };

  const handleConfirmSuspend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!suspendModalTenant) return;
    if (!suspendReason.trim()) {
      setFeedback({ kind: 'error', text: 'A suspension reason is mandatory for audit governance.' });
      return;
    }
    setUpdatingStatus(true);
    setFeedback(null);
    try {
      await pharmaApi.updateTenantStatus(suspendModalTenant.id, 'SUSPENDED', suspendReason.trim());
      const suspendedId = suspendModalTenant.id;
      const slug = suspendModalTenant.tenantSlug;
      setSuspendModalTenant(null);
      setSuspendReason('');
      setFeedback({
        kind: 'success',
        text: `Suspended workspace @${slug}. Operators are locked out immediately.`,
      });
      await loadOverview();
      if (selectedTenantId === suspendedId) {
        await loadTenantDetail(suspendedId);
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to suspend tenant',
      });
    } finally {
      setUpdatingStatus(false);
    }
  };

  const compliancePct = overview?.backupCompliancePercent ?? 0;
  const complianceTone =
    compliancePct >= 90
      ? 'text-[#047857] bg-[#ECFDF5] border-[#A7F3D0]'
      : compliancePct >= 60
        ? 'text-[#B45309] bg-[#FFFBEB] border-[#FDE68A]'
        : 'text-[#B91C1C] bg-[#FEF2F2] border-[#FECACA]';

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

      {/* Header Strip */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg px-4 py-3 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-lg bg-[#0F766E]/10 border border-[#0F766E]/20 flex items-center justify-center">
            <ShieldCheck className="w-5 h-5 text-[#0F766E]" />
          </div>
          <div>
            <h1 className="text-sm font-semibold text-[#0F172A]">
              Enterprise SaaS Control Plane
            </h1>
            <p className="text-xs text-[#64748B]">
              Zero-PII Multi-Tenant Directory · Quotas, Encrypted Backup Compliance & Workspace Lifecycle
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => void loadOverview()}
          disabled={loading}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium cursor-pointer"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
          <span>Refresh Telemetry</span>
        </button>
      </div>

      {/* 6-Card Executive KPI & Backup Compliance Strip */}
      <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-6 gap-3">
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
            <span>Total Pharmacies</span>
            <Building2 className="w-3.5 h-3.5 text-[#0F766E]" />
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-1">
            {overview?.totalPharmacies ?? 0}
          </div>
        </div>

        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
            <span>Active vs Suspended</span>
            <CheckCircle2 className="w-3.5 h-3.5 text-[#047857]" />
          </div>
          <div className="text-xl font-bold font-mono-num text-[#047857] mt-1">
            {overview?.activePharmacies ?? 0}
            <span className="text-xs font-medium text-[#B91C1C] ml-2">
              {overview?.suspendedPharmacies ?? 0} susp
            </span>
          </div>
        </div>

        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
            <span>Paid vs Trial</span>
            <Sparkles className="w-3.5 h-3.5 text-[#0F766E]" />
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-1">
            {overview?.paidPharmacies ?? 0}
            <span className="text-xs font-medium text-[#B45309] ml-2">
              {overview?.trialPharmacies ?? 0} trial
            </span>
          </div>
        </div>

        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
            <span>Active Counters</span>
            <Monitor className="w-3.5 h-3.5 text-[#0F766E]" />
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-1">
            {overview?.totalActiveTerminals ?? 0}
          </div>
        </div>

        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
            <span>Invoices (24h)</span>
            <Activity className="w-3.5 h-3.5 text-[#0F766E]" />
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-1">
            {overview?.invoicesLast24h ?? 0}
          </div>
        </div>

        <div className={`border rounded-lg px-3.5 py-2.5 ${complianceTone}`}>
          <div className="flex items-center justify-between text-[11px] uppercase tracking-wider font-semibold">
            <span>Backup Compliance</span>
            <Database className="w-3.5 h-3.5" />
          </div>
          <div className="text-xl font-bold font-mono-num mt-1">
            {compliancePct.toFixed(0)}%
          </div>
        </div>
      </div>

      {/* Filters Bar */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg p-3 flex flex-wrap items-center gap-2 text-xs">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Filter by pharmacy name, @slug, legal entity, email or phone..."
            className="w-full pl-8 pr-3 py-1.5 border border-[#CBD5E1] rounded"
          />
        </div>

        <div className="flex flex-wrap items-center gap-1">
          {(['ALL', 'ACTIVE', 'SUSPENDED'] as const).map((st) => (
            <button
              key={st}
              type="button"
              onClick={() => setStatusFilter(st)}
              className={`px-2.5 py-1 rounded border text-[11px] font-medium cursor-pointer ${
                statusFilter === st
                  ? 'bg-[#0F766E] border-[#0F766E] text-white'
                  : 'bg-[#F8FAFC] border-[#CBD5E1] text-[#334155] hover:bg-white'
              }`}
            >
              {st}
            </button>
          ))}
        </div>

        <select
          value={tierFilter}
          onChange={(e) => setTierFilter(e.target.value as typeof tierFilter)}
          className="px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white text-xs font-medium"
        >
          <option value="ALL">All Plans</option>
          <option value="TRIAL">TRIAL</option>
          <option value="STANDARD">STANDARD</option>
          <option value="PRO">PRO</option>
          <option value="ENTERPRISE">ENTERPRISE</option>
        </select>
      </div>

      {/* Directory + Optional Right Inspector Drawer */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-4 items-start">
        <div
          className={`${
            selectedTenantId ? 'xl:col-span-7' : 'xl:col-span-12'
          } bg-white border border-[#E2E8F0] rounded-lg overflow-hidden`}
        >
          {/* Mobile-First PWA Cards (< md) */}
          <div className="md:hidden divide-y divide-[#E2E8F0] text-xs">
            {filteredTenants.map((tenant) => {
              const isSelected = selectedTenantId === tenant.id;
              return (
                <div
                  key={tenant.id}
                  onClick={() => void loadTenantDetail(tenant.id)}
                  className={`p-3.5 space-y-2 cursor-pointer transition-colors ${
                    isSelected ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <div className="font-semibold text-sm text-[#0F172A] truncate">
                        {tenant.pharmacyName}
                      </div>
                      <div className="text-[11px] font-mono-num text-[#0F766E]">
                        @{tenant.tenantSlug}
                      </div>
                      <div className="text-[11px] text-[#64748B] truncate">{tenant.email}</div>
                    </div>
                    <span
                      className={`shrink-0 px-2 py-0.5 rounded-full text-[10px] font-semibold border ${
                        tenant.status === 'ACTIVE'
                          ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                          : tenant.status === 'TRIAL'
                            ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                            : 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                      }`}
                    >
                      {tenant.status}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5 font-mono-num text-[11px] text-[#334155]">
                    <span className="px-1.5 py-0.5 rounded bg-[#F8FAFC] border border-[#CBD5E1] font-semibold">
                      {tenant.subscriptionTier}
                    </span>
                    <span>
                      Counters {tenant.terminalCount}/{tenant.maxTerminals}
                    </span>
                    <span>·</span>
                    <span>
                      Staff {tenant.userCount}/{tenant.maxStaffSeats}
                    </span>
                    <span>·</span>
                    <span>Bills {tenant.invoiceCount}</span>
                  </div>

                  <div className="flex items-center justify-between pt-1">
                    <span className="text-[11px] font-mono-num text-[#64748B]">
                      {tenant.lastBackupAt
                        ? `Backup ${tenant.lastBackupStatus ?? 'OK'} · ${formatShortDate(tenant.lastBackupAt)}`
                        : 'No snapshot yet'}
                    </span>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        void loadTenantDetail(tenant.id);
                      }}
                      className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[11px] font-medium cursor-pointer"
                    >
                      <SlidersHorizontal className="w-3 h-3 text-[#0F766E]" />
                      <span>Inspect</span>
                    </button>
                  </div>
                </div>
              );
            })}
            {!loading && filteredTenants.length === 0 && (
              <div className="px-4 py-8 text-center text-[#64748B]">
                No pharmacy workspaces match your current filters.
              </div>
            )}
          </div>

          <div className="hidden md:block overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[11px] uppercase tracking-wider text-[#475569]">
                <tr>
                  <th className="px-3.5 py-2.5 font-semibold">Pharmacy Workspace</th>
                  <th className="px-3 py-2.5 font-semibold">Plan & Flags</th>
                  <th className="px-3 py-2.5 font-semibold">Quotas & Usage</th>
                  <th className="px-3 py-2.5 font-semibold">Latest Backup</th>
                  <th className="px-3 py-2.5 font-semibold">Status</th>
                  <th className="px-3.5 py-2.5 font-semibold text-right">Inspect</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {filteredTenants.map((tenant) => {
                  const isSelected = selectedTenantId === tenant.id;
                  return (
                    <tr
                      key={tenant.id}
                      onClick={() => void loadTenantDetail(tenant.id)}
                      className={`cursor-pointer transition-colors ${
                        isSelected ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                      }`}
                    >
                      <td className="px-3.5 py-2.5">
                        <div className="font-semibold text-[#0F172A]">{tenant.pharmacyName}</div>
                        <div className="text-[11px] font-mono-num text-[#0F766E]">@{tenant.tenantSlug}</div>
                        <div className="text-[11px] text-[#64748B] truncate max-w-[220px]">
                          {tenant.email}
                        </div>
                      </td>

                      <td className="px-3 py-2.5">
                        <span className="inline-block font-mono-num text-[11px] font-semibold px-2 py-0.5 rounded bg-[#F8FAFC] border border-[#CBD5E1] text-[#0F172A]">
                          {tenant.subscriptionTier}
                        </span>
                        <div className="mt-1 flex flex-wrap gap-1 text-[10px]">
                          <span
                            className={`px-1.5 py-0.5 rounded border ${
                              tenant.aiScannerEnabled
                                ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                                : 'bg-[#F8FAFC] border-[#E2E8F0] text-[#64748B]'
                            }`}
                          >
                            AI {tenant.aiScannerEnabled ? 'ON' : 'OFF'}
                          </span>
                          <span
                            className={`px-1.5 py-0.5 rounded border ${
                              tenant.multiCloudBackupEnabled
                                ? 'bg-[#EFF6FF] border-[#BFDBFE] text-[#1D4ED8]'
                                : 'bg-[#F8FAFC] border-[#E2E8F0] text-[#64748B]'
                            }`}
                          >
                            Cloud {tenant.multiCloudBackupEnabled ? 'ON' : 'OFF'}
                          </span>
                        </div>
                      </td>

                      <td className="px-3 py-2.5 font-mono-num text-[11px] text-[#334155]">
                        <div>
                          Counters: <strong>{tenant.terminalCount}</strong>/{tenant.maxTerminals} · Staff:{' '}
                          <strong>{tenant.userCount}</strong>/{tenant.maxStaffSeats}
                        </div>
                        <div className="text-[#64748B]">
                          SKUs {tenant.catalogCount} · Bills {tenant.invoiceCount} · Returns {tenant.salesReturnCount}
                        </div>
                        <div className="text-[10px] text-[#64748B]">
                          Seen: {formatShortDate(tenant.lastActiveAt)}
                        </div>
                      </td>

                      <td className="px-3 py-2.5 font-mono-num text-[11px]">
                        {tenant.lastBackupAt ? (
                          <div>
                            <span
                              className={`inline-block px-1.5 py-0.5 rounded text-[10px] font-semibold border ${
                                tenant.lastBackupStatus === 'COMPLETED'
                                  ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                                  : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                              }`}
                            >
                              {tenant.lastBackupStatus ?? 'RECORDED'}
                            </span>
                            <div className="text-[10px] text-[#64748B] mt-0.5">
                              {formatShortDate(tenant.lastBackupAt)}
                            </div>
                          </div>
                        ) : (
                          <span className="text-[#94A3B8]">No snapshot yet</span>
                        )}
                      </td>

                      <td className="px-3 py-2.5">
                        <span
                          className={`inline-block px-2 py-0.5 rounded-full text-[11px] font-semibold border ${
                            tenant.status === 'ACTIVE'
                              ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                              : tenant.status === 'TRIAL'
                                ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                                : 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                          }`}
                        >
                          {tenant.status}
                        </span>
                        {tenant.suspensionReason && tenant.status === 'SUSPENDED' && (
                          <div className="text-[10px] text-[#B91C1C] mt-0.5 max-w-[160px] truncate" title={tenant.suspensionReason}>
                            {tenant.suspensionReason}
                          </div>
                        )}
                      </td>

                      <td className="px-3.5 py-2.5 text-right">
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            void loadTenantDetail(tenant.id);
                          }}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[11px] font-medium cursor-pointer"
                        >
                          <SlidersHorizontal className="w-3 h-3 text-[#0F766E]" />
                          <span>Inspect</span>
                        </button>
                      </td>
                    </tr>
                  );
                })}
                {!loading && filteredTenants.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-4 py-8 text-center text-[#64748B]">
                      No pharmacy workspaces match your current filters.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>

        {/* Right-Side Tenant Detail Inspector Drawer */}
        {selectedTenantId && (
          <div className="xl:col-span-5 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden shadow-sm">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
              <div className="min-w-0">
                <div className="text-sm font-semibold text-[#0F172A] truncate">
                  {detail?.summary.pharmacyName ?? 'Loading workspace...'}
                </div>
                {detail && (
                  <div className="text-[11px] font-mono-num text-[#64748B] truncate">
                    @{detail.summary.tenantSlug} · {detail.summary.legalEntityName} · {detail.summary.phone}
                  </div>
                )}
              </div>
              <button
                type="button"
                onClick={() => {
                  setSelectedTenantId(null);
                  setDetail(null);
                }}
                className="p-1 text-[#64748B] hover:text-[#0F172A] cursor-pointer"
                title="Close Inspector"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {loadingDetail && !detail ? (
              <div className="p-6 text-center text-xs text-[#64748B]">Loading workspace inspector...</div>
            ) : (
              detail && (
                <div className="p-4 space-y-4 text-xs max-h-[80vh] overflow-y-auto">
                  {/* Suspension Warning Banner if Suspended */}
                  {detail.summary.status === 'SUSPENDED' && detail.summary.suspensionReason && (
                    <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C]">
                      <strong>Suspended:</strong> {detail.summary.suspensionReason}
                    </div>
                  )}

                  {/* Quick Governance Action Buttons */}
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    <button
                      type="button"
                      disabled={forcingBackup}
                      onClick={() => void handleForceBackup()}
                      className="inline-flex items-center justify-center gap-1.5 px-2.5 py-2 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] font-medium text-[#0F172A] cursor-pointer"
                    >
                      <HardDriveDownload className="w-3.5 h-3.5 text-[#0F766E]" />
                      <span>{forcingBackup ? 'Snapshotting...' : 'Force Snapshot'}</span>
                    </button>

                    <button
                      type="button"
                      disabled={sendingOtp}
                      onClick={() => void handleSendAdminRecoveryOtp()}
                      className="inline-flex items-center justify-center gap-1.5 px-2.5 py-2 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] font-medium text-[#0F172A] cursor-pointer"
                    >
                      <Mail className="w-3.5 h-3.5 text-[#0F766E]" />
                      <span>{sendingOtp ? 'Sending...' : 'Send Admin OTP'}</span>
                    </button>

                    {detail.summary.status === 'SUSPENDED' ? (
                      <button
                        type="button"
                        disabled={updatingStatus}
                        onClick={() => void handleReactivateTenant(detail.summary)}
                        className="inline-flex items-center justify-center gap-1.5 px-2.5 py-2 rounded bg-[#047857] hover:bg-[#065F46] text-white font-semibold cursor-pointer"
                      >
                        <CheckCircle2 className="w-3.5 h-3.5" />
                        <span>Activate Workspace</span>
                      </button>
                    ) : (
                      <button
                        type="button"
                        disabled={updatingStatus}
                        onClick={() => {
                          setSuspendModalTenant(detail.summary);
                          setSuspendReason('');
                        }}
                        className="inline-flex items-center justify-center gap-1.5 px-2.5 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] hover:bg-[#FEE2E2] text-[#B91C1C] font-semibold cursor-pointer"
                      >
                        <Ban className="w-3.5 h-3.5" />
                        <span>Suspend Workspace</span>
                      </button>
                    )}
                  </div>

                  {/* Quotas, Tier & Feature Flags Form */}
                  <form
                    onSubmit={handleSaveControls}
                    className="border border-[#E2E8F0] rounded-lg p-3 bg-[#F8FAFC] space-y-2.5"
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-semibold text-[#0F172A] flex items-center gap-1.5">
                        <SlidersHorizontal className="w-3.5 h-3.5 text-[#0F766E]" />
                        Plan, Trial, Quotas & Feature Flags
                      </span>
                      <button
                        type="submit"
                        disabled={savingControls}
                        className="px-2.5 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-[11px] font-semibold cursor-pointer"
                      >
                        {savingControls ? 'Saving...' : 'Save Controls'}
                      </button>
                    </div>

                    <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                      <div>
                        <label className="block text-[10px] font-medium text-[#475569] mb-0.5">Tier</label>
                        <select
                          value={ctrlTier}
                          onChange={(e) => setCtrlTier(e.target.value)}
                          className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num"
                        >
                          <option value="TRIAL">TRIAL</option>
                          <option value="STANDARD">STANDARD</option>
                          <option value="PRO">PRO</option>
                          <option value="ENTERPRISE">ENTERPRISE</option>
                        </select>
                      </div>
                      <div>
                        <label className="block text-[10px] font-medium text-[#475569] mb-0.5">Trial Expiry</label>
                        <input
                          type="date"
                          value={ctrlTrialDate}
                          onChange={(e) => setCtrlTrialDate(e.target.value)}
                          className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num"
                        />
                      </div>
                      <div>
                        <label className="block text-[10px] font-medium text-[#475569] mb-0.5">Max Counters</label>
                        <input
                          type="number"
                          min={1}
                          max={200}
                          value={ctrlMaxTerminals}
                          onChange={(e) => setCtrlMaxTerminals(Number(e.target.value))}
                          className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num"
                        />
                      </div>
                      <div>
                        <label className="block text-[10px] font-medium text-[#475569] mb-0.5">Max Staff</label>
                        <input
                          type="number"
                          min={1}
                          max={500}
                          value={ctrlMaxStaffSeats}
                          onChange={(e) => setCtrlMaxStaffSeats(Number(e.target.value))}
                          className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num"
                        />
                      </div>
                    </div>

                    <div className="flex flex-wrap gap-4 pt-1">
                      <label className="inline-flex items-center gap-1.5 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={ctrlAiEnabled}
                          onChange={(e) => setCtrlAiEnabled(e.target.checked)}
                          className="accent-[#0F766E]"
                        />
                        <span>AI Invoice Scanner Allowed</span>
                      </label>
                      <label className="inline-flex items-center gap-1.5 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={ctrlMultiCloudEnabled}
                          onChange={(e) => setCtrlMultiCloudEnabled(e.target.checked)}
                          className="accent-[#0F766E]"
                        />
                        <span>Multi-Cloud Replication Allowed</span>
                      </label>
                    </div>
                  </form>

                  {/* Non-PII Usage Telemetry */}
                  <div className="grid grid-cols-4 gap-2 text-center">
                    <div className="border border-[#E2E8F0] rounded p-2">
                      <div className="text-[10px] text-[#64748B]">Staff Active</div>
                      <div className="font-mono-num font-bold text-[#0F172A]">
                        {detail.activeStaffCount}/{detail.totalStaffCount}
                      </div>
                    </div>
                    <div className="border border-[#E2E8F0] rounded p-2">
                      <div className="text-[10px] text-[#64748B]">Catalog SKUs</div>
                      <div className="font-mono-num font-bold text-[#0F172A]">{detail.catalogCount}</div>
                    </div>
                    <div className="border border-[#E2E8F0] rounded p-2">
                      <div className="text-[10px] text-[#64748B]">Bills</div>
                      <div className="font-mono-num font-bold text-[#0F172A]">{detail.totalInvoices}</div>
                    </div>
                    <div className="border border-[#E2E8F0] rounded p-2">
                      <div className="text-[10px] text-[#64748B]">Returns</div>
                      <div className="font-mono-num font-bold text-[#0F172A]">{detail.totalSalesReturns}</div>
                    </div>
                  </div>

                  {/* Registered Terminals */}
                  <div>
                    <div className="text-[11px] font-semibold uppercase tracking-wider text-[#475569] mb-1.5 flex items-center gap-1.5">
                      <Server className="w-3.5 h-3.5 text-[#0F766E]" />
                      Registered Counters ({detail.terminals.length} / {detail.summary.maxTerminals})
                    </div>
                    <div className="divide-y divide-[#E2E8F0] border border-[#E2E8F0] rounded">
                      {detail.terminals.map((term) => (
                        <div key={term.id} className="px-2.5 py-1.5 flex items-center justify-between">
                          <div>
                            <span className="font-semibold text-[#0F172A]">{term.displayName}</span>
                            <span className="ml-1.5 font-mono-num text-[10px] text-[#64748B]">
                              {term.code} · {term.terminalType}
                            </span>
                          </div>
                          <span
                            className={`text-[10px] px-1.5 py-0.5 rounded border ${
                              term.active
                                ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                                : 'bg-[#F8FAFC] border-[#CBD5E1] text-[#64748B]'
                            }`}
                          >
                            {term.active ? 'ACTIVE' : 'DISABLED'}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>

                  {/* Backup Replication History */}
                  <div>
                    <div className="text-[11px] font-semibold uppercase tracking-wider text-[#475569] mb-1.5 flex items-center gap-1.5">
                      <Cloud className="w-3.5 h-3.5 text-[#0F766E]" />
                      Recent Encrypted Snapshots ({detail.backups.length})
                    </div>
                    <div className="space-y-1.5">
                      {detail.backups.slice(0, 6).map((bk) => (
                        <div key={bk.id} className="border border-[#E2E8F0] rounded p-2 space-y-1">
                          <div className="flex items-center justify-between gap-2">
                            <span className="font-mono-num font-semibold text-[#0F172A] truncate">
                              {bk.filename}
                            </span>
                            <span className="font-mono-num text-[10px] text-[#64748B] shrink-0">
                              {formatBytes(bk.fileSizeBytes)} · {formatShortDate(bk.createdAt)}
                            </span>
                          </div>
                          <div className="flex flex-wrap items-center gap-1 text-[10px] font-mono-num">
                            <span className="px-1.5 py-0.5 rounded bg-[#ECFDF5] border border-[#A7F3D0] text-[#047857]">
                              LOCAL: {bk.localStatus}
                            </span>
                            <span className="px-1.5 py-0.5 rounded bg-[#F8FAFC] border border-[#E2E8F0] text-[#475569]">
                              R2: {bk.r2Status}
                            </span>
                            <span className="px-1.5 py-0.5 rounded bg-[#F8FAFC] border border-[#E2E8F0] text-[#475569]">
                              B2: {bk.b2Status}
                            </span>
                            <span className="px-1.5 py-0.5 rounded bg-[#F8FAFC] border border-[#E2E8F0] text-[#475569]">
                              S3: {bk.s3Status}
                            </span>
                            <span className="ml-auto text-[#64748B]">{bk.triggeredBy}</span>
                          </div>
                        </div>
                      ))}
                      {detail.backups.length === 0 && (
                        <div className="text-[#64748B] border border-[#E2E8F0] rounded p-3 text-center">
                          No encrypted backups recorded yet.
                        </div>
                      )}
                    </div>
                  </div>

                  {/* Governance Audit Events (Zero PII) */}
                  <div>
                    <div className="text-[11px] font-semibold uppercase tracking-wider text-[#475569] mb-1.5 flex items-center gap-1.5">
                      <KeyRound className="w-3.5 h-3.5 text-[#0F766E]" />
                      Platform & Workspace Security Events ({detail.platformAuditEvents.length})
                    </div>
                    <div className="divide-y divide-[#E2E8F0] border border-[#E2E8F0] rounded">
                      {detail.platformAuditEvents.slice(0, 8).map((ev) => (
                        <div key={ev.id} className="p-2">
                          <div className="flex items-center justify-between text-[10px] font-mono-num text-[#64748B]">
                            <span className="font-semibold text-[#0F766E]">{ev.actionType}</span>
                            <span>{formatShortDate(ev.createdAt)}</span>
                          </div>
                          <div className="text-[11px] text-[#0F172A] mt-0.5">{ev.summary}</div>
                          <div className="text-[10px] text-[#64748B]">Actor: @{ev.actorUsername}</div>
                        </div>
                      ))}
                      {detail.platformAuditEvents.length === 0 && (
                        <div className="p-3 text-center text-[#64748B]">No recent platform governance events.</div>
                      )}
                    </div>
                  </div>
                </div>
              )
            )}
          </div>
        )}
      </div>

      {/* Mandatory Reason Suspension Modal */}
      {suspendModalTenant && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/60 flex items-center justify-center p-4">
          <form
            onSubmit={handleConfirmSuspend}
            className="bg-white rounded-lg border border-[#FECACA] shadow-xl w-full max-w-md overflow-hidden"
          >
            <div className="px-4 py-3 border-b border-[#FECACA] bg-[#FEF2F2] flex items-center justify-between">
              <div className="flex items-center gap-2 text-[#B91C1C]">
                <ShieldAlert className="w-4 h-4" />
                <h3 className="text-sm font-semibold">
                  Suspend Workspace · @{suspendModalTenant.tenantSlug}
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setSuspendModalTenant(null)}
                className="text-[#B91C1C] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-4 space-y-3 text-xs">
              <p className="text-[#475569]">
                Suspending <strong>{suspendModalTenant.pharmacyName}</strong> immediately blocks login and active JWT requests for all operators in this workspace. An audit reason is mandatory.
              </p>
              <div>
                <label className="block font-semibold text-[#0F172A] mb-1">
                  Suspension Reason *
                </label>
                <textarea
                  rows={3}
                  required
                  value={suspendReason}
                  onChange={(e) => setSuspendReason(e.target.value)}
                  placeholder="e.g., Subscription overdue past grace period or compliance hold"
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
            </div>
            <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setSuspendModalTenant(null)}
                className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white text-xs font-medium cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={updatingStatus || !suspendReason.trim()}
                className="px-3 py-1.5 rounded bg-[#B91C1C] hover:bg-[#991B1B] disabled:opacity-60 text-white text-xs font-semibold cursor-pointer"
              >
                {updatingStatus ? 'Suspending...' : 'Confirm Suspension'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
