import React, { useCallback, useEffect, useState } from 'react';
import {
  Ban,
  Download,
  FileSpreadsheet,
  History,
  Plus,
  Printer,
  RotateCcw,
  Search,
  ShieldAlert,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  AuditActionType,
  AuditLogDto,
  BillStatus,
  ControlledDrugEntryDto,
  DrugSchedule,
  SalesBillDto,
  SalesReturnDto,
  StoreSettingsDto,
  UserRole,
} from '../types';
import { ReceiptPreviewModal } from './ReceiptPreviewModal';
import { ReturnReceiptModal } from './ReturnReceiptModal';
import { SalesReturnModal } from './SalesReturnModal';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney, formatScheduleBadge } from '../utils/formatters';

interface SalesComplianceViewProps {
  storeSettings: StoreSettingsDto;
  userRole: UserRole;
  onReturnCompleted?: () => void;
}

export const SalesComplianceView: React.FC<SalesComplianceViewProps> = ({
  storeSettings,
  userRole,
  onReturnCompleted,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';
  const canSupervise = userRole === 'ADMIN' || userRole === 'PHARMACIST';

  const [tab, setTab] = useState<'invoices' | 'returns' | 'controlled' | 'audit'>('invoices');
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  // Invoices state
  const [billSearch, setBillSearch] = useState('');
  const [billStatus, setBillStatus] = useState<BillStatus | ''>('');
  const [bills, setBills] = useState<SalesBillDto[]>([]);
  const [previewBill, setPreviewBill] = useState<SalesBillDto | null>(null);
  const [voidTarget, setVoidTarget] = useState<SalesBillDto | null>(null);
  const [voidReason, setVoidReason] = useState('');

  // Returns state
  const [returnSearch, setReturnSearch] = useState('');
  const [returns, setReturns] = useState<SalesReturnDto[]>([]);
  const [returnModalTarget, setReturnModalTarget] = useState<{ open: boolean; bill: SalesBillDto | null }>({
    open: false,
    bill: null,
  });
  const [previewReturn, setPreviewReturn] = useState<SalesReturnDto | null>(null);

  // Controlled Register state
  const [ctrlSearch, setCtrlSearch] = useState('');
  const [ctrlSchedule, setCtrlSchedule] = useState<DrugSchedule | ''>('');
  const [ctrlStatus, setCtrlStatus] = useState('');
  const [ctrlEntries, setCtrlEntries] = useState<ControlledDrugEntryDto[]>([]);

  // Audit Trail state
  const [auditSearch, setAuditSearch] = useState('');
  const [auditType, setAuditType] = useState<AuditActionType | ''>('');
  const [auditLogs, setAuditLogs] = useState<AuditLogDto[]>([]);
  const [expandedAuditId, setExpandedAuditId] = useState<number | null>(null);

  const loadBills = useCallback(async (silent = false) => {
    try {
      const list = await pharmaApi.searchBills(billStatus, billSearch.trim());
      setBills(list);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load sales history',
        });
      }
    }
  }, [billStatus, billSearch]);

  const loadReturns = useCallback(async (silent = false) => {
    try {
      const list = await pharmaApi.listSalesReturns(returnSearch.trim());
      setReturns(list);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load sales returns',
        });
      }
    }
  }, [returnSearch]);

  const loadControlled = useCallback(async (silent = false) => {
    try {
      const list = await pharmaApi.searchControlledRegister(
        ctrlSearch.trim(),
        ctrlSchedule,
        ctrlStatus
      );
      setCtrlEntries(list);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load controlled register',
        });
      }
    }
  }, [ctrlSearch, ctrlSchedule, ctrlStatus]);

  const loadAudit = useCallback(async (silent = false) => {
    if (!canSupervise) return;
    try {
      const list = await pharmaApi.listAuditLogs(auditType, auditSearch.trim());
      setAuditLogs(list);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load audit logs',
        });
      }
    }
  }, [canSupervise, auditType, auditSearch]);

  useEffect(() => {
    const run = (silent: boolean) => {
      if (tab === 'invoices') void loadBills(silent);
      else if (tab === 'returns') void loadReturns(silent);
      else if (tab === 'controlled') void loadControlled(silent);
      else void loadAudit(silent);
    };
    run(false);
    return subscribeRealtime(['SALES', 'POS', 'CUSTOMERS', 'BACKUPS', 'SETTINGS', 'RECONNECTED'], () => {
      run(true);
    });
  }, [tab, loadBills, loadReturns, loadControlled, loadAudit]);

  const handleVoidSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!voidTarget || voidReason.trim().length < 3) return;
    try {
      const voided = await pharmaApi.voidBill(voidTarget.id, voidReason.trim());
      setFeedback({
        kind: 'success',
        text: `Voided ${voided.invoiceNumber}. Stock batches restored transactionally.`,
      });
      setVoidTarget(null);
      setVoidReason('');
      await loadBills();
      onReturnCompleted?.();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to void invoice',
      });
    }
  };

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-3">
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

      {/* Sub-Tabs */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg px-3 py-2 flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            onClick={() => setTab('invoices')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-medium cursor-pointer ${
              tab === 'invoices'
                ? 'bg-[#0F766E] text-white'
                : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <FileSpreadsheet className="w-3.5 h-3.5" />
            <span>Sales History</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('returns')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-medium cursor-pointer ${
              tab === 'returns'
                ? 'bg-[#0F766E] text-white'
                : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Sales Returns & Credit Notes</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('controlled')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-medium cursor-pointer ${
              tab === 'controlled'
                ? 'bg-[#0F766E] text-white'
                : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <ShieldAlert className="w-3.5 h-3.5" />
            <span>Controlled Drug Register</span>
          </button>
          {canSupervise && (
            <button
              type="button"
              onClick={() => setTab('audit')}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-medium cursor-pointer ${
                tab === 'audit'
                  ? 'bg-[#0F766E] text-white'
                  : 'text-[#475569] hover:bg-[#F8FAFC]'
              }`}
            >
              <History className="w-3.5 h-3.5" />
              <span>Immutable Audit Trail</span>
            </button>
          )}
        </div>
      </div>

      {/* TAB 1: SALES INVOICES */}
      {tab === 'invoices' && (
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center gap-2">
            <div className="relative flex-1 min-w-[200px] max-w-sm">
              <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
              <input
                type="text"
                value={billSearch}
                onChange={(e) => setBillSearch(e.target.value)}
                placeholder="Search invoice #, patient, phone, counter..."
                className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <select
              value={billStatus}
              onChange={(e) => setBillStatus(e.target.value as BillStatus | '')}
              className="px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white"
            >
              <option value="">All Finalized & Voided</option>
              <option value="FINALIZED">Finalized Only</option>
              <option value="VOIDED">Voided Only</option>
            </select>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                  <th className="py-2 px-3">Invoice #</th>
                  <th className="py-2 px-2">Date / BS</th>
                  <th className="py-2 px-2">Customer / Patient</th>
                  <th className="py-2 px-2">Counter / Staff</th>
                  <th className="py-2 px-2 text-right">Items</th>
                  <th className="py-2 px-2 text-right">Grand Total</th>
                  <th className="py-2 px-2">Status</th>
                  <th className="py-2 px-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {bills.map((b) => {
                  const dt = formatDualDate(b.finalizedAt ?? b.createdAt, storeSettings.calendarMode);
                  const hasReturnable = b.items.some((i) => i.remainingReturnableBaseUnits > 0);
                  const hasReturned = b.items.some((i) => i.returnedBaseUnits > 0);
                  return (
                    <tr key={b.id} className="hover:bg-[#F8FAFC]">
                      <td className="py-2.5 px-3 font-mono-num font-semibold text-[#0F172A]">
                        <div>{b.invoiceNumber}</div>
                        {hasReturned && (
                          <div className="text-[10px] font-sans font-medium text-[#B45309]">
                            Partial/Full Returns Recorded
                          </div>
                        )}
                      </td>
                      <td className="py-2.5 px-2 font-mono-num text-[#475569]">
                        <div>{dt.primary}</div>
                        {dt.bs && <div className="text-[10px] text-[#64748B]">{dt.bs}</div>}
                      </td>
                      <td className="py-2.5 px-2">
                        <div className="font-medium text-[#0F172A]">{b.customerName}</div>
                        {b.customerPhone && (
                          <div className="font-mono-num text-[10px] text-[#64748B]">{b.customerPhone}</div>
                        )}
                      </td>
                      <td className="py-2.5 px-2 font-mono-num text-[#475569]">
                        {b.terminalDisplayName || b.terminalCode} · {b.cashierUsername}
                      </td>
                      <td className="py-2.5 px-2 text-right font-mono-num">{b.items.length}</td>
                      <td className="py-2.5 px-2 text-right font-mono-num font-semibold text-[#0F172A]">
                        {formatMoney(b.grandTotal, currency)}
                      </td>
                      <td className="py-2.5 px-2">
                        <span
                          className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold ${
                            b.status === 'VOIDED'
                              ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                              : 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                          }`}
                        >
                          {b.status}
                        </span>
                      </td>
                      <td className="py-2.5 px-3 text-right whitespace-nowrap space-x-1.5">
                        <button
                          type="button"
                          onClick={() => setPreviewBill(b)}
                          className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Printer className="w-3 h-3 text-[#0F766E]" />
                          <span>Receipt</span>
                        </button>
                        {b.status === 'FINALIZED' && hasReturnable && (
                          <button
                            type="button"
                            onClick={() => setReturnModalTarget({ open: true, bill: b })}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-amber-300 bg-amber-50 hover:bg-amber-100 text-[11px] font-medium text-[#B45309] cursor-pointer"
                          >
                            <RotateCcw className="w-3 h-3" />
                            <span>Return</span>
                          </button>
                        )}
                        {canSupervise && b.status === 'FINALIZED' && !hasReturned && (
                          <button
                            type="button"
                            onClick={() => setVoidTarget(b)}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#FECACA] bg-white hover:bg-[#FEF2F2] text-[11px] font-medium text-[#B91C1C] cursor-pointer"
                          >
                            <Ban className="w-3 h-3" />
                            <span>Void</span>
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 2: SALES RETURNS & CREDIT NOTES */}
      {tab === 'returns' && (
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
            <div className="relative flex-1 min-w-[200px] max-w-sm">
              <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
              <input
                type="text"
                value={returnSearch}
                onChange={(e) => setReturnSearch(e.target.value)}
                placeholder="Search SRN #, original invoice #, patient, counter..."
                className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <button
              type="button"
              onClick={() => setReturnModalTarget({ open: true, bill: null })}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Walk-In / Unbilled Return</span>
            </button>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                  <th className="py-2 px-3">Return #</th>
                  <th className="py-2 px-2">Original Invoice</th>
                  <th className="py-2 px-2">Customer & Reason</th>
                  <th className="py-2 px-2">Items & Stock Disposition</th>
                  <th className="py-2 px-2">Counter / Staff</th>
                  <th className="py-2 px-2 text-right">Net Refund</th>
                  <th className="py-2 px-3 text-right">Slip</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {returns.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="py-8 text-center text-[#64748B]">
                      No sales returns recorded yet. Click <strong>Return</strong> on a finalized invoice or use <strong>Walk-In / Unbilled Return</strong>.
                    </td>
                  </tr>
                ) : (
                  returns.map((ret) => {
                    const dt = formatDualDate(ret.createdAt, storeSettings.calendarMode);
                    return (
                      <tr key={ret.id} className="hover:bg-[#F8FAFC]">
                        <td className="py-2.5 px-3 font-mono-num">
                          <div className="font-semibold text-[#0F766E]">{ret.returnNumber}</div>
                          <div className="text-[10px] text-[#64748B]">{dt.primary}</div>
                        </td>
                        <td className="py-2.5 px-2 font-mono-num text-[#0F172A]">
                          {ret.originalInvoiceNumber ?? 'Walk-in'}
                        </td>
                        <td className="py-2.5 px-2">
                          <div className="font-medium text-[#0F172A]">{ret.customerName}</div>
                          <div className="text-[10px] text-[#475569]">{ret.returnReason}</div>
                        </td>
                        <td className="py-2.5 px-2 space-y-1">
                          {ret.items.map((item) => (
                            <div key={item.id} className="flex flex-wrap items-center gap-1.5">
                              <span className="font-medium text-[#0F172A]">
                                {item.brandName} ({item.unitsDisplay})
                              </span>
                              <span
                                className={`px-1.5 py-0.5 rounded border text-[9px] font-semibold ${
                                  item.stockDisposition === 'RESELLABLE_TO_BATCH'
                                    ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                    : 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                                }`}
                              >
                                {item.stockDisposition === 'RESELLABLE_TO_BATCH'
                                  ? 'Restored'
                                  : item.stockDisposition.replace('QUARANTINE_', 'Quarantine ')}
                              </span>
                            </div>
                          ))}
                        </td>
                        <td className="py-2.5 px-2 font-mono-num text-[#475569]">
                          {ret.terminalDisplayName} · {ret.processedByUsername}
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num">
                          <div className="font-semibold text-[#0F172A]">
                            {formatMoney(ret.netRefundAmount, currency)}
                          </div>
                          <div className="text-[10px] text-[#64748B]">
                            {ret.refundMode.replace(/_/g, ' ')}
                          </div>
                        </td>
                        <td className="py-2.5 px-3 text-right">
                          <button
                            type="button"
                            onClick={() => setPreviewReturn(ret)}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                          >
                            <Printer className="w-3 h-3 text-[#0F766E]" />
                            <span>Print Slip</span>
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
      )}

      {/* TAB 3: CONTROLLED DRUG REGISTER */}
      {tab === 'controlled' && (
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2 flex-1">
              <div className="relative min-w-[200px] max-w-sm flex-1">
                <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
                <input
                  type="text"
                  value={ctrlSearch}
                  onChange={(e) => setCtrlSearch(e.target.value)}
                  placeholder="Search patient, prescriber, reg #, drug, invoice..."
                  className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <select
                value={ctrlSchedule}
                onChange={(e) => setCtrlSchedule(e.target.value as DrugSchedule | '')}
                className="px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white"
              >
                <option value="">All Schedules</option>
                <option value="CONTROLLED_PSYCHOTROPIC">Psychotropic</option>
                <option value="CONTROLLED_NARCOTIC">Narcotic</option>
              </select>
              <select
                value={ctrlStatus}
                onChange={(e) => setCtrlStatus(e.target.value)}
                className="px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white"
              >
                <option value="">All Status</option>
                <option value="DISPENSED">Dispensed</option>
                <option value="RETURNED">Returned</option>
                <option value="VOIDED">Voided</option>
              </select>
            </div>

            <button
              type="button"
              onClick={() =>
                void pharmaApi.exportControlledRegisterCsv(ctrlSearch.trim(), ctrlSchedule, ctrlStatus)
              }
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
            >
              <Download className="w-3.5 h-3.5" />
              <span>Export CSV</span>
            </button>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                  <th className="py-2 px-3">Date / Ref #</th>
                  <th className="py-2 px-2">Controlled Medicine</th>
                  <th className="py-2 px-2">Batch / Qty</th>
                  <th className="py-2 px-2">Patient Identification</th>
                  <th className="py-2 px-2">Prescriber & Reg.</th>
                  <th className="py-2 px-2">Staff</th>
                  <th className="py-2 px-3">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {ctrlEntries.map((c) => {
                  const badge = formatScheduleBadge(c.drugSchedule);
                  const dt = formatDualDate(c.dispensedAt, storeSettings.calendarMode);
                  return (
                    <tr key={c.id} className="hover:bg-[#F8FAFC]">
                      <td className="py-2.5 px-3 font-mono-num">
                        <div className="font-semibold text-[#0F172A]">{c.invoiceNumber}</div>
                        <div className="text-[10px] text-[#64748B]">{dt.primary}</div>
                      </td>
                      <td className="py-2.5 px-2">
                        <div className="flex items-center gap-1.5">
                          <span className="font-semibold text-[#0F172A]">{c.brandName}</span>
                          <span className={`text-[9px] font-bold px-1 py-0.5 rounded border ${badge.tone}`}>
                            {badge.label}
                          </span>
                        </div>
                        <div className="text-[11px] text-[#475569]">{c.genericSalt}</div>
                      </td>
                      <td className="py-2.5 px-2 font-mono-num">
                        <div>
                          {c.batchNumber} (Exp {c.expiryDate})
                        </div>
                        <div className="font-semibold text-[#0F766E]">
                          {c.unitsDisplay} ({c.quantityDispensedBaseUnits}u)
                        </div>
                      </td>
                      <td className="py-2.5 px-2">
                        <div className="font-medium text-[#0F172A]">
                          {c.patientName} ({c.patientAge}y · {c.patientGender})
                        </div>
                        <div className="text-[11px] text-[#475569]">
                          {c.patientPhone} · {c.patientAddress}
                        </div>
                      </td>
                      <td className="py-2.5 px-2">
                        <div className="font-medium text-[#0F172A]">{c.prescriberName}</div>
                        <div className="font-mono-num text-[11px] text-[#475569]">
                          Reg: {c.prescriberRegNo}
                        </div>
                      </td>
                      <td className="py-2.5 px-2 font-mono-num text-[#475569]">
                        {c.dispensedBy} · {c.terminalCode}
                      </td>
                      <td className="py-2.5 px-3">
                        <span
                          className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold ${
                            c.status === 'VOIDED'
                              ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                              : c.status === 'RETURNED'
                                ? 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                                : 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                          }`}
                        >
                          {c.status}
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 4: IMMUTABLE AUDIT TRAIL */}
      {tab === 'audit' && canSupervise && (
        <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center gap-2">
            <div className="relative flex-1 min-w-[200px] max-w-sm">
              <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
              <input
                type="text"
                value={auditSearch}
                onChange={(e) => setAuditSearch(e.target.value)}
                placeholder="Search audit summary, actor, entity..."
                className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <select
              value={auditType}
              onChange={(e) => setAuditType(e.target.value as AuditActionType | '')}
              className="px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white"
            >
              <option value="">All Actions</option>
              <option value="BILL_FINALIZED">Bill Finalized</option>
              <option value="BILL_VOIDED">Bill Voided</option>
              <option value="SALES_RETURN">Sales Return</option>
              <option value="QUARANTINE_LOGGED">Quarantine Logged</option>
              <option value="SUPPLIER_RETURN">Supplier Return (PRN)</option>
              <option value="CUSTOMER_CREDIT_REPAYMENT">Khata Repayment</option>
              <option value="SHIFT_OPENED">Shift Opened</option>
              <option value="SHIFT_CLOSED">Shift Closed (Z-Report)</option>
              <option value="TERMINAL_UPDATED">Terminal Updated</option>
              <option value="STOCK_ADJUSTED">Stock Adjusted</option>
              <option value="PURCHASE_ADDED">Purchase Added</option>
              <option value="SETTINGS_UPDATED">Settings Updated</option>
              <option value="BACKUP_CREATED">Backup Created</option>
              <option value="BACKUP_RESTORED">Backup Restored</option>
            </select>
          </div>

          <div className="divide-y divide-[#E2E8F0]">
            {auditLogs.map((log) => {
              const expanded = expandedAuditId === log.id;
              const dt = formatDualDate(log.createdAt, storeSettings.calendarMode);
              return (
                <div key={log.id} className="p-3 hover:bg-[#F8FAFC] text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono-num text-[10px] font-semibold px-1.5 py-0.5 rounded border border-[#CBD5E1] bg-white text-[#0F172A]">
                        {log.actionType}
                      </span>
                      <span className="font-medium text-[#0F172A]">{log.summary}</span>
                    </div>
                    <div className="flex items-center gap-3 font-mono-num text-[11px] text-[#64748B]">
                      <span>
                        {log.actorUsername} @ {log.terminalCode}
                      </span>
                      <span>{dt.primary}</span>
                      {(log.beforeState != null || log.afterState != null) && (
                        <button
                          type="button"
                          onClick={() => setExpandedAuditId(expanded ? null : log.id)}
                          className="text-[#0F766E] font-sans font-medium hover:underline cursor-pointer"
                        >
                          {expanded ? 'Hide JSON' : 'Diff'}
                        </button>
                      )}
                    </div>
                  </div>
                  {expanded && (
                    <div className="mt-2 grid grid-cols-1 md:grid-cols-2 gap-2 font-mono-num text-[11px]">
                      <div className="p-2 rounded border border-[#E2E8F0] bg-[#F8FAFC] overflow-auto max-h-48">
                        <div className="text-[10px] font-semibold text-[#64748B] mb-1">BEFORE STATE</div>
                        <pre>{log.beforeState ? JSON.stringify(log.beforeState, null, 2) : 'null'}</pre>
                      </div>
                      <div className="p-2 rounded border border-[#E2E8F0] bg-[#F8FAFC] overflow-auto max-h-48">
                        <div className="text-[10px] font-semibold text-[#64748B] mb-1">AFTER STATE</div>
                        <pre>{log.afterState ? JSON.stringify(log.afterState, null, 2) : 'null'}</pre>
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Void Invoice Modal */}
      {voidTarget && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#B91C1C]">
                Void Invoice {voidTarget.invoiceNumber}
              </h3>
              <button type="button" onClick={() => setVoidTarget(null)} className="cursor-pointer">
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <p className="text-xs text-[#475569]">
              Voiding is permanent and audit-logged. All {voidTarget.items.length} invoice lines will be restored to their original stock batches.
            </p>
            <form onSubmit={handleVoidSubmit} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">
                  Supervisor Void Reason *
                </label>
                <textarea
                  rows={2}
                  required
                  minLength={3}
                  value={voidReason}
                  onChange={(e) => setVoidReason(e.target.value)}
                  placeholder="Enter mandatory reason for voiding..."
                  className="w-full px-3 py-1.5 text-xs border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setVoidTarget(null)}
                  className="px-3 py-1.5 text-xs border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 text-xs bg-[#B91C1C] text-white rounded font-medium cursor-pointer"
                >
                  Confirm Void & Restore Stock
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {returnModalTarget.open && (
        <SalesReturnModal
          bill={returnModalTarget.bill}
          storeSettings={storeSettings}
          onClose={() => setReturnModalTarget({ open: false, bill: null })}
          onCreated={(created) => {
            setReturnModalTarget({ open: false, bill: null });
            setPreviewReturn(created);
            setFeedback({
              kind: 'success',
              text: `Sales Return ${created.returnNumber} recorded (Net refund ${formatMoney(
                created.netRefundAmount,
                currency
              )} via ${created.refundMode}).`,
            });
            void loadBills();
            void loadReturns();
            onReturnCompleted?.();
          }}
        />
      )}

      {previewBill && (
        <ReceiptPreviewModal bill={previewBill} onClose={() => setPreviewBill(null)} />
      )}
      {previewReturn && (
        <ReturnReceiptModal salesReturn={previewReturn} onClose={() => setPreviewReturn(null)} />
      )}
    </div>
  );
};
