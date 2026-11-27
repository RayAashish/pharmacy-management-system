import React, { useEffect, useMemo, useState } from 'react';
import {
  Building2,
  CheckCircle2,
  DatabaseBackup,
  RefreshCw,
  Search,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';
import { pharmaApi } from '../services/pharmaApi';
import { PlatformTenantSummaryDto } from '../types';

const TIERS = ['TRIAL', 'STANDARD', 'PRO', 'ENTERPRISE'] as const;

export const PlatformAdminView: React.FC = () => {
  const [tenants, setTenants] = useState<PlatformTenantSummaryDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [busyTenantId, setBusyTenantId] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'SUSPENDED'>('ALL');
  const [message, setMessage] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const loadTenants = async () => {
    setLoading(true);
    try {
      const data = await pharmaApi.listPlatformTenants();
      setTenants(data);
    } catch (err) {
      setMessage({
        type: 'err',
        text: err instanceof Error ? err.message : 'Failed to load onboarded pharmacy tenants',
      });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadTenants();
  }, []);

  const filteredTenants = useMemo(() => {
    const q = query.trim().toLowerCase();
    return tenants.filter((t) => {
      if (statusFilter !== 'ALL' && t.status !== statusFilter) {
        return false;
      }
      if (!q) return true;
      return (
        t.pharmacyName.toLowerCase().includes(q) ||
        t.tenantSlug.toLowerCase().includes(q) ||
        t.email.toLowerCase().includes(q) ||
        t.phone.toLowerCase().includes(q)
      );
    });
  }, [tenants, query, statusFilter]);

  const metrics = useMemo(() => {
    return tenants.reduce(
      (acc, t) => {
        acc.total += 1;
        if (t.status === 'ACTIVE') acc.active += 1;
        else acc.suspended += 1;
        acc.terminals += t.terminalCount;
        acc.invoices += t.invoiceCount;
        return acc;
      },
      { total: 0, active: 0, suspended: 0, terminals: 0, invoices: 0 }
    );
  }, [tenants]);

  const handleToggleStatus = async (tenant: PlatformTenantSummaryDto) => {
    const nextStatus = tenant.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    setBusyTenantId(tenant.id);
    setMessage(null);
    try {
      const updated = await pharmaApi.updateTenantStatus(tenant.id, nextStatus);
      setTenants((prev) => prev.map((row) => (row.id === tenant.id ? updated : row)));
      setMessage({
        type: 'ok',
        text: `${updated.pharmacyName} (@${updated.tenantSlug}) is now ${updated.status}.`,
      });
    } catch (err) {
      setMessage({
        type: 'err',
        text: err instanceof Error ? err.message : 'Failed to update tenant status',
      });
    } finally {
      setBusyTenantId(null);
    }
  };

  const handleTierChange = async (tenant: PlatformTenantSummaryDto, nextTier: string) => {
    if (nextTier === tenant.subscriptionTier) return;
    setBusyTenantId(tenant.id);
    setMessage(null);
    try {
      const updated = await pharmaApi.updateTenantTier(tenant.id, nextTier);
      setTenants((prev) => prev.map((row) => (row.id === tenant.id ? updated : row)));
      setMessage({
        type: 'ok',
        text: `${updated.pharmacyName} upgraded/set to ${updated.subscriptionTier} tier.`,
      });
    } catch (err) {
      setMessage({
        type: 'err',
        text: err instanceof Error ? err.message : 'Failed to update subscription tier',
      });
    } finally {
      setBusyTenantId(null);
    }
  };

  return (
    <div className="p-4 lg:p-6 space-y-5 max-w-[1440px] mx-auto">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-teal-50 text-[#0F766E] border border-teal-200 text-xs font-semibold">
              <ShieldCheck className="w-3.5 h-3.5" />
              SaaS Control Plane
            </span>
            <h1 className="text-lg font-bold text-[#0F172A]">Onboarded Pharmacies & Health</h1>
          </div>
          <p className="text-xs text-[#64748B] mt-0.5">
            Zero-trust platform overview — aggregate tenant telemetry, subscription tiers, and backup readiness only (patient & prescription logs isolated).
          </p>
        </div>

        <button
          onClick={() => void loadTenants()}
          disabled={loading}
          className="px-3 py-1.5 rounded-md border border-[#E2E8F0] bg-white hover:bg-slate-50 text-xs font-semibold text-[#0F172A] inline-flex items-center gap-1.5"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
          Refresh Tenants
        </button>
      </div>

      {message && (
        <div
          className={`px-3 py-2 rounded-md border text-xs font-medium flex items-center gap-2 ${
            message.type === 'ok'
              ? 'bg-emerald-50 border-emerald-200 text-[#047857]'
              : 'bg-red-50 border-red-200 text-[#B91C1C]'
          }`}
        >
          {message.type === 'ok' ? (
            <CheckCircle2 className="w-4 h-4 shrink-0" />
          ) : (
            <ShieldAlert className="w-4 h-4 shrink-0" />
          )}
          <span>{message.text}</span>
        </div>
      )}

      {/* Compact Metrics Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64748B]">
            Total Pharmacies
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-0.5">
            {metrics.total}
          </div>
        </div>
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64748B]">
            Active
          </div>
          <div className="text-xl font-bold font-mono-num text-[#047857] mt-0.5">
            {metrics.active}
          </div>
        </div>
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64748B]">
            Suspended
          </div>
          <div className="text-xl font-bold font-mono-num text-[#B91C1C] mt-0.5">
            {metrics.suspended}
          </div>
        </div>
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64748B]">
            POS Terminals
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-0.5">
            {metrics.terminals}
          </div>
        </div>
        <div className="bg-white border border-[#E2E8F0] rounded-lg px-3.5 py-2.5 col-span-2 sm:col-span-1">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64748B]">
            Total Invoices
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F766E] mt-0.5">
            {metrics.invoices}
          </div>
        </div>
      </div>

      {/* Filters + Table */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] flex flex-wrap items-center justify-between gap-3">
          <div className="relative flex-1 min-w-[220px] max-w-sm">
            <Search className="w-4 h-4 text-[#64748B] absolute left-2.5 top-2" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search pharmacy name, @slug, email, phone..."
              className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#E2E8F0] rounded-md focus:outline-none focus:ring-2 focus:ring-[#0F766E]/20 focus:border-[#0F766E]"
            />
          </div>

          <div className="flex items-center gap-1.5 text-xs">
            {(['ALL', 'ACTIVE', 'SUSPENDED'] as const).map((status) => (
              <button
                key={status}
                onClick={() => setStatusFilter(status)}
                className={`px-2.5 py-1 rounded font-semibold border ${
                  statusFilter === status
                    ? 'bg-[#0F766E] text-white border-[#0F766E]'
                    : 'bg-white text-[#475569] border-[#E2E8F0] hover:bg-slate-50'
                }`}
              >
                {status}
              </button>
            ))}
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[#475569] uppercase text-[11px] tracking-wider">
                <th className="py-2.5 px-4 font-semibold">Pharmacy & Slug</th>
                <th className="py-2.5 px-3 font-semibold">Contact</th>
                <th className="py-2.5 px-3 font-semibold">Tier</th>
                <th className="py-2.5 px-3 font-semibold text-right">Counters</th>
                <th className="py-2.5 px-3 font-semibold text-right">Staff</th>
                <th className="py-2.5 px-3 font-semibold text-right">Bills</th>
                <th className="py-2.5 px-3 font-semibold">Last Snapshot</th>
                <th className="py-2.5 px-3 font-semibold">Status</th>
                <th className="py-2.5 px-4 font-semibold text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0]">
              {loading && filteredTenants.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-[#64748B]">
                    Loading pharmacy workspaces...
                  </td>
                </tr>
              ) : filteredTenants.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-[#64748B]">
                    No tenants match your search filter.
                  </td>
                </tr>
              ) : (
                filteredTenants.map((tenant) => {
                  const isBusy = busyTenantId === tenant.id;
                  const isActive = tenant.status === 'ACTIVE';
                  return (
                    <tr key={tenant.id} className="hover:bg-slate-50/70">
                      <td className="py-2.5 px-4">
                        <div className="flex items-start gap-2">
                          <Building2 className="w-4 h-4 text-[#0F766E] mt-0.5 shrink-0" />
                          <div>
                            <div className="font-semibold text-[#0F172A]">{tenant.pharmacyName}</div>
                            <div className="text-[11px] text-[#64748B]">
                              <span className="font-mono-num text-[#0F766E] font-medium">
                                @{tenant.tenantSlug}
                              </span>
                              {tenant.legalEntityName ? ` · ${tenant.legalEntityName}` : ''}
                            </div>
                          </div>
                        </div>
                      </td>
                      <td className="py-2.5 px-3">
                        <div className="text-[#0F172A]">{tenant.email}</div>
                        <div className="text-[11px] text-[#64748B] font-mono-num">
                          {tenant.phone || '—'}
                        </div>
                      </td>
                      <td className="py-2.5 px-3">
                        <select
                          aria-label={`Tier for ${tenant.tenantSlug}`}
                          value={tenant.subscriptionTier}
                          disabled={isBusy}
                          onChange={(e) => void handleTierChange(tenant, e.target.value)}
                          className="px-2 py-1 rounded border border-[#E2E8F0] bg-white text-xs font-semibold text-[#0F172A] focus:outline-none focus:border-[#0F766E]"
                        >
                          {TIERS.map((tier) => (
                            <option key={tier} value={tier}>
                              {tier}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="py-2.5 px-3 text-right font-mono-num font-semibold text-[#0F172A]">
                        {tenant.terminalCount}
                      </td>
                      <td className="py-2.5 px-3 text-right font-mono-num font-semibold text-[#0F172A]">
                        {tenant.userCount}
                      </td>
                      <td className="py-2.5 px-3 text-right font-mono-num font-semibold text-[#0F172A]">
                        {tenant.invoiceCount}
                      </td>
                      <td className="py-2.5 px-3">
                        {tenant.lastBackupAt ? (
                          <div className="flex items-center gap-1.5">
                            <DatabaseBackup className="w-3.5 h-3.5 text-[#0F766E] shrink-0" />
                            <div>
                              <div className="font-mono-num text-[#0F172A]">
                                {new Date(tenant.lastBackupAt).toLocaleDateString()}
                              </div>
                              <div className="text-[10px] text-[#047857] font-semibold">
                                {tenant.lastBackupStatus ?? 'COMPLETED'}
                              </div>
                            </div>
                          </div>
                        ) : (
                          <span className="text-[#94A3B8]">No backup yet</span>
                        )}
                      </td>
                      <td className="py-2.5 px-3">
                        <span
                          className={`inline-flex items-center px-2 py-0.5 rounded text-[11px] font-semibold border ${
                            isActive
                              ? 'bg-emerald-50 text-[#047857] border-emerald-200'
                              : 'bg-red-50 text-[#B91C1C] border-red-200'
                          }`}
                        >
                          {tenant.status}
                        </span>
                      </td>
                      <td className="py-2.5 px-4 text-right">
                        <button
                          disabled={isBusy}
                          onClick={() => void handleToggleStatus(tenant)}
                          className={`px-2.5 py-1 rounded text-[11px] font-semibold border transition-colors ${
                            isActive
                              ? 'bg-white border-red-200 text-[#B91C1C] hover:bg-red-50'
                              : 'bg-[#0F766E] border-[#0F766E] text-white hover:bg-[#0D9488]'
                          }`}
                        >
                          {isBusy ? 'Saving...' : isActive ? 'Suspend' : 'Activate'}
                        </button>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
