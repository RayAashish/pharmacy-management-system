import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowDownWideNarrow,
  ArrowUpNarrowWide,
  Clock,
  CreditCard,
  Edit3,
  FileText,
  History,
  Lock,
  MessageCircle,
  Plus,
  Printer,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldCheck,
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
  CustomerInvoiceSummaryDto,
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
import { formatMoney, round2 } from '../utils/formatters';

const formatCustomerPhone = (c: Pick<CustomerDto, 'phone' | 'phoneCountryCode'>): string => {
  const p = (c.phone ?? '').trim();
  if (!p) return 'No phone';
  if (p.startsWith('+')) return p;
  return `${c.phoneCountryCode || '+977'} ${p}`;
};

const formatDocTypeLabel = (docType?: string | null): string => {
  switch (docType) {
    case 'CITIZENSHIP':
      return 'Citizenship';
    case 'NATIONAL_ID_CARD':
      return 'National ID (NID)';
    case 'VOTER_ID':
      return 'Voter ID';
    case 'DRIVING_LICENSE':
      return 'Driving License';
    case 'PASSPORT':
      return 'Passport';
    default:
      return '';
  }
};

const buildDirectWhatsappUrl = (
  c: CustomerDto,
  storeName: string,
  currency: string,
  refills: RefillAlertDto[]
): string | null => {
  const rawPhone = (c.phone ?? '').trim();
  if (!rawPhone) return null;
  const full = rawPhone.startsWith('+') ? rawPhone : `${c.phoneCountryCode || '+977'}${rawPhone}`;
  const digits = full.replace(/\D/g, '');
  if (!digits) return null;

  let msg: string;
  if (c.creditBalance > 0) {
    msg = `Namaste ${c.name} ji, polite Khata reminder from ${storeName}: you have an outstanding due balance of ${formatMoney(c.creditBalance, currency)}. Kindly settle at your convenience. Thank you!`;
  } else {
    const upcomingRefill = refills.find((r) => r.customerId === c.id);
    if (upcomingRefill) {
      msg = `Namaste ${c.name} ji, gentle reminder from ${storeName}: your ${upcomingRefill.medicineName} (${upcomingRefill.courseDays}-day course) is due for refill on ${upcomingRefill.expectedRefillDate}. Reply YES if you'd like us to keep it packed!`;
    } else {
      msg = `Namaste ${c.name} ji, warm greetings from ${storeName}! Let us know anytime if you need medicines or prescription refills.`;
    }
  }
  return `https://wa.me/${digits}?text=${encodeURIComponent(msg)}`;
};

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
    phoneCountryCode: '+977',
    phone: '',
    idDocumentType: 'NONE',
    idDocumentNumber: '',
    address: '',
    creditLimit: '5000',
    chronicNotes: '',
  });

  // Edit Customer Profile state
  const [editingCustomer, setEditingCustomer] = useState<CustomerDto | null>(null);
  const [editForm, setEditForm] = useState({
    name: '',
    phoneCountryCode: '+977',
    phone: '',
    idDocumentType: 'NONE',
    idDocumentNumber: '',
    address: '',
    creditLimit: '5000',
    chronicNotes: '',
  });
  const [savingEdit, setSavingEdit] = useState(false);

  // Immutable Revision History Drawer/Modal state
  const [historyTarget, setHistoryTarget] = useState<CustomerDto | null>(null);
  const [historyRows, setHistoryRows] = useState<CustomerRevisionDto[]>([]);
  const [loadingHistory, setLoadingHistory] = useState(false);

  // 90-Day Password-Gated Soft-Delete & Restore state
  const [deleteTarget, setDeleteTarget] = useState<CustomerDto | null>(null);
  const [deleteReason, setDeleteReason] = useState('');
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteModalError, setDeleteModalError] = useState<string | null>(null);
  const [deletingCustomer, setDeletingCustomer] = useState(false);
  const [restoringId, setRestoringId] = useState<number | null>(null);

  // Lazy-Loaded Searchable "See All Invoices" Drawer/Modal state
  const [allInvoicesCustomer, setAllInvoicesCustomer] = useState<CustomerDto | null>(null);
  const [allInvoicesRows, setAllInvoicesRows] = useState<CustomerInvoiceSummaryDto[]>([]);
  const [allInvoicesTotal, setAllInvoicesTotal] = useState(0);
  const [allInvoicesPage, setAllInvoicesPage] = useState(0);
  const [allInvoicesHasNext, setAllInvoicesHasNext] = useState(false);
  const [allInvoicesQuery, setAllInvoicesQuery] = useState('');
  const [loadingAllInvoices, setLoadingAllInvoices] = useState(false);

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
      phoneCountryCode: c.phoneCountryCode || '+977',
      phone: c.phone ?? '',
      idDocumentType: c.idDocumentType || 'NONE',
      idDocumentNumber: c.idDocumentNumber ?? '',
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
        phoneCountryCode: editForm.phoneCountryCode,
        phone: editForm.phone.trim(),
        idDocumentType: editForm.idDocumentType === 'NONE' ? null : editForm.idDocumentType,
        idDocumentNumber: editForm.idDocumentNumber.trim() || null,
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
    if (c.creditBalance > 0) {
      setFeedback({
        kind: 'error',
        text: `Cannot delete ${c.name} while ${formatMoney(c.creditBalance, currency)} Khata balance is pending recovery. Settle balance first.`,
      });
      return;
    }
    setDeleteTarget(c);
    setDeleteReason('');
    setDeletePassword('');
    setDeleteModalError(null);
  };

  const handleConfirmDelete = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!deleteTarget) return;
    if (!deletePassword.trim()) {
      setDeleteModalError('Enter your current password to confirm deletion.');
      return;
    }
    setDeletingCustomer(true);
    setDeleteModalError(null);
    try {
      await pharmaApi.verifyCredentials({ password: deletePassword });
      await pharmaApi.deleteCustomer(deleteTarget.id, {
        reason: deleteReason.trim(),
        currentPassword: deletePassword,
      });
      const removedName = deleteTarget.name;
      setDeleteTarget(null);
      setDeletePassword('');
      setLedger(null);
      setSelectedId(null);
      setFeedback({
        kind: 'success',
        text: `Moved "${removedName}" to Deleted Vault (90-day retention). Switch to "Deleted Vault (90d)" to view or restore.`,
      });
      await loadCustomers();
    } catch (err) {
      setDeleteModalError(
        err instanceof ApiError ? err.message : 'Password verification failed or deletion rejected.'
      );
    } finally {
      setDeletingCustomer(false);
    }
  };

  const fetchPagedCustomerInvoices = useCallback(
    async (customerId: number, page: number, qStr: string, append: boolean) => {
      setLoadingAllInvoices(true);
      try {
        const res = await pharmaApi.getCustomerInvoices(customerId, page, 10, qStr);
        setAllInvoicesRows((prev) => (append ? [...prev, ...res.content] : res.content));
        setAllInvoicesTotal(res.totalElements);
        setAllInvoicesPage(res.page);
        setAllInvoicesHasNext(res.hasNext);
      } catch (err) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load paginated invoices',
        });
      } finally {
        setLoadingAllInvoices(false);
      }
    },
    []
  );

  const openAllInvoicesModal = (c: CustomerDto) => {
    setAllInvoicesCustomer(c);
    setAllInvoicesQuery('');
    setAllInvoicesRows([]);
    void fetchPagedCustomerInvoices(c.id, 0, '', false);
  };

  const handleOpenInvoiceReceipt = async (invoiceId: number) => {
    try {
      const full = await pharmaApi.getBill(invoiceId);
      setPreviewBill(full);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to load receipt details',
      });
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
        phoneCountryCode: form.phoneCountryCode,
        phone: form.phone.trim(),
        idDocumentType: form.idDocumentType === 'NONE' ? null : form.idDocumentType,
        idDocumentNumber: form.idDocumentNumber.trim() || null,
        address: form.address.trim(),
        creditLimit: Number.parseFloat(form.creditLimit) || 5000,
        chronicNotes: form.chronicNotes.trim(),
      });
      setShowNewModal(false);
      setForm({
        name: '',
        phoneCountryCode: '+977',
        phone: '',
        idDocumentType: 'NONE',
        idDocumentNumber: '',
        address: '',
        creditLimit: '5000',
        chronicNotes: '',
      });
      setKhataFilter('ALL');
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
              <div className="p-6 text-center text-[#64748B]">
                {khataFilter === 'DELETED'
                  ? 'Deleted Vault is empty (no customers pending 90-day auto-purge).'
                  : 'No registered customers found.'}
              </div>
            ) : (
              customers.map((c) => {
                const selected = selectedId === c.id;
                const bal = c.creditBalance;
                return (
                  <div
                    key={c.id}
                    onClick={() => setSelectedId(c.id)}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        setSelectedId(c.id);
                      }
                    }}
                    className={`w-full text-left p-3 flex items-start justify-between gap-2 cursor-pointer transition-colors ${
                      selected ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                    }`}
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="font-semibold text-[#0F172A] truncate">{c.name}</span>
                        {c.deletedAt && (
                          <span className="px-1.5 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] text-[9px] font-bold uppercase">
                            Deleted
                          </span>
                        )}
                      </div>
                      <div className="font-mono-num text-[11px] text-[#64748B]">
                        {formatCustomerPhone(c)}
                      </div>
                      {c.idDocumentType && c.idDocumentNumber && (
                        <div className="inline-flex items-center gap-1 text-[10px] text-[#0F766E] mt-0.5">
                          <ShieldCheck className="w-2.5 h-2.5" />
                          <span>{formatDocTypeLabel(c.idDocumentType)}</span>
                        </div>
                      )}
                      {c.chronicNotes && (
                        <div className="text-[10px] text-[#0F766E] truncate mt-0.5 max-w-[230px]">
                          {c.chronicNotes}
                        </div>
                      )}
                      {c.deletedAt && (
                        <div className="mt-1.5 space-y-1">
                          <div className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] text-[10px] font-semibold">
                            <Clock className="w-2.5 h-2.5" />
                            <span>Expires in {c.daysUntilPurge ?? 90} days</span>
                          </div>
                          <div className="text-[10px] text-[#64748B]">
                            Archived {formatDualDate(c.deletedAt, storeSettings.calendarMode).primary}
                          </div>
                          <div className="flex items-center gap-1.5 pt-0.5">
                            <button
                              type="button"
                              onClick={(e) => {
                                e.stopPropagation();
                                void openHistoryModal(c);
                              }}
                              className="px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[10px] font-medium text-[#334155] cursor-pointer"
                            >
                              View Audit History
                            </button>
                            <button
                              type="button"
                              disabled={restoringId === c.id}
                              onClick={(e) => {
                                e.stopPropagation();
                                void handleRestoreCustomer(c);
                              }}
                              className="px-2 py-0.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white text-[10px] font-semibold cursor-pointer"
                            >
                              {restoringId === c.id ? 'Restoring...' : 'Restore'}
                            </button>
                          </div>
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
                  </div>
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
                        {formatCustomerPhone(selectedDeleted)} · {selectedDeleted.address || 'No Address'}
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
                    <div className="flex flex-wrap items-center gap-2">
                      <UserCheck className="w-4 h-4 text-[#0F766E]" />
                      <h2 className="text-base font-bold text-[#0F172A]">{ledger.customer.name}</h2>
                      {ledger.customer.idDocumentType && ledger.customer.idDocumentNumber && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#ECFDF5] border border-[#A7F3D0] text-[10px] font-semibold text-[#047857]">
                          <ShieldCheck className="w-3 h-3" />
                          <span>
                            {formatDocTypeLabel(ledger.customer.idDocumentType)} · {ledger.customer.idDocumentNumber}
                          </span>
                        </span>
                      )}
                    </div>
                    <div className="font-mono-num text-[11px] text-[#475569] mt-0.5">
                      {formatCustomerPhone(ledger.customer)} · {ledger.customer.address || 'No Address'}
                    </div>
                    {ledger.customer.chronicNotes && (
                      <div className="mt-1.5 inline-block px-2 py-1 rounded bg-[#F0FDFA] border border-[#99F6E4] text-[11px] text-[#0F766E] font-medium">
                        Chronic / Clinical Notes: {ledger.customer.chronicNotes}
                      </div>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5">
                    {(() => {
                      const waUrl = buildDirectWhatsappUrl(
                        ledger.customer,
                        storeSettings.storeName,
                        currency,
                        refillAlerts
                      );
                      return (
                        <button
                          type="button"
                          disabled={!waUrl}
                          title={
                            waUrl
                              ? 'Open WhatsApp directly with pre-filled Khata / Refill / Greeting message'
                              : 'Add a customer phone number to enable WhatsApp'
                          }
                          onClick={() => {
                            if (waUrl) window.open(waUrl, '_blank', 'noopener,noreferrer');
                          }}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded bg-[#16A34A] hover:bg-[#15803D] disabled:opacity-45 text-white text-xs font-semibold cursor-pointer"
                        >
                          <MessageCircle className="w-3.5 h-3.5" />
                          <span>WhatsApp</span>
                        </button>
                      );
                    })()}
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
                      disabled={ledger.customer.creditBalance > 0}
                      title={
                        ledger.customer.creditBalance > 0
                          ? `Cannot delete customer while ${formatMoney(ledger.customer.creditBalance, currency)} Khata balance is pending recovery`
                          : 'Archive customer to 90-day Deleted Vault'
                      }
                      onClick={() => openDeleteModal(ledger.customer)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#FECACA] bg-[#FEF2F2] hover:bg-[#FEE2E2] disabled:opacity-45 disabled:cursor-not-allowed text-xs font-medium text-[#B91C1C] cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      <span>Delete</span>
                    </button>
                    {(ledger.totalInvoiceCount ?? ledger.invoices.length) > 0 && (
                      <button
                        type="button"
                        onClick={() => onTriggerPosRefill(ledger.customer.id)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-semibold cursor-pointer"
                      >
                        <RefreshCw className="w-3.5 h-3.5" />
                        <span>Refill Rx</span>
                      </button>
                    )}
                  </div>
                </div>

                {/* Credit Used / Credit Limit / Available Credit Utilization Bar */}
                {(() => {
                  const used = Math.max(0, ledger.customer.creditBalance);
                  const limit = Math.max(0, ledger.customer.creditLimit);
                  const available = Math.max(0, round2(limit - used));
                  const pct = limit > 0 ? Math.min(100, Math.round((used / limit) * 100)) : 0;
                  const barColor =
                    pct >= 80 ? 'bg-[#B91C1C]' : pct >= 50 ? 'bg-[#D97706]' : 'bg-[#0F766E]';
                  return (
                    <div className="p-3 rounded-md border border-[#E2E8F0] bg-[#F8FAFC] space-y-2">
                      <div className="grid grid-cols-3 gap-3 font-mono-num">
                        <div>
                          <div className="font-sans text-[10px] uppercase tracking-wider text-[#64748B] font-semibold">
                            Credit Used (Due)
                          </div>
                          <div
                            className={`text-base font-bold ${
                              used > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'
                            }`}
                          >
                            {formatMoney(used, currency)}
                          </div>
                        </div>
                        <div>
                          <div className="font-sans text-[10px] uppercase tracking-wider text-[#64748B] font-semibold">
                            Credit Limit
                          </div>
                          <div className="text-base font-bold text-[#0F172A]">
                            {formatMoney(limit, currency)}
                          </div>
                        </div>
                        <div className="text-right">
                          <div className="font-sans text-[10px] uppercase tracking-wider text-[#64748B] font-semibold">
                            Available Credit
                          </div>
                          <div className="text-base font-bold text-[#0F766E]">
                            {formatMoney(available, currency)}
                          </div>
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <div className="flex-1 h-2 rounded-full bg-[#E2E8F0] overflow-hidden">
                          <div
                            className={`h-full transition-all ${barColor}`}
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                        <span className="font-mono-num text-[10px] font-semibold text-[#475569]">
                          {pct}% used
                        </span>
                      </div>
                    </div>
                  );
                })()}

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
                  <div className="px-3.5 py-2.5 bg-[#F8FAFC] border-b border-[#E2E8F0] flex items-center justify-between gap-2">
                    <span className="font-semibold text-[#334155]">
                      Past Invoices ({ledger.totalInvoiceCount ?? ledger.invoices.length})
                    </span>
                    {(ledger.totalInvoiceCount ?? ledger.invoices.length) > 0 && (
                      <button
                        type="button"
                        onClick={() => openAllInvoicesModal(ledger.customer)}
                        className="inline-flex items-center gap-1 text-[11px] font-semibold text-[#0F766E] hover:underline cursor-pointer"
                      >
                        <FileText className="w-3 h-3" />
                        <span>
                          See All Invoices ({ledger.totalInvoiceCount ?? ledger.invoices.length})
                        </span>
                      </button>
                    )}
                  </div>
                  <div className="divide-y divide-[#E2E8F0] max-h-[260px] overflow-y-auto">
                    {ledger.invoices.length === 0 ? (
                      <div className="p-5 text-center text-[#64748B]">No finalized invoices linked.</div>
                    ) : (
                      ledger.invoices.map((inv) => {
                        const creditAmt = round2(
                          inv.payments
                            .filter((p) => p.paymentMode === 'CREDIT_ACCOUNT')
                            .reduce((s, p) => s + p.amount, 0)
                        );
                        const paidAmt = round2(Math.max(0, inv.grandTotal - creditAmt));
                        return (
                          <div key={inv.id} className="p-3 flex items-center justify-between gap-2">
                            <div className="min-w-0">
                              <div className="flex flex-wrap items-center gap-1.5">
                                <span className="font-mono-num font-semibold text-[#0F172A]">
                                  {inv.invoiceNumber}
                                </span>
                                {creditAmt === 0 ? (
                                  <span className="px-1.5 py-0.5 rounded bg-[#ECFDF5] text-[#047857] text-[9px] font-bold">
                                    PAID
                                  </span>
                                ) : paidAmt > 0 ? (
                                  <span className="px-1.5 py-0.5 rounded bg-[#FFFBEB] text-[#B45309] text-[9px] font-bold">
                                    PARTIAL · DUE {formatMoney(creditAmt, currency)}
                                  </span>
                                ) : (
                                  <span className="px-1.5 py-0.5 rounded bg-[#FEF2F2] text-[#B91C1C] text-[9px] font-bold">
                                    KHATA · DUE {formatMoney(creditAmt, currency)}
                                  </span>
                                )}
                              </div>
                              <div className="text-[11px] text-[#64748B] truncate max-w-[260px]">
                                {inv.items.map((i) => i.itemBrandName).join(', ')}
                              </div>
                            </div>
                            <div className="flex items-center gap-2 shrink-0">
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
                        );
                      })
                    )}
                  </div>
                </div>

                <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                  <div className="px-3.5 py-2.5 bg-[#F8FAFC] border-b border-[#E2E8F0] font-semibold text-[#334155]">
                    Khata Ledger & Credit Notes ({ledger.repayments.length + ledger.returns.length})
                  </div>
                  <div className="divide-y divide-[#E2E8F0] max-h-[260px] overflow-y-auto">
                    {ledger.repayments.map((rp) => {
                      const isDebit =
                        rp.transactionType === 'KHATA_DEBIT' || rp.paymentMode === 'KHATA_DEBIT';
                      return (
                        <div key={`rp-${rp.id}`} className="p-3 flex items-center justify-between gap-2">
                          <div>
                            <div
                              className={`font-semibold ${
                                isDebit ? 'text-[#B91C1C]' : 'text-[#047857]'
                              }`}
                            >
                              {isDebit
                                ? `Khata Debit · ${rp.referenceNo || 'POS Credit'}`
                                : `Repayment · ${rp.paymentMode}`}
                            </div>
                            <div className="font-mono-num text-[10px] text-[#64748B]">
                              {formatDualDate(rp.createdAt, storeSettings.calendarMode).primary} ·{' '}
                              {rp.terminalDisplayName}
                            </div>
                          </div>
                          <span
                            className={`font-mono-num font-semibold ${
                              isDebit ? 'text-[#B91C1C]' : 'text-[#047857]'
                            }`}
                          >
                            {isDebit ? '+' : '-'}
                            {formatMoney(rp.amount, currency)}
                          </span>
                        </div>
                      );
                    })}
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
              <div className="grid grid-cols-12 gap-2">
                <div className="col-span-5">
                  <label className="block font-medium text-[#334155] mb-1">Country Code</label>
                  <select
                    value={form.phoneCountryCode}
                    onChange={(e) => setForm({ ...form, phoneCountryCode: e.target.value })}
                    className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="+977">+977 🇳🇵 Nepal</option>
                    <option value="+91">+91 🇮🇳 India</option>
                  </select>
                </div>
                <div className="col-span-7">
                  <label className="block font-medium text-[#334155] mb-1">Mobile / Phone</label>
                  <input
                    type="tel"
                    value={form.phone}
                    onChange={(e) => setForm({ ...form, phone: e.target.value })}
                    placeholder="9827653498"
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Credit Limit ({currency})</label>
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={form.creditLimit}
                    onChange={(e) => setForm({ ...form, creditLimit: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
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
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">ID Document Type (KYC)</label>
                  <select
                    value={form.idDocumentType}
                    onChange={(e) => setForm({ ...form, idDocumentType: e.target.value })}
                    className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="NONE">None</option>
                    <option value="CITIZENSHIP">Citizenship</option>
                    <option value="NATIONAL_ID_CARD">National Identity Card (NID)</option>
                    <option value="VOTER_ID">Voter ID</option>
                    <option value="DRIVING_LICENSE">Driving License</option>
                    <option value="PASSPORT">Passport</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">ID Document Number</label>
                  <input
                    type="text"
                    disabled={form.idDocumentType === 'NONE'}
                    value={form.idDocumentNumber}
                    onChange={(e) => setForm({ ...form, idDocumentNumber: e.target.value })}
                    placeholder={form.idDocumentType === 'NONE' ? 'Select ID type first' : 'e.g. 05-01-74-01234'}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded disabled:bg-[#F8FAFC]"
                  />
                </div>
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
              <div className="grid grid-cols-12 gap-2">
                <div className="col-span-5">
                  <label className="block font-medium text-[#334155] mb-1">Country Code</label>
                  <select
                    value={editForm.phoneCountryCode}
                    onChange={(e) => setEditForm({ ...editForm, phoneCountryCode: e.target.value })}
                    className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="+977">+977 🇳🇵 Nepal</option>
                    <option value="+91">+91 🇮🇳 India</option>
                  </select>
                </div>
                <div className="col-span-7">
                  <label className="block font-medium text-[#334155] mb-1">Mobile / Phone</label>
                  <input
                    type="tel"
                    value={editForm.phone}
                    onChange={(e) => setEditForm({ ...editForm, phone: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Credit Limit ({currency})</label>
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={editForm.creditLimit}
                    onChange={(e) => setEditForm({ ...editForm, creditLimit: e.target.value })}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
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
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">ID Document Type (KYC)</label>
                  <select
                    value={editForm.idDocumentType}
                    onChange={(e) => setEditForm({ ...editForm, idDocumentType: e.target.value })}
                    className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="NONE">None</option>
                    <option value="CITIZENSHIP">Citizenship</option>
                    <option value="NATIONAL_ID_CARD">National Identity Card (NID)</option>
                    <option value="VOTER_ID">Voter ID</option>
                    <option value="DRIVING_LICENSE">Driving License</option>
                    <option value="PASSPORT">Passport</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">ID Document Number</label>
                  <input
                    type="text"
                    disabled={editForm.idDocumentType === 'NONE'}
                    value={editForm.idDocumentNumber}
                    onChange={(e) => setEditForm({ ...editForm, idDocumentNumber: e.target.value })}
                    placeholder={editForm.idDocumentType === 'NONE' ? 'Select ID type' : 'Document ID #'}
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded disabled:bg-[#F8FAFC]"
                  />
                </div>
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

      {/* Password-Gated 90-Day Soft Delete Customer Modal */}
      {deleteTarget && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md overflow-hidden shadow-lg">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#FEF2F2] flex items-center justify-between">
              <div className="flex items-center gap-2 text-[#B91C1C]">
                <Lock className="w-4 h-4" />
                <h3 className="text-sm font-semibold">Confirm Password to Archive Customer</h3>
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
                Moving <strong>{deleteTarget.name}</strong> ({formatCustomerPhone(deleteTarget)}) to the{' '}
                <strong>90-Day Deleted Vault</strong> hides them from active billing while keeping full
                invoice & Khata revision history intact for 90 days before automatic purge.
              </p>

              {deleteModalError && (
                <div className="p-2.5 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
                  {deleteModalError}
                </div>
              )}

              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Your Current Password *
                </label>
                <input
                  type="password"
                  required
                  autoFocus
                  value={deletePassword}
                  onChange={(e) => setDeletePassword(e.target.value)}
                  placeholder="Enter operator password to verify deletion"
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded focus:outline-none focus:border-[#B91C1C]"
                />
              </div>

              <div>
                <label className="block font-medium text-[#334155] mb-1">
                  Deletion Reason (Optional)
                </label>
                <input
                  type="text"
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
                  disabled={deletingCustomer || !deletePassword.trim()}
                  className="px-4 py-1.5 bg-[#B91C1C] hover:bg-[#991B1B] disabled:opacity-50 text-white rounded font-semibold cursor-pointer"
                >
                  {deletingCustomer ? 'Verifying & Archiving...' : 'Verify Password & Delete'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Lazy-Loaded Searchable "See All Invoices" Modal */}
      {allInvoicesCustomer && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-3xl overflow-hidden shadow-lg max-h-[88vh] flex flex-col">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-semibold text-[#0F172A]">
                  Complete Invoice History · {allInvoicesCustomer.name}
                </h3>
                <p className="text-[11px] text-[#64748B]">
                  {allInvoicesTotal} finalized bills · Paginated lazy lookup
                </p>
              </div>
              <button
                type="button"
                onClick={() => setAllInvoicesCustomer(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>

            <div className="p-3 border-b border-[#E2E8F0] bg-white">
              <div className="relative">
                <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
                <input
                  type="text"
                  value={allInvoicesQuery}
                  onChange={(e) => {
                    const nextQ = e.target.value;
                    setAllInvoicesQuery(nextQ);
                    void fetchPagedCustomerInvoices(allInvoicesCustomer.id, 0, nextQ, false);
                  }}
                  placeholder="Search by invoice # or medicine name..."
                  className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
            </div>

            <div className="overflow-y-auto divide-y divide-[#E2E8F0] text-xs flex-1">
              {allInvoicesRows.length === 0 && !loadingAllInvoices ? (
                <div className="p-8 text-center text-[#64748B]">No invoices match your search.</div>
              ) : (
                allInvoicesRows.map((inv) => (
                  <div key={inv.invoiceId} className="p-3 flex flex-wrap items-center justify-between gap-3 hover:bg-[#F8FAFC]">
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-mono-num font-bold text-[#0F172A]">
                          {inv.invoiceNumber}
                        </span>
                        <span
                          className={`px-1.5 py-0.5 rounded text-[10px] font-bold ${
                            inv.paymentStatus === 'PAID'
                              ? 'bg-[#ECFDF5] text-[#047857]'
                              : inv.paymentStatus === 'PARTIAL_DUE'
                                ? 'bg-[#FFFBEB] text-[#B45309]'
                                : 'bg-[#FEF2F2] text-[#B91C1C]'
                          }`}
                        >
                          {inv.paymentStatus === 'PAID'
                            ? 'Paid'
                            : inv.paymentStatus === 'PARTIAL_DUE'
                              ? `Partial Due (${formatMoney(inv.balanceDue, currency)})`
                              : `Khata Credit (${formatMoney(inv.balanceDue, currency)})`}
                        </span>
                      </div>
                      <div className="text-[11px] text-[#475569] truncate mt-0.5">
                        {inv.itemSummary}
                      </div>
                      <div className="text-[10px] text-[#64748B] mt-0.5">
                        {inv.billedAt
                          ? formatDualDate(inv.billedAt, storeSettings.calendarMode).primary
                          : '—'}{' '}
                        · {inv.terminalDisplayName}
                      </div>
                    </div>
                    <div className="flex items-center gap-3 shrink-0 font-mono-num">
                      <div className="text-right">
                        <div className="font-bold text-[#0F172A]">
                          {formatMoney(inv.grandTotal, currency)}
                        </div>
                        <div className="text-[10px] text-[#64748B]">
                          Paid {formatMoney(inv.amountPaid, currency)}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => void handleOpenInvoiceReceipt(inv.invoiceId)}
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium text-[#334155] cursor-pointer"
                      >
                        <Printer className="w-3.5 h-3.5 text-[#0F766E]" />
                        <span>Reprint</span>
                      </button>
                    </div>
                  </div>
                ))
              )}
              {loadingAllInvoices && (
                <div className="p-4 text-center text-[#64748B]">Loading invoices...</div>
              )}
            </div>

            {allInvoicesHasNext && (
              <div className="px-4 py-2.5 border-t border-[#E2E8F0] bg-[#F8FAFC] flex justify-center">
                <button
                  type="button"
                  disabled={loadingAllInvoices}
                  onClick={() =>
                    void fetchPagedCustomerInvoices(
                      allInvoicesCustomer.id,
                      allInvoicesPage + 1,
                      allInvoicesQuery,
                      true
                    )
                  }
                  className="px-4 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-semibold text-[#0F766E] cursor-pointer"
                >
                  Load More Invoices
                </button>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
