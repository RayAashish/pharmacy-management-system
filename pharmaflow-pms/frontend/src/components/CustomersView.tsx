import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowDownWideNarrow,
  ArrowUpNarrowWide,
  Clock,
  CreditCard,
  Edit3,
  History,
  MessageCircle,
  Plus,
  Printer,
  RefreshCw,
  RotateCcw,
  Search,
  Trash2,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  CustomerDto,
  CustomerLedgerDto,
  CustomerRevisionDto,
  RefillAlertDto,
  SalesBillDto,
  SalesReturnDto,
  StoreSettingsDto,
} from '../types';
import { ReceiptPreviewModal } from './ReceiptPreviewModal';
import { ReturnReceiptModal } from './ReturnReceiptModal';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney } from '../utils/formatters';

interface CustomersViewProps {
  storeSettings: StoreSettingsDto;
  onTriggerPosRefill: (customerId: number) => void;
}

export const CustomersView: React.FC<CustomersViewProps> = ({
  storeSettings,
  onTriggerPosRefill,
}) => {
  const currency = storeSettings.currencySymbol || '$';
  const [query, setQuery] = useState('');
  const [sortBy, setSortBy] = useState<'balance' | 'name' | 'creditLimit' | 'availableCredit' | 'createdAt' | 'lastActivity'>('balance');
  const [sortDir, setSortDir] = useState<'ASC' | 'DESC'>('DESC');
  const [khataFilter, setKhataFilter] = useState<'ALL' | 'DUE' | 'NEAR_LIMIT' | 'CHRONIC' | 'REFILLS' | 'DELETED'>('ALL');
  const [customers, setCustomers] = useState<CustomerDto[]>([]);
  const [refillAlerts, setRefillAlerts] = useState<RefillAlertDto[]>([]);
  const [refillMessages, setRefillMessages] = useState<Record<number, string>>({});
  const [remindingBillItemId, setRemindingBillItemId] = useState<number | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [ledger, setLedger] = useState<CustomerLedgerDto | null>(null);
  const [loading, setLoading] = useState(false);

  const [showNewModal, setShowNewModal] = useState(false);
  const [form, setForm] = useState({
    name: '',
    phone: '',
    address: '',
    creditLimit: '5000',
    chronicNotes: '',
  });

  // Edit Customer Profile state
  const [editingCustomer, setEditingCustomer] = useState<CustomerDto | null>(null);
  const [editForm, setEditForm] = useState({
    name: '',
    phone: '',
    address: '',
    creditLimit: '5000',
    chronicNotes: '',
  });
  const [savingEdit, setSavingEdit] = useState(false);

  // Immutable Revision History Drawer/Modal state
  const [historyTarget, setHistoryTarget] = useState<CustomerDto | null>(null);
  const [historyRows, setHistoryRows] = useState<CustomerRevisionDto[]>([]);
  const [loadingHistory, setLoadingHistory] = useState(false);

  // 90-Day Soft-Delete & Restore state
  const [deleteTarget, setDeleteTarget] = useState<CustomerDto | null>(null);
  const [deleteReason, setDeleteReason] = useState('');
  const [deleteAdminOverride, setDeleteAdminOverride] = useState(false);
  const [deletingCustomer, setDeletingCustomer] = useState(false);
  const [restoringId, setRestoringId] = useState<number | null>(null);

  const [repayAmount, setRepayAmount] = useState('');
  const [repayMode, setRepayMode] = useState<'CASH' | 'QR_DIGITAL' | 'CARD'>('CASH');
  const [repayRef, setRepayRef] = useState('');
  const [repayNotes, setRepayNotes] = useState('');

  const [previewBill, setPreviewBill] = useState<SalesBillDto | null>(null);
  const [previewReturn, setPreviewReturn] = useState<SalesReturnDto | null>(null);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  const loadCustomers = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    if (!silent) {
      setLoading(true);
    }
    try {
      const [list, refills] = await Promise.all([
        khataFilter === 'DELETED'
          ? pharmaApi.listDeletedCustomers(query.trim())
          : pharmaApi.listCustomers(
              query.trim(),
              sortBy,
              sortDir,
              khataFilter === 'REFILLS' ? 'ALL' : khataFilter
            ),
        pharmaApi.listRefillAlerts(3, 7).catch(() => [] as RefillAlertDto[]),
      ]);
      setCustomers(list);
      setRefillAlerts(refills);
      if (list.length > 0 && (selectedId == null || !list.some((c) => c.id === selectedId))) {
        setSelectedId(list[0].id);
      } else if (list.length === 0) {
        setSelectedId(null);
      }
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load customer ledger',
        });
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [query, sortBy, sortDir, khataFilter, selectedId]);

  const totalOutstanding = useMemo(
    () => customers.reduce((sum, c) => sum + (c.creditBalance > 0 ? c.creditBalance : 0), 0),
    [customers]
  );

  const loadLedger = useCallback(async (id: number, silent = false) => {
    try {
      const data = await pharmaApi.getCustomerLedger(id);
      setLedger(data);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load customer ledger details',
        });
      }
    }
  }, []);

  const selectedIdRef = useRef<number | null>(selectedId);
  selectedIdRef.current = selectedId;

  useEffect(() => {
    void loadCustomers();
  }, [loadCustomers]);

  useEffect(() => {
    return subscribeRealtime(['CUSTOMERS', 'POS', 'SALES', 'RECONNECTED'], () => {
      void loadCustomers({ silent: true });
      if (selectedIdRef.current != null && khataFilter !== 'DELETED') {
        void loadLedger(selectedIdRef.current, true);
      }
    });
  }, [loadCustomers, loadLedger, khataFilter]);

  useEffect(() => {
    if (selectedId != null && khataFilter !== 'DELETED') {
      void loadLedger(selectedId);
    } else {
      setLedger(null);
    }
  }, [selectedId, khataFilter, loadLedger]);

  const openEditModal = (c: CustomerDto) => {
    setEditingCustomer(c);
    setEditForm({
      name: c.name,
      phone: c.phone ?? '',
      address: c.address ?? '',
      creditLimit: String(c.creditLimit ?? 5000),
      chronicNotes: c.chronicNotes ?? '',
    });
  };

  const handleUpdateCustomer = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingCustomer) return;
    setSavingEdit(true);
    try {
      const updated = await pharmaApi.updateCustomer(editingCustomer.id, {
        name: editForm.name.trim(),
        phone: editForm.phone.trim(),
        address: editForm.address.trim(),
        creditLimit: Number.parseFloat(editForm.creditLimit) || 5000,
        chronicNotes: editForm.chronicNotes.trim(),
      });
      setEditingCustomer(null);
      setFeedback({
        kind: 'success',
        text: `Updated profile for "${updated.name}" (immutable revision snapshot recorded).`,
      });
      await loadCustomers();
      await loadLedger(updated.id, true);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update customer profile',
      });
    } finally {
      setSavingEdit(false);
    }
  };

  const openHistoryModal = async (c: CustomerDto) => {
    setHistoryTarget(c);
    setHistoryRows([]);
    setLoadingHistory(true);
    try {
      const rows = await pharmaApi.getCustomerHistory(c.id);
      setHistoryRows(rows);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to load customer revision history',
      });
    } finally {
      setLoadingHistory(false);
    }
  };

  const openDeleteModal = (c: CustomerDto) => {
    setDeleteTarget(c);
    setDeleteReason('');
    setDeleteAdminOverride(false);
  };

  const handleConfirmDelete = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!deleteTarget) return;
    if (deleteTarget.creditBalance > 0 && (!deleteAdminOverride || !deleteReason.trim())) {
      setFeedback({
        kind: 'error',
        text: 'Customer has open Khata credit balance: Admin override checkbox and written reason are required.',
      });
      return;
    }
    setDeletingCustomer(true);
    try {
      await pharmaApi.deleteCustomer(deleteTarget.id, {
        reason: deleteReason.trim(),
        adminOverride: deleteAdminOverride,
      });
      const removedName = deleteTarget.name;
      setDeleteTarget(null);
      setLedger(null);
      setSelectedId(null);
      setFeedback({
        kind: 'success',
        text: `Moved "${removedName}" to Deleted Vault (retained 90 days with audit history before auto-purge).`,
      });
      await loadCustomers();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to delete customer',
      });
    } finally {
      setDeletingCustomer(false);
    }
  };

  const handleRestoreCustomer = async (c: CustomerDto) => {
    setRestoringId(c.id);
    try {
      const restored = await pharmaApi.restoreCustomer(c.id);
      setFeedback({
        kind: 'success',
        text: `Restored "${restored.name}" back into active Khata directory.`,
      });
      setKhataFilter('ALL');
      setSelectedId(restored.id);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to restore customer',
      });
    } finally {
      setRestoringId(null);
    }
  };

  const getDefaultRefillMessage = (r: RefillAlertDto) =>
    `Hello ${r.customerName}, gentle reminder from ${storeSettings.storeName}: your ${r.medicineName} (${r.courseDays}-day course) is due for refill on ${r.expectedRefillDate}. Reply YES and we'll keep your refill pack ready!`;

  const handleSendWhatsappRefill = async (r: RefillAlertDto) => {
    const customMsg = (refillMessages[r.billItemId] ?? getDefaultRefillMessage(r)).trim();
    setRemindingBillItemId(r.billItemId);
    try {
      const res = await pharmaApi.recordRefillReminder(r.billItemId, {
        channel: 'MANUAL_WHATSAPP_DEEPLINK',
        messageText: customMsg,
      });
      if (res.whatsappUrl) {
        window.open(res.whatsappUrl, '_blank', 'noopener,noreferrer');
      }
      setRefillAlerts((prev) =>
        prev.map((row) =>
          row.billItemId === r.billItemId ? { ...row, lastRemindedAt: res.remindedAt } : row
        )
      );
      setFeedback({
        kind: 'success',
        text: `Logged WhatsApp refill reminder for ${r.customerName} (${r.medicineName}).`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to launch WhatsApp refill reminder',
      });
    } finally {
      setRemindingBillItemId(null);
    }
  };

  const handleCreateCustomer = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const created = await pharmaApi.createCustomer({
        name: form.name.trim(),
        phone: form.phone.trim(),
        address: form.address.trim(),
        creditLimit: Number.parseFloat(form.creditLimit) || 5000,
        chronicNotes: form.chronicNotes.trim(),
      });
      setShowNewModal(false);
      setForm({ name: '', phone: '', address: '', creditLimit: '5000', chronicNotes: '' });
      setSelectedId(created.id);
      setFeedback({ kind: 'success', text: `Registered customer ${created.name}.` });
      await loadCustomers();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to create customer',
      });
    }
  };

  const handleRepay = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ledger) return;
    const amt = Number.parseFloat(repayAmount);
    if (!amt || amt <= 0) {
      setFeedback({ kind: 'error', text: 'Enter a valid positive repayment amount.' });
      return;
    }
    try {
      await pharmaApi.recordCustomerRepayment(ledger.customer.id, {
        amount: amt,
        paymentMode: repayMode,
        referenceNo: repayRef.trim(),
        notes: repayNotes.trim(),
      });
      setRepayAmount('');
      setRepayRef('');
      setRepayNotes('');
      setFeedback({
        kind: 'success',
        text: `Recorded ${formatMoney(amt, currency)} repayment for ${ledger.customer.name}.`,
      });
      await Promise.all([loadCustomers(), loadLedger(ledger.customer.id)]);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to record credit repayment',
      });
    }
  };

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-3 text-xs">
      {feedback && (
        <div
          className={`px-3 py-2 rounded border font-medium flex items-center justify-between ${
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

      {refillAlerts.length > 0 && khataFilter !== 'REFILLS' && (
        <div className="px-3 py-2 rounded border border-[#99F6E4] bg-[#F0FDFA] text-[#0F766E] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-xs font-medium">
            <Clock className="w-4 h-4 shrink-0" />
            <span>
              <strong>{refillAlerts.length}</strong> chronic medicine refill
              {refillAlerts.length === 1 ? ' is' : 's are'} due within 3 days (or overdue).
            </span>
          </div>
          <button
            type="button"
            onClick={() => setKhataFilter('REFILLS')}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-[11px] font-semibold cursor-pointer"
          >
            <MessageCircle className="w-3.5 h-3.5" />
            <span>Review & Send WhatsApp Alerts</span>
          </button>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        {/* Left: Customer Directory */}
        <div className="lg:col-span-4 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden flex flex-col">
          <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
            <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
              <Users className="w-4 h-4 text-[#0F766E]" />
              <span>Khata & Chronic Patients</span>
            </div>
            <button
              type="button"
              onClick={() => setShowNewModal(true)}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0F766E] text-white font-medium cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>New Customer</span>
            </button>
          </div>

          <div className="p-2.5 border-b border-[#E2E8F0] space-y-2">
            <div className="flex items-center justify-between px-2 py-1.5 rounded bg-[#F0FDFA] border border-[#99F6E4]">
              <span className="text-[11px] font-medium text-[#0F766E]">
                Total Receivables ({customers.length})
              </span>
              <span className="font-mono-num font-bold text-[#0F766E]">
                {formatMoney(totalOutstanding, currency)}
              </span>
            </div>

            <div className="relative">
              <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search name, phone, chronic condition..."
                className="w-full pl-8 pr-3 py-1.5 border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            {/* Sort Dropdown + Asc/Desc Toggle */}
            <div className="flex items-center gap-1.5">
              <select
                aria-label="Sort Customers"
                value={sortBy}
                onChange={(e) => {
                  const val = e.target.value as typeof sortBy;
                  setSortBy(val);
                  if (val === 'name') setSortDir('ASC');
                  else setSortDir('DESC');
                }}
                className="flex-1 px-2 py-1.5 border border-[#CBD5E1] rounded bg-white text-[11px] font-medium text-[#0F172A]"
              >
                <option value="balance">Sort: Highest Due Balance</option>
                <option value="name">Sort: Customer Name</option>
                <option value="creditLimit">Sort: Credit Limit</option>
                <option value="availableCredit">Sort: Available Credit Remaining</option>
                <option value="createdAt">Sort: Date Added</option>
                <option value="lastActivity">Sort: Last Transaction Date</option>
              </select>
              <button
                type="button"
                onClick={() => setSortDir((d) => (d === 'DESC' ? 'ASC' : 'DESC'))}
                title={`Toggle sort direction (currently ${sortDir})`}
                className="inline-flex items-center gap-1 px-2 py-1.5 border border-[#CBD5E1] rounded bg-white hover:bg-[#F8FAFC] text-[11px] font-mono-num font-medium cursor-pointer"
              >
                {sortDir === 'DESC' ? (
                  <>
                    <ArrowDownWideNarrow className="w-3.5 h-3.5 text-[#0F766E]" />
                    <span>Desc</span>
                  </>
                ) : (
                  <>
                    <ArrowUpNarrowWide className="w-3.5 h-3.5 text-[#0F766E]" />
                    <span>Asc</span>
                  </>
                )}
              </button>
            </div>

            {/* Quick Filter Pills */}
            <div className="flex flex-wrap gap-1">
              {(
                [
                  { id: 'ALL', label: 'All' },
                  { id: 'DUE', label: 'Has Due (>0)' },
                  { id: 'NEAR_LIMIT', label: 'Near Limit (>=80%)' },
                  { id: 'CHRONIC', label: 'Chronic Patients' },
                  { id: 'REFILLS', label: `Refills Due (${refillAlerts.length})` },
                  { id: 'DELETED', label: 'Deleted Vault (90d)' },
                ] as const
              ).map((pill) => (
                <button
                  key={pill.id}
                  type="button"
                  onClick={() => setKhataFilter(pill.id)}
                  className={`px-2 py-1 rounded text-[10px] font-semibold border cursor-pointer transition-colors ${
                    khataFilter === pill.id
                      ? 'bg-[#0F766E] text-white border-[#0F766E]'
                      : 'bg-[#F8FAFC] text-[#475569] border-[#E2E8F0] hover:border-[#CBD5E1]'
                  }`}
                >
                  {pill.label}
                </button>
              ))}
            </div>
          </div>

          <div className="divide-y divide-[#E2E8F0] max-h-[600px] overflow-y-auto">
            {loading && customers.length === 0 ? (
              <div className="p-6 text-center text-[#64748B]">Loading customers...</div>
            ) : customers.length === 0 ? (
              <div className="p-6 text-center text-[#64748B]">No registered customers found.</div>
            ) : (
              customers.map((c) => {
                const selected = selectedId === c.id;
                const bal = c.creditBalance;
                return (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => setSelectedId(c.id)}
                    className={`w-full text-left p-3 flex items-start justify-between gap-2 cursor-pointer transition-colors ${
                      selected ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                    }`}
                  >
                    <div className="min-w-0">
                      <div className="font-semibold text-[#0F172A] truncate">{c.name}</div>
                      <div className="font-mono-num text-[11px] text-[#64748B]">
                        {c.phone || 'No phone'}
                      </div>
                      {c.chronicNotes && (
                        <div className="text-[10px] text-[#0F766E] truncate mt-0.5 max-w-[230px]">
                          {c.chronicNotes}
                        </div>
                      )}
                      {c.deletedAt && (
                        <div className="mt-1 inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] text-[10px] font-semibold">
                          <Clock className="w-2.5 h-2.5" />
                          <span>{c.daysUntilPurge ?? 90}d until auto-purge</span>
                        </div>
                      )}
                    </div>
                    <div className="text-right shrink-0">
                      <div
                        className={`font-mono-num font-bold ${
                          bal > 0 ? 'text-[#B91C1C]' : bal < 0 ? 'text-[#047857]' : 'text-[#475569]'
                        }`}
                      >
                        {bal > 0
                          ? `Due ${formatMoney(bal, currency)}`
                          : bal < 0
                            ? `Cr ${formatMoney(Math.abs(bal), currency)}`
                            : formatMoney(0, currency)}
                      </div>
                      <div className="font-mono-num text-[10px] text-[#64748B]">
                        Lim {formatMoney(c.creditLimit, currency)}
                      </div>
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* Right: Selected Patient Ledger, Repayment, Refill Queue & Deleted Vault */}
        <div className="lg:col-span-8 space-y-4">
          {khataFilter === 'REFILLS' ? (
            <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <MessageCircle className="w-4 h-4 text-[#0F766E]" />
                  <div>
                    <h2 className="text-sm font-semibold text-[#0F172A]">
                      Chronic Medicine Refills Due (Next 3 Days & Recent Overdue)
                    </h2>
                    <p className="text-[11px] text-[#64748B]">
                      Customize greeting if needed and launch 1-click WhatsApp deep link (`wa.me`) or load directly in POS.
                    </p>
                  </div>
                </div>
                <span className="font-mono-num text-xs font-bold px-2 py-0.5 rounded bg-[#F0FDFA] border border-[#99F6E4] text-[#0F766E]">
                  {refillAlerts.length} Due
                </span>
              </div>

              {refillAlerts.length === 0 ? (
                <div className="p-10 text-center text-[#64748B]">
                  No chronic refills falling due in the next 3 days or past 7 days.
                </div>
              ) : (
                <div className="divide-y divide-[#E2E8F0]">
                  {refillAlerts.map((r) => {
                    const msgText = refillMessages[r.billItemId] ?? getDefaultRefillMessage(r);
                    const isOverdue = r.daysUntilDue < 0;
                    const isDueToday = r.daysUntilDue === 0;
                    return (
                      <div key={r.billItemId} className="p-4 space-y-2.5 hover:bg-[#F8FAFC]/60">
                        <div className="flex flex-wrap items-start justify-between gap-2">
                          <div>
                            <div className="flex flex-wrap items-center gap-2">
                              <span className="font-semibold text-[#0F172A]">{r.customerName}</span>
                              <span className="font-mono-num text-[11px] text-[#475569]">
                                {r.customerPhone || 'No phone on file'}
                              </span>
                              <span
                                className={`text-[10px] font-bold px-1.5 py-0.5 rounded border ${
                                  isOverdue
                                    ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                                    : isDueToday
                                      ? 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                                      : 'bg-[#F0FDFA] text-[#0F766E] border-[#99F6E4]'
                                }`}
                              >
                                {isOverdue
                                  ? `${Math.abs(r.daysUntilDue)}d Overdue`
                                  : isDueToday
                                    ? 'Due Today'
                                    : `Due in ${r.daysUntilDue}d`}
                              </span>
                              {r.lastRemindedAt && (
                                <span className="text-[10px] font-semibold px-1.5 py-0.5 rounded bg-[#ECFDF5] border border-[#A7F3D0] text-[#047857]">
                                  Reminded {new Date(r.lastRemindedAt).toLocaleDateString()}
                                </span>
                              )}
                            </div>
                            <div className="text-xs text-[#334155] mt-0.5">
                              <strong>{r.medicineName}</strong> ({r.quantityDisplay}) · {r.courseDays}d course · Refill Date:{' '}
                              <span className="font-mono-num font-semibold">{r.expectedRefillDate}</span> · Inv #{r.invoiceNumber}
                            </div>
                          </div>

                          <div className="flex items-center gap-2 shrink-0">
                            {r.customerId != null && (
                              <button
                                type="button"
                                onClick={() => onTriggerPosRefill(r.customerId!)}
                                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
                              >
                                <RefreshCw className="w-3.5 h-3.5 text-[#0F766E]" />
                                <span>POS Refill</span>
                              </button>
                            )}
                            <button
                              type="button"
                              disabled={!r.customerPhone || remindingBillItemId === r.billItemId}
                              onClick={() => void handleSendWhatsappRefill(r)}
                              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-45 text-white text-xs font-semibold cursor-pointer"
                            >
                              <MessageCircle className="w-3.5 h-3.5" />
                              <span>
                                {remindingBillItemId === r.billItemId ? 'Opening...' : 'Send on WhatsApp'}
                              </span>
                            </button>
                          </div>
                        </div>

                        <textarea
                          rows={2}
                          value={msgText}
                          onChange={(e) =>
                            setRefillMessages((prev) => ({
                              ...prev,
                              [r.billItemId]: e.target.value,
                            }))
                          }
                          className="w-full px-2.5 py-1.5 text-[11px] text-[#334155] border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                        />
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          ) : khataFilter === 'DELETED' ? (
            (() => {
              const selectedDeleted = customers.find((c) => c.id === selectedId) ?? null;
              if (!selectedDeleted) {
                return (
                  <div className="bg-white border border-[#E2E8F0] rounded-lg p-12 text-center text-[#64748B]">
                    Deleted customer archive (90-day retention vault). No deleted customer selected.
                  </div>
                );
              }
              return (
                <div className="bg-white border border-[#E2E8F0] rounded-lg p-5 space-y-4">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <div className="flex items-center gap-2">
                        <Trash2 className="w-4 h-4 text-[#B91C1C]" />
                        <h2 className="text-base font-bold text-[#0F172A]">
                          {selectedDeleted.name}
                        </h2>
                        <span className="text-[10px] font-bold px-2 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C]">
                          Soft-Deleted · {selectedDeleted.daysUntilPurge ?? 90} days left
                        </span>
                      </div>
                      <div className="font-mono-num text-[11px] text-[#475569] mt-1">
                        {selectedDeleted.phone || 'No Phone'} · {selectedDeleted.address || 'No Address'}
                      </div>
                      <div className="text-xs text-[#475569] mt-2 space-y-1">
                        <div>
                          Deleted by <strong>@{selectedDeleted.deletedByUsername ?? 'staff'}</strong> on{' '}
                          <span className="font-mono-num">
                            {selectedDeleted.deletedAt
                              ? formatDualDate(selectedDeleted.deletedAt, storeSettings.calendarMode).primary
                              : '—'}
                          </span>
                        </div>
                        <div>
                          Auto-purge scheduled:{' '}
                          <span className="font-mono-num font-semibold text-[#B91C1C]">
                            {selectedDeleted.purgeAfter
                              ? new Date(selectedDeleted.purgeAfter).toLocaleDateString()
                              : '—'}
                          </span>
                        </div>
                        {selectedDeleted.deletionReason && (
                          <div className="p-2 rounded bg-[#FFFBEB] border border-[#FDE68A] text-[#92400E]">
                            Reason: {selectedDeleted.deletionReason}
                          </div>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => void openHistoryModal(selectedDeleted)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
                      >
                        <History className="w-3.5 h-3.5 text-[#0F766E]" />
                        <span>View Audit History</span>
                      </button>
                      <button
                        type="button"
                        disabled={restoringId === selectedDeleted.id}
                        onClick={() => void handleRestoreCustomer(selectedDeleted)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-xs font-semibold cursor-pointer"
                      >
                        <RotateCcw className="w-3.5 h-3.5" />
                        <span>
                          {restoringId === selectedDeleted.id ? 'Restoring...' : 'Restore Customer'}
                        </span>
                      </button>
                    </div>
                  </div>
                </div>
              );
            })()
          ) : !ledger ? (
            <div className="bg-white border border-[#E2E8F0] rounded-lg p-12 text-center text-[#64748B]">
              Select a customer from the left to inspect Khata balances, record repayments, or trigger 1-click Chronic Rx Refill.
            </div>
          ) : (
            <>
              <div className="bg-white border border-[#E2E8F0] rounded-lg p-4 space-y-3">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-2">
                      <UserCheck className="w-4 h-4 text-[#0F766E]" />
                      <h2 className="text-base font-bold text-[#0F172A]">{ledger.customer.name}</h2>
                    </div>
                    <div className="font-mono-num text-[11px] text-[#475569] mt-0.5">
                      {ledger.customer.phone || 'No Phone'} · {ledger.customer.address || 'No Address'}
                    </div>
                    {ledger.customer.chronicNotes && (
                      <div className="mt-1.5 inline-block px-2 py-1 rounded bg-[#F0FDFA] border border-[#99F6E4] text-[11px] text-[#0F766E] font-medium">
                        Chronic / Clinical Notes: {ledger.customer.chronicNotes}
                      </div>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <div className="text-right mr-1">
                      <div className="text-[10px] uppercase text-[#64748B] font-semibold">
                        Khata Balance
                      </div>
                      <div
                        className={`font-mono-num text-xl font-bold ${
                          ledger.customer.creditBalance > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'
                        }`}
                      >
                        {formatMoney(ledger.customer.creditBalance, currency)}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => openEditModal(ledger.customer)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
                    >
                      <Edit3 className="w-3.5 h-3.5 text-[#0F766E]" />
                      <span>Edit Profile</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => void openHistoryModal(ledger.customer)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
                    >
                      <History className="w-3.5 h-3.5 text-[#0F766E]" />
                      <span>History</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => openDeleteModal(ledger.customer)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#FECACA] bg-[#FEF2F2] hover:bg-[#FEE2E2] text-xs font-medium text-[#B91C1C] cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      <span>Delete</span>
                    </button>
                    {ledger.invoices.length > 0 && (
                      <button
                        type="button"
                        onClick={() => onTriggerPosRefill(ledger.customer.id)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold cursor-pointer"
                      >
                        <RefreshCw className="w-3.5 h-3.5" />
                        <span>Refill Rx</span>
                      </button>
                    )}
                  </div>
                </div>

                {/* Record Credit Repayment */}
                <form
                  onSubmit={handleRepay}
                  className="pt-3 border-t border-[#E2E8F0] grid grid-cols-1 sm:grid-cols-12 gap-2 items-end"
                >
                  <div className="sm:col-span-3">
                    <label className="block text-[11px] font-medium text-[#334155] mb-1">
                      Receive Repayment ({currency})
                    </label>
                    <input
                      type="number"
                      step="0.01"
                      min="0.01"
                      required
                      value={repayAmount}
                      onChange={(e) => setRepayAmount(e.target.value)}
                      placeholder="0.00"
                      className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="block text-[11px] font-medium text-[#334155] mb-1">Mode</label>
                    <select
                      value={repayMode}
                      onChange={(e) => setRepayMode(e.target.value as 'CASH' | 'QR_DIGITAL' | 'CARD')}
                      className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                    >
                      <option value="CASH">Cash</option>
                      <option value="QR_DIGITAL">QR</option>
                      <option value="CARD">Card</option>
                    </select>
                  </div>
                  <div className="sm:col-span-2">
                    <label className="block text-[11px] font-medium text-[#334155] mb-1">Ref #</label>
                    <input
                      type="text"
                      value={repayRef}
                      onChange={(e) => setRepayRef(e.target.value)}
                      placeholder="Optional"
                      className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                    />
                  </div>
                  <div className="sm:col-span-3">
                    <label className="block text-[11px] font-medium text-[#334155] mb-1">Note</label>
                    <input
                      type="text"
                      value={repayNotes}
                      onChange={(e) => setRepayNotes(e.target.value)}
                      placeholder="Partial / Full settlement"
                      className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <button
                      type="submit"
                      className="w-full py-1.5 px-3 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold inline-flex items-center justify-center gap-1 cursor-pointer"
                    >
                      <CreditCard className="w-3.5 h-3.5" />
                      <span>Settle</span>
                    </button>
                  </div>
                </form>
              </div>

              {/* Invoices & Repayments Grid */}
              <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
                <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                  <div className="px-3.5 py-2.5 bg-[#F8FAFC] border-b border-[#E2E8F0] font-semibold text-[#334155]">
                    Past Invoices ({ledger.invoices.length})
                  </div>
                  <div className="divide-y divide-[#E2E8F0] max-h-[320px] overflow-y-auto">
                    {ledger.invoices.length === 0 ? (
                      <div className="p-5 text-center text-[#64748B]">No finalized invoices linked.</div>
                    ) : (
                      ledger.invoices.map((inv) => (
                        <div key={inv.id} className="p-3 flex items-center justify-between gap-2">
                          <div>
                            <div className="font-mono-num font-semibold text-[#0F172A]">
                              {inv.invoiceNumber}
                            </div>
                            <div className="text-[11px] text-[#64748B]">
                              {inv.items.map((i) => i.itemBrandName).join(', ')}
                            </div>
                          </div>
                          <div className="flex items-center gap-2">
                            <span className="font-mono-num font-semibold">
                              {formatMoney(inv.grandTotal, currency)}
                            </span>
                            <button
                              type="button"
                              onClick={() => setPreviewBill(inv)}
                              className="p-1.5 rounded border border-[#CBD5E1] hover:bg-[#F8FAFC] cursor-pointer"
                            >
                              <Printer className="w-3.5 h-3.5 text-[#0F766E]" />
                            </button>
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                </div>

                <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                  <div className="px-3.5 py-2.5 bg-[#F8FAFC] border-b border-[#E2E8F0] font-semibold text-[#334155]">
                    Repayments & Credit Notes ({ledger.repayments.length + ledger.returns.length})
                  </div>
                  <div className="divide-y divide-[#E2E8F0] max-h-[320px] overflow-y-auto">
                    {ledger.repayments.map((rp) => (
                      <div key={`rp-${rp.id}`} className="p-3 flex items-center justify-between">
                        <div>
                          <div className="font-semibold text-[#047857]">
                            Repayment · {rp.paymentMode}
                          </div>
                          <div className="font-mono-num text-[10px] text-[#64748B]">
                            {formatDualDate(rp.createdAt, storeSettings.calendarMode).primary} ·{' '}
                            {rp.terminalDisplayName}
                          </div>
                        </div>
                        <span className="font-mono-num font-semibold text-[#047857]">
                          -{formatMoney(rp.amount, currency)}
                        </span>
                      </div>
                    ))}
                    {ledger.returns.map((ret) => (
                      <div key={`ret-${ret.id}`} className="p-3 flex items-center justify-between">
                        <div>
                          <div className="font-mono-num font-semibold text-[#0F766E]">
                            {ret.returnNumber} ({ret.refundMode.replace(/_/g, ' ')})
                          </div>
                          <div className="text-[10px] text-[#64748B]">
                            {formatDualDate(ret.createdAt, storeSettings.calendarMode).primary}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => setPreviewReturn(ret)}
                          className="font-mono-num font-semibold text-[#0F766E] hover:underline cursor-pointer"
                        >
                          {formatMoney(ret.netRefundAmount, currency)}
                        </button>
                      </div>
                    ))}
                    {ledger.repayments.length === 0 && ledger.returns.length === 0 && (
                      <div className="p-5 text-center text-[#64748B]">No repayments or returns yet.</div>
                    )}
                  </div>
                </div>
              </div>
            </>
          )}
        </div>
      </div>

      {showNewModal && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">Register Customer / Patient</h3>
              <button type="button" onClick={() => setShowNewModal(false)} className="cursor-pointer">
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleCreateCustomer} className="space-y-2.5">
              <div>
                <label className="block font-medium text-[#334155] mb-1">Full Name *</label>
                <input
                  type="text"
                  required
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Phone</label>
                  <input
                    type="text"
                    value={form.phone}
                    onChange={(e) => setForm({ ...form, phone: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Credit Limit</label>
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={form.creditLimit}
                    onChange={(e) => setForm({ ...form, creditLimit: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Address</label>
                <input
                  type="text"
                  value={form.address}
                  onChange={(e) => setForm({ ...form, address: e.target.value })}
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Chronic Care / Allergy Notes
                </label>
                <textarea
                  rows={2}
                  value={form.chronicNotes}
                  onChange={(e) => setForm({ ...form, chronicNotes: e.target.value })}
                  placeholder="Diabetes / Hypertension / Allergies..."
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowNewModal(false)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 bg-[#0F766E] text-white rounded font-semibold cursor-pointer"
                >
                  Save Customer
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {previewBill && (
        <ReceiptPreviewModal bill={previewBill} onClose={() => setPreviewBill(null)} />
      )}
      {previewReturn && (
        <ReturnReceiptModal salesReturn={previewReturn} onClose={() => setPreviewReturn(null)} />
      )}

      {/* Edit Customer Profile Modal */}
      {editingCustomer && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Edit Customer Profile · {editingCustomer.name}
              </h3>
              <button
                type="button"
                onClick={() => setEditingCustomer(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleUpdateCustomer} className="space-y-3 text-xs">
              <div>
                <label className="block font-medium text-[#334155] mb-1">Full Name *</label>
                <input
                  type="text"
                  required
                  value={editForm.name}
                  onChange={(e) => setEditForm({ ...editForm, name: e.target.value })}
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Phone</label>
                  <input
                    type="text"
                    value={editForm.phone}
                    onChange={(e) => setEditForm({ ...editForm, phone: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Credit Limit</label>
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={editForm.creditLimit}
                    onChange={(e) => setEditForm({ ...editForm, creditLimit: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Address</label>
                <input
                  type="text"
                  value={editForm.address}
                  onChange={(e) => setEditForm({ ...editForm, address: e.target.value })}
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Chronic Care / Allergy Notes
                </label>
                <textarea
                  rows={2}
                  value={editForm.chronicNotes}
                  onChange={(e) => setEditForm({ ...editForm, chronicNotes: e.target.value })}
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setEditingCustomer(null)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingEdit}
                  className="px-4 py-1.5 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white rounded font-semibold cursor-pointer"
                >
                  {savingEdit ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Immutable Revision History Modal */}
      {historyTarget && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-2xl overflow-hidden shadow-lg max-h-[88vh] flex flex-col">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div className="flex items-center gap-2">
                <History className="w-4 h-4 text-[#0F766E]" />
                <div>
                  <h3 className="text-sm font-semibold text-[#0F172A]">
                    Immutable Patient Change History · {historyTarget.name}
                  </h3>
                  <p className="text-[11px] text-[#64748B]">
                    Chronological revision log with actor and field-by-field before/after snapshots.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setHistoryTarget(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <div className="p-4 overflow-y-auto space-y-3 text-xs">
              {loadingHistory ? (
                <div className="py-8 text-center text-[#64748B]">Loading revision history...</div>
              ) : historyRows.length === 0 ? (
                <div className="py-8 text-center text-[#64748B]">
                  No revisions recorded for this customer yet.
                </div>
              ) : (
                historyRows.map((rev) => (
                  <div
                    key={rev.id}
                    className="border border-[#E2E8F0] rounded-lg p-3 space-y-2 bg-[#F8FAFC]/50"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <span
                          className={`text-[10px] font-bold px-1.5 py-0.5 rounded border ${
                            rev.actionType === 'SOFT_DELETED'
                              ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                              : rev.actionType === 'RESTORED'
                                ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                : 'bg-[#F0FDFA] text-[#0F766E] border-[#99F6E4]'
                          }`}
                        >
                          {rev.actionType}
                        </span>
                        <span className="font-semibold text-[#0F172A]">
                          @{rev.changedByUsername}
                        </span>
                      </div>
                      <span className="font-mono-num text-[11px] text-[#64748B]">
                        {formatDualDate(rev.changedAt, storeSettings.calendarMode).primary}
                      </span>
                    </div>
                    {rev.changeSummary && (
                      <div className="text-[#334155] font-medium">{rev.changeSummary}</div>
                    )}
                    {rev.fieldDiffs && rev.fieldDiffs.length > 0 && (
                      <div className="border-t border-[#E2E8F0] pt-2 space-y-1">
                        {rev.fieldDiffs.map((diff) => (
                          <div
                            key={diff.field}
                            className="grid grid-cols-12 gap-2 items-center text-[11px]"
                          >
                            <span className="col-span-3 font-medium text-[#475569]">
                              {diff.label}
                            </span>
                            <span className="col-span-4 line-through text-[#94A3B8] truncate">
                              {diff.oldValue || '—'}
                            </span>
                            <span className="col-span-5 text-[#047857] font-semibold truncate">
                              → {diff.newValue || '—'}
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}

      {/* 90-Day Soft Delete Customer Modal */}
      {deleteTarget && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md overflow-hidden shadow-lg">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#FEF2F2] flex items-center justify-between">
              <div className="flex items-center gap-2 text-[#B91C1C]">
                <AlertTriangle className="w-4 h-4" />
                <h3 className="text-sm font-semibold">Move Customer to 90-Day Deleted Vault</h3>
              </div>
              <button
                type="button"
                onClick={() => setDeleteTarget(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleConfirmDelete} className="p-4 space-y-3 text-xs">
              <p className="text-[#334155]">
                Soft-deleting <strong>{deleteTarget.name}</strong> hides them from active billing and
                retains full revision & invoice audit history for <strong>90 days</strong> before automatic
                permanent cleanup.
              </p>

              {deleteTarget.creditBalance > 0 && (
                <div className="p-2.5 rounded border border-[#FDE68A] bg-[#FFFBEB] text-[#92400E] space-y-2">
                  <div className="font-semibold">
                    Open Khata Balance: {formatMoney(deleteTarget.creditBalance, currency)}
                  </div>
                  <label className="flex items-start gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={deleteAdminOverride}
                      onChange={(e) => setDeleteAdminOverride(e.target.checked)}
                      className="mt-0.5 rounded border-[#CBD5E1]"
                    />
                    <span>
                      Admin Override: confirm archiving despite unsettled Khata receivable balance
                      (written reason required).
                    </span>
                  </label>
                </div>
              )}

              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Deletion Reason {deleteTarget.creditBalance > 0 ? '*' : '(Optional)'}
                </label>
                <input
                  type="text"
                  required={deleteTarget.creditBalance > 0}
                  value={deleteReason}
                  onChange={(e) => setDeleteReason(e.target.value)}
                  placeholder="e.g. Duplicate record / Patient requested archival"
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setDeleteTarget(null)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={
                    deletingCustomer ||
                    (deleteTarget.creditBalance > 0 && (!deleteAdminOverride || !deleteReason.trim()))
                  }
                  className="px-4 py-1.5 bg-[#B91C1C] hover:bg-[#991B1B] disabled:opacity-50 text-white rounded font-semibold cursor-pointer"
                >
                  {deletingCustomer ? 'Archiving...' : 'Archive to 90-Day Vault'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
