import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowDownWideNarrow,
  ArrowUpNarrowWide,
  CreditCard,
  Plus,
  Printer,
  RefreshCw,
  Search,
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
  const [khataFilter, setKhataFilter] = useState<'ALL' | 'DUE' | 'NEAR_LIMIT' | 'CHRONIC'>('ALL');
  const [customers, setCustomers] = useState<CustomerDto[]>([]);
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
      const list = await pharmaApi.listCustomers(query.trim(), sortBy, sortDir, khataFilter);
      setCustomers(list);
      if (selectedId == null && list.length > 0) {
        setSelectedId(list[0].id);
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
      if (selectedIdRef.current != null) {
        void loadLedger(selectedIdRef.current, true);
      }
    });
  }, [loadCustomers, loadLedger]);

  useEffect(() => {
    if (selectedId != null) {
      void loadLedger(selectedId);
    } else {
      setLedger(null);
    }
  }, [selectedId, loadLedger]);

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

        {/* Right: Selected Patient Ledger, Repayment & Refill Rx */}
        <div className="lg:col-span-8 space-y-4">
          {!ledger ? (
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

                  <div className="flex items-center gap-3">
                    <div className="text-right">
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
                    {ledger.invoices.length > 0 && (
                      <button
                        type="button"
                        onClick={() => onTriggerPosRefill(ledger.customer.id)}
                        className="inline-flex items-center gap-1.5 px-3 py-2 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold cursor-pointer"
                      >
                        <RefreshCw className="w-3.5 h-3.5" />
                        <span>Refill Previous Rx</span>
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
    </div>
  );
};
