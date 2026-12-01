import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  Building2,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  CreditCard,
  FileSpreadsheet,
  History,
  Pencil,
  Search,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import type { SupplierDto, SupplierLedgerPageDto } from '../types';
import { formatMoney, round2 } from '../utils/formatters';
import { EntityHistoryDrawer } from './EntityHistoryDrawer';
import {
  PurchaseSplitPaymentPanel,
  createEmptySplitRow,
  serializeSplitRows,
  type SplitPaymentDraftRow,
} from './PurchaseSplitPaymentPanel';

interface SupplierLedgerTabProps {
  suppliers: SupplierDto[];
  currency: string;
  canWrite: boolean;
  onRefreshAll: () => Promise<void>;
  onFeedback: (msg: { kind: 'error' | 'success'; text: string } | null) => void;
}

type FilterChip = 'ALL' | 'HAS_DUE' | 'OVERDUE';

export const SupplierLedgerTab: React.FC<SupplierLedgerTabProps> = ({
  suppliers,
  currency,
  canWrite,
  onRefreshAll,
  onFeedback,
}) => {
  const [search, setSearch] = useState('');
  const [filterChip, setFilterChip] = useState<FilterChip>('ALL');
  const [selectedSupplierId, setSelectedSupplierId] = useState<number | null>(
    suppliers[0]?.id ?? null
  );

  const [ledgerPage, setLedgerPage] = useState<SupplierLedgerPageDto | null>(null);
  const [loadingLedger, setLoadingLedger] = useState(false);
  const [purchasesPageNum, setPurchasesPageNum] = useState(0);
  const [entriesPageNum, setEntriesPageNum] = useState(0);

  // Payment settlement form state (multi-split supported)
  const [paySplits, setPaySplits] = useState<SplitPaymentDraftRow[]>(() => [
    createEmptySplitRow('BANK_TRANSFER', ''),
  ]);
  const [payNotes, setPayNotes] = useState('');
  const [targetPurchaseId, setTargetPurchaseId] = useState<string>('');
  const [settling, setSettling] = useState(false);

  // Edit Supplier & History Drawer
  const [editingSupplier, setEditingSupplier] = useState<SupplierDto | null>(null);
  const [supName, setSupName] = useState('');
  const [supContact, setSupContact] = useState('');
  const [supPhone, setSupPhone] = useState('');
  const [supTaxId, setSupTaxId] = useState('');
  const [supGstVat, setSupGstVat] = useState('');
  const [supAddress, setSupAddress] = useState('');
  const [supCreditDays, setSupCreditDays] = useState(30);
  const [supBankUpi, setSupBankUpi] = useState('');
  const [supActive, setSupActive] = useState(true);
  const [supEditReason, setSupEditReason] = useState('');
  const [savingSupplier, setSavingSupplier] = useState(false);

  const [historyTarget, setHistoryTarget] = useState<{
    entityType: 'SUPPLIER' | 'PURCHASE';
    entityId: number;
    title: string;
    subtitle?: string;
  } | null>(null);

  const sortedSuppliers = useMemo(() => {
    const q = search.trim().toLowerCase();
    return [...suppliers]
      .filter((s) => {
        const payable = s.payableBalance ?? 0;
        const overdue = s.overdueAmount ?? 0;
        if (filterChip === 'HAS_DUE' && payable <= 0) return false;
        if (filterChip === 'OVERDUE' && overdue <= 0) return false;
        if (!q) return true;
        return (
          s.name.toLowerCase().includes(q) ||
          s.contactPerson.toLowerCase().includes(q) ||
          s.phone.toLowerCase().includes(q) ||
          (s.gstVatNumber || s.taxId || '').toLowerCase().includes(q)
        );
      })
      .sort((a, b) => {
        const pa = a.payableBalance ?? 0;
        const pb = b.payableBalance ?? 0;
        if (pb !== pa) return pb - pa;
        const oa = a.overdueAmount ?? 0;
        const ob = b.overdueAmount ?? 0;
        if (ob !== oa) return ob - oa;
        return a.name.localeCompare(b.name);
      });
  }, [suppliers, search, filterChip]);

  useEffect(() => {
    if (sortedSuppliers.length === 0) return;
    if (selectedSupplierId == null || !suppliers.some((s) => s.id === selectedSupplierId)) {
      setSelectedSupplierId(sortedSuppliers[0].id);
      setPurchasesPageNum(0);
      setEntriesPageNum(0);
    }
  }, [sortedSuppliers, suppliers, selectedSupplierId]);

  const loadLedger = useCallback(
    async (supId: number, pPage: number, ePage: number) => {
      setLoadingLedger(true);
      try {
        const res = await pharmaApi.getSupplierLedger(supId, pPage, 10, ePage, 15);
        setLedgerPage(res);
      } catch (err) {
        onFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load supplier ledger',
        });
      } finally {
        setLoadingLedger(false);
      }
    },
    [onFeedback]
  );

  useEffect(() => {
    if (selectedSupplierId != null) {
      void loadLedger(selectedSupplierId, purchasesPageNum, entriesPageNum);
    } else {
      setLedgerPage(null);
    }
  }, [selectedSupplierId, purchasesPageNum, entriesPageNum, loadLedger]);

  const totals = useMemo(() => {
    let totalPayable = 0;
    let totalOverdue = 0;
    let suppliersWithDue = 0;
    suppliers.forEach((s) => {
      const p = s.payableBalance ?? 0;
      const o = s.overdueAmount ?? 0;
      totalPayable += p;
      totalOverdue += o;
      if (p > 0) suppliersWithDue += 1;
    });
    return { totalPayable, totalOverdue, suppliersWithDue };
  }, [suppliers]);

  const selectedSupplier =
    ledgerPage?.supplier ?? suppliers.find((s) => s.id === selectedSupplierId) ?? null;
  const activePayable = selectedSupplier?.payableBalance ?? 0;
  const unpaidPurchases = useMemo(
    () => (ledgerPage?.purchases ?? []).filter((p) => (p.balancePayable ?? 0) > 0),
    [ledgerPage]
  );

  const handleSelectSupplier = (id: number) => {
    setSelectedSupplierId(id);
    setPurchasesPageNum(0);
    setEntriesPageNum(0);
    setTargetPurchaseId('');
    setPaySplits([createEmptySplitRow('BANK_TRANSFER', '')]);
  };

  const openEditSupplierModal = (sup: SupplierDto) => {
    setEditingSupplier(sup);
    setSupName(sup.name);
    setSupContact(sup.contactPerson || '');
    setSupPhone(sup.phone || '');
    setSupTaxId(sup.taxId || '');
    setSupGstVat(sup.gstVatNumber || '');
    setSupAddress(sup.address || '');
    setSupCreditDays(sup.defaultCreditDays ?? 30);
    setSupBankUpi(sup.bankOrUpiDetails || '');
    setSupActive(sup.active !== false);
    setSupEditReason('');
  };

  const handleSaveSupplierEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingSupplier || !supName.trim()) return;
    setSavingSupplier(true);
    onFeedback(null);
    try {
      const updated = await pharmaApi.updateSupplier(editingSupplier.id, {
        name: supName.trim(),
        contactPerson: supContact.trim(),
        phone: supPhone.trim(),
        taxId: supTaxId.trim(),
        address: supAddress.trim(),
        defaultCreditDays: Math.max(0, supCreditDays),
        gstVatNumber: supGstVat.trim() || null,
        bankOrUpiDetails: supBankUpi.trim() || null,
        active: supActive,
        reason: supEditReason.trim() || null,
      });
      onFeedback({
        kind: 'success',
        text: `Updated distributor "${updated.name}" (audit revision recorded).`,
      });
      setEditingSupplier(null);
      await Promise.all([
        onRefreshAll(),
        loadLedger(updated.id, purchasesPageNum, entriesPageNum),
      ]);
    } catch (err) {
      onFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update distributor profile',
      });
    } finally {
      setSavingSupplier(false);
    }
  };

  const handleRecordPayment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canWrite || !selectedSupplier) return;
    const serializedSplits = serializeSplitRows(paySplits);
    if (serializedSplits.length === 0) {
      onFeedback({ kind: 'error', text: 'Enter at least one positive payment split amount.' });
      return;
    }
    const totalAmt = round2(serializedSplits.reduce((sum, s) => sum + s.amount, 0));
    if (totalAmt > activePayable + 0.01) {
      onFeedback({
        kind: 'error',
        text: `Total splits (${formatMoney(totalAmt, currency)}) exceed payable balance (${formatMoney(activePayable, currency)}).`,
      });
      return;
    }
    setSettling(true);
    onFeedback(null);
    try {
      const res = await pharmaApi.recordSupplierPayment(selectedSupplier.id, {
        amount: totalAmt,
        paymentMode:
          serializedSplits.length === 1 ? serializedSplits[0].paymentMode : 'MIXED_SPLIT',
        referenceNumber: serializedSplits.find((s) => s.referenceNumber)?.referenceNumber ?? null,
        notes: payNotes.trim() || null,
        targetPurchaseId: targetPurchaseId ? Number(targetPurchaseId) : null,
        paymentSplits: serializedSplits,
      });
      setPaySplits([createEmptySplitRow('BANK_TRANSFER', '')]);
      setPayNotes('');
      setTargetPurchaseId('');
      onFeedback({
        kind: 'success',
        text: `Recorded ${serializedSplits.length}-part settlement of ${formatMoney(totalAmt, currency)} to ${res.supplier.name}. Remaining payable: ${formatMoney(res.supplier.payableBalance ?? 0, currency)}.`,
      });
      await Promise.all([
        onRefreshAll(),
        loadLedger(selectedSupplier.id, purchasesPageNum, entriesPageNum),
      ]);
    } catch (err) {
      onFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to record supplier payment',
      });
    } finally {
      setSettling(false);
    }
  };

  const todayIso = new Date().toISOString().slice(0, 10);

  return (
    <div className="space-y-4">
      {/* Top KPI Summary */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <div className="bg-white border border-[#FECACA] rounded-lg p-3">
          <div className="text-[11px] font-medium text-[#64748B]">Total Distributor Payables</div>
          <div className="text-xl font-bold font-mono-num text-[#B91C1C] mt-0.5">
            {formatMoney(totals.totalPayable, currency)}
          </div>
          <div className="text-[11px] text-[#64748B] mt-0.5">
            Across {totals.suppliersWithDue} supplier(s) with open balance
          </div>
        </div>

        <div className="bg-white border border-[#FDE68A] rounded-lg p-3">
          <div className="text-[11px] font-medium text-[#B45309] flex items-center gap-1">
            <AlertTriangle className="w-3.5 h-3.5" /> Overdue Distributor Bills
          </div>
          <div className="text-xl font-bold font-mono-num text-[#B45309] mt-0.5">
            {formatMoney(totals.totalOverdue, currency)}
          </div>
          <div className="text-[11px] text-[#64748B] mt-0.5">
            Past credit term due date as of {todayIso}
          </div>
        </div>

        <div className="bg-white border border-[#E2E8F0] rounded-lg p-3">
          <div className="text-[11px] font-medium text-[#0F766E] flex items-center gap-1">
            <Building2 className="w-3.5 h-3.5" /> Active Wholesale Distributors
          </div>
          <div className="text-xl font-bold font-mono-num text-[#0F172A] mt-0.5">
            {suppliers.length}
          </div>
          <div className="text-[11px] text-[#64748B] mt-0.5">
            Sorted automatically by highest payable balance due
          </div>
        </div>
      </div>

      {/* Master-Detail Workspace */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
        {/* Left: Searchable Distributor List */}
        <div className="lg:col-span-4 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
          <div className="p-3 border-b border-[#E2E8F0] space-y-2.5 bg-[#F8FAFC]">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search distributor, phone, GST/VAT..."
                className="w-full pl-8 pr-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <div className="flex flex-wrap gap-1 text-[11px] font-medium">
              {(
                [
                  { id: 'ALL', label: 'All Suppliers' },
                  { id: 'HAS_DUE', label: 'Has Payable Due (> 0)' },
                  { id: 'OVERDUE', label: 'Overdue Bills' },
                ] as const
              ).map((chip) => (
                <button
                  key={chip.id}
                  type="button"
                  onClick={() => setFilterChip(chip.id)}
                  className={`px-2 py-1 rounded border cursor-pointer ${
                    filterChip === chip.id
                      ? 'bg-[#0F766E] text-white border-[#0F766E]'
                      : 'bg-white text-[#475569] border-[#CBD5E1] hover:bg-[#F1F5F9]'
                  }`}
                >
                  {chip.label}
                </button>
              ))}
            </div>
          </div>

          <div className="divide-y divide-[#E2E8F0] max-h-[600px] overflow-y-auto">
            {sortedSuppliers.length === 0 ? (
              <div className="p-6 text-center text-xs text-[#64748B]">
                No distributors match this filter.
              </div>
            ) : (
              sortedSuppliers.map((s) => {
                const payable = s.payableBalance ?? 0;
                const overdue = s.overdueAmount ?? 0;
                const isSelected = selectedSupplierId === s.id;
                return (
                  <button
                    key={s.id}
                    type="button"
                    onClick={() => handleSelectSupplier(s.id)}
                    className={`w-full text-left px-3 py-2.5 transition-colors cursor-pointer ${
                      isSelected ? 'bg-[#F0FDFA] border-l-4 border-l-[#0F766E]' : 'hover:bg-[#F8FAFC]'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="font-semibold text-xs text-[#0F172A] truncate">
                          {s.name}
                        </div>
                        <div className="text-[11px] text-[#64748B] truncate mt-0.5">
                          {s.phone || s.contactPerson || 'No phone'} · Terms{' '}
                          {s.defaultCreditDays ?? 30}d
                        </div>
                      </div>
                      <div className="text-right shrink-0">
                        <div
                          className={`text-xs font-bold font-mono-num ${
                            payable > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'
                          }`}
                        >
                          {formatMoney(payable, currency)}
                        </div>
                        {overdue > 0 ? (
                          <span className="inline-block text-[10px] font-semibold px-1.5 py-0.2 rounded bg-[#FEE2E2] text-[#B91C1C]">
                            Overdue {formatMoney(overdue, currency)}
                          </span>
                        ) : (
                          <span className="text-[10px] text-[#64748B]">
                            {s.invoiceCount ?? 0} bill(s)
                          </span>
                        )}
                      </div>
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* Right: Supplier Account, Settlement & Dual Ledger */}
        <div className="lg:col-span-8 space-y-4">
          {!selectedSupplier ? (
            <div className="bg-white border border-[#E2E8F0] rounded-lg p-12 text-center text-xs text-[#64748B]">
              Select a wholesale distributor on the left to inspect payable bills and settlement history.
            </div>
          ) : (
            <>
              {/* Account Header + Settle Payment Form */}
              <div className="bg-white border border-[#E2E8F0] rounded-lg p-4 space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-[#0F172A]">{selectedSupplier.name}</h3>
                      {canWrite && (
                        <button
                          type="button"
                          onClick={() => openEditSupplierModal(selectedSupplier)}
                          className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium text-[#334155] cursor-pointer"
                        >
                          <Pencil className="w-3 h-3" />
                          <span>Edit</span>
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() =>
                          setHistoryTarget({
                            entityType: 'SUPPLIER',
                            entityId: selectedSupplier.id,
                            title: `Supplier Audit · ${selectedSupplier.name}`,
                            subtitle: selectedSupplier.phone || selectedSupplier.gstVatNumber || undefined,
                          })
                        }
                        className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] text-[11px] font-medium text-[#0F766E] cursor-pointer"
                      >
                        <History className="w-3 h-3" />
                        <span>History</span>
                      </button>
                    </div>
                    <div className="text-xs text-[#64748B] mt-0.5 flex flex-wrap gap-x-3 gap-y-0.5">
                      {selectedSupplier.contactPerson && (
                        <span>Rep: {selectedSupplier.contactPerson}</span>
                      )}
                      {selectedSupplier.phone && <span>Phone: {selectedSupplier.phone}</span>}
                      {(selectedSupplier.gstVatNumber || selectedSupplier.taxId) && (
                        <span>
                          GST/VAT: {selectedSupplier.gstVatNumber || selectedSupplier.taxId}
                        </span>
                      )}
                      <span>Credit Terms: {selectedSupplier.defaultCreditDays ?? 30} days</span>
                    </div>
                    {selectedSupplier.bankOrUpiDetails && (
                      <div className="text-[11px] font-mono-num text-[#0F766E] mt-1">
                        Bank / UPI: {selectedSupplier.bankOrUpiDetails}
                      </div>
                    )}
                  </div>

                  <div className="text-right">
                    <div className="text-[11px] uppercase tracking-wider text-[#64748B] font-semibold">
                      Payable Balance Due
                    </div>
                    <div
                      className={`text-2xl font-bold font-mono-num ${
                        activePayable > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'
                      }`}
                    >
                      {formatMoney(activePayable, currency)}
                    </div>
                    {(selectedSupplier.overdueAmount ?? 0) > 0 && (
                      <div className="text-[11px] font-semibold text-[#B45309]">
                        Overdue: {formatMoney(selectedSupplier.overdueAmount ?? 0, currency)}
                      </div>
                    )}
                  </div>
                </div>

                {/* Payment Settlement Bar */}
                {activePayable > 0 ? (
                  <form
                    onSubmit={(e) => void handleRecordPayment(e)}
                    className="p-3 rounded-lg bg-[#F0FDFA] border border-[#99F6E4] space-y-2.5 text-xs"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="font-semibold text-[#0F766E] flex items-center gap-1.5">
                        <CreditCard className="w-3.5 h-3.5" /> Settle / Pay Distributor Balance (Multi-Split Supported)
                      </span>
                      <button
                        type="button"
                        onClick={() =>
                          setPaySplits([
                            createEmptySplitRow(
                              paySplits[0]?.paymentMode || 'BANK_TRANSFER',
                              activePayable.toFixed(2)
                            ),
                          ])
                        }
                        className="text-[11px] font-semibold text-[#0F766E] hover:underline cursor-pointer"
                      >
                        Pay Full Due ({formatMoney(activePayable, currency)})
                      </button>
                    </div>

                    <PurchaseSplitPaymentPanel
                      title="Settlement Splits (Cash / Bank / Cheque / UPI)"
                      totalAmount={activePayable}
                      currency={currency}
                      splits={paySplits}
                      onSplitsChange={setPaySplits}
                      allowCreditPresets={false}
                      remainingLabel="Remaining Payable"
                      maxAmountLabel="Payable Balance"
                    />

                    <div className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-end">
                      <div className="sm:col-span-4">
                        <label className="block text-[11px] font-medium text-[#334155] mb-1">
                          Allocate To
                        </label>
                        <select
                          value={targetPurchaseId}
                          onChange={(e) => setTargetPurchaseId(e.target.value)}
                          className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                        >
                          <option value="">Oldest Unpaid Bills (FIFO)</option>
                          {unpaidPurchases.map((inv) => (
                            <option key={inv.id} value={String(inv.id)}>
                              {inv.invoiceNumber} (Due {formatMoney(inv.balancePayable ?? 0, currency)})
                            </option>
                          ))}
                        </select>
                      </div>

                      <div className="sm:col-span-5">
                        <label className="block text-[11px] font-medium text-[#334155] mb-1">
                          Settlement Note
                        </label>
                        <input
                          type="text"
                          value={payNotes}
                          onChange={(e) => setPayNotes(e.target.value)}
                          placeholder="e.g. Monthly cycle part cash + cheque"
                          className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                        />
                      </div>

                      <div className="sm:col-span-3 flex justify-end">
                        <button
                          type="submit"
                          disabled={!canWrite || settling}
                          className="w-full px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
                        >
                          {settling ? 'Recording...' : 'Record Settlement'}
                        </button>
                      </div>
                    </div>
                  </form>
                ) : (
                  <div className="p-2.5 rounded bg-[#DCFCE7] border border-[#86EFAC] text-xs text-[#15803D] font-medium flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 shrink-0" />
                    <span>All invoices from {selectedSupplier.name} are fully settled.</span>
                  </div>
                )}
              </div>

              {/* Dual-Column History: Purchase Bills & Ledger Entries */}
              <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
                {/* Purchase Bills (Paginated) */}
                <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                  <div className="px-3 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between text-xs font-semibold text-[#0F172A]">
                    <span className="flex items-center gap-1.5">
                      <FileSpreadsheet className="w-3.5 h-3.5 text-[#0F766E]" />
                      Purchase Bills ({ledgerPage?.purchasesTotalElements ?? 0})
                    </span>
                    {loadingLedger && <span className="text-[11px] text-[#64748B]">Loading...</span>}
                  </div>

                  <div className="divide-y divide-[#E2E8F0] text-xs max-h-[420px] overflow-y-auto">
                    {!ledgerPage || ledgerPage.purchases.length === 0 ? (
                      <div className="p-6 text-center text-[#64748B]">
                        No purchase bills recorded for this supplier yet.
                      </div>
                    ) : (
                      ledgerPage.purchases.map((inv) => {
                        const bal = inv.balancePayable ?? 0;
                        const isOverdue =
                          bal > 0 && Boolean(inv.dueDate) && (inv.dueDate as string) < todayIso;
                        return (
                          <div key={inv.id} className="p-3 space-y-1">
                            <div className="flex items-center justify-between gap-2">
                              <span className="font-mono-num font-semibold text-[#0F172A]">
                                {inv.invoiceNumber}
                              </span>
                              <div className="flex items-center gap-1.5">
                                {isOverdue && (
                                  <span className="px-1.5 py-0.2 rounded bg-[#FEE2E2] text-[#B91C1C] text-[10px] font-bold">
                                    OVERDUE
                                  </span>
                                )}
                                <span
                                  className={`px-1.5 py-0.2 rounded text-[10px] font-semibold ${
                                    inv.paymentStatus === 'PAID'
                                      ? 'bg-[#DCFCE7] text-[#15803D]'
                                      : inv.paymentStatus === 'PARTIAL_CREDIT'
                                        ? 'bg-[#FEF3C7] text-[#B45309]'
                                        : 'bg-[#FEE2E2] text-[#B91C1C]'
                                  }`}
                                >
                                  {inv.paymentStatus || 'PAID'}
                                </span>
                              </div>
                            </div>

                            <div className="flex items-center justify-between text-[11px] text-[#64748B]">
                              <span>
                                Bill: {inv.invoiceDate} · Due: {inv.dueDate || '—'}
                              </span>
                              <span className="font-mono-num">
                                Total: {formatMoney(inv.totalAmount, currency)}
                              </span>
                            </div>

                            <div className="flex items-center justify-between text-[11px]">
                              <span className="text-[#475569] font-mono-num">
                                Paid: {formatMoney(inv.amountPaid ?? inv.totalAmount, currency)}
                                {inv.paymentMode ? ` (${inv.paymentMode})` : ''}
                              </span>
                              <div className="flex items-center gap-2">
                                <button
                                  type="button"
                                  onClick={() =>
                                    setHistoryTarget({
                                      entityType: 'PURCHASE',
                                      entityId: inv.id,
                                      title: `Purchase Audit · ${inv.invoiceNumber}`,
                                      subtitle: `${inv.supplierName} · ${inv.invoiceDate}`,
                                    })
                                  }
                                  title="View purchase audit history"
                                  className="text-[#0F766E] hover:underline cursor-pointer"
                                >
                                  History
                                </button>
                                {bal > 0 ? (
                                  <button
                                    type="button"
                                    onClick={() => {
                                      setTargetPurchaseId(String(inv.id));
                                      setPaySplits([
                                        createEmptySplitRow(
                                          paySplits[0]?.paymentMode || 'BANK_TRANSFER',
                                          bal.toFixed(2)
                                        ),
                                      ]);
                                    }}
                                    className="font-mono-num font-bold text-[#B91C1C] hover:underline cursor-pointer"
                                    title="Click to prefill payment for this invoice"
                                  >
                                    Due: {formatMoney(bal, currency)} · Settle
                                  </button>
                                ) : (
                                  <span className="text-[#15803D] font-mono-num font-medium">
                                    Settled
                                  </span>
                                )}
                              </div>
                            </div>
                            {inv.paymentSplits && inv.paymentSplits.length > 0 && (
                              <div className="flex flex-wrap gap-1 pt-0.5">
                                {inv.paymentSplits.map((sp) => (
                                  <span
                                    key={sp.id}
                                    className="px-1.5 py-0.5 rounded bg-[#F1F5F9] border border-[#E2E8F0] text-[10px] font-mono-num text-[#334155]"
                                  >
                                    {sp.paymentMode}: {formatMoney(sp.amount, currency)}
                                    {sp.referenceNumber ? ` · ${sp.referenceNumber}` : ''}
                                  </span>
                                ))}
                              </div>
                            )}
                          </div>
                        );
                      })
                    )}
                  </div>

                  {ledgerPage && ledgerPage.purchasesTotalPages > 1 && (
                    <div className="px-3 py-2 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between text-[11px]">
                      <span className="text-[#64748B] font-mono-num">
                        Page {ledgerPage.purchasesPage + 1} / {ledgerPage.purchasesTotalPages}
                      </span>
                      <div className="flex gap-1">
                        <button
                          type="button"
                          disabled={ledgerPage.purchasesPage <= 0}
                          onClick={() => setPurchasesPageNum((p) => Math.max(0, p - 1))}
                          className="p-1 rounded border border-[#CBD5E1] bg-white disabled:opacity-40 cursor-pointer"
                        >
                          <ChevronLeft className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          disabled={ledgerPage.purchasesPage + 1 >= ledgerPage.purchasesTotalPages}
                          onClick={() => setPurchasesPageNum((p) => p + 1)}
                          className="p-1 rounded border border-[#CBD5E1] bg-white disabled:opacity-40 cursor-pointer"
                        >
                          <ChevronRight className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  )}
                </div>

                {/* Immutable Ledger Entries (Paginated) */}
                <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                  <div className="px-3 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between text-xs font-semibold text-[#0F172A]">
                    <span>Payables Ledger &amp; PRN Offsets ({ledgerPage?.entriesTotalElements ?? 0})</span>
                  </div>

                  <div className="divide-y divide-[#E2E8F0] text-xs max-h-[420px] overflow-y-auto">
                    {!ledgerPage || ledgerPage.entries.length === 0 ? (
                      <div className="p-6 text-center text-[#64748B]">
                        No credit purchases, payments, or PRN offsets recorded yet.
                      </div>
                    ) : (
                      ledgerPage.entries.map((entry) => {
                        const isDebit = entry.entryType === 'PURCHASE_CREDIT_DEBIT';
                        return (
                          <div key={entry.id} className="p-3 space-y-1">
                            <div className="flex items-center justify-between gap-2">
                              <span className="font-semibold text-[#0F172A]">
                                {entry.entryType === 'PURCHASE_CREDIT_DEBIT'
                                  ? 'Credit Purchase Debit'
                                  : entry.entryType === 'SUPPLIER_PAYMENT'
                                    ? 'Supplier Payment'
                                    : entry.entryType === 'PRN_RETURN_CREDIT'
                                      ? 'PRN Debit Note Credit Offset'
                                      : entry.entryType}{' '}
                                · <span className="font-mono-num">{entry.referenceNumber}</span>
                              </span>
                              <span
                                className={`font-mono-num font-bold ${
                                  isDebit ? 'text-[#B91C1C]' : 'text-[#047857]'
                                }`}
                              >
                                {isDebit ? '+' : '-'}
                                {formatMoney(entry.amount, currency)}
                              </span>
                            </div>

                            <div className="flex items-center justify-between text-[11px] text-[#64748B]">
                              <span>
                                {new Date(entry.createdAt).toLocaleString()} · @{entry.recordedByUsername}
                                {entry.paymentMode ? ` · ${entry.paymentMode}` : ''}
                              </span>
                              <span className="font-mono-num font-medium text-[#334155]">
                                Bal: {formatMoney(entry.runningPayableBalance, currency)}
                              </span>
                            </div>
                            {entry.notes && (
                              <div className="text-[11px] text-[#475569]">{entry.notes}</div>
                            )}
                          </div>
                        );
                      })
                    )}
                  </div>

                  {ledgerPage && ledgerPage.entriesTotalPages > 1 && (
                    <div className="px-3 py-2 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between text-[11px]">
                      <span className="text-[#64748B] font-mono-num">
                        Page {ledgerPage.entriesPage + 1} / {ledgerPage.entriesTotalPages}
                      </span>
                      <div className="flex gap-1">
                        <button
                          type="button"
                          disabled={ledgerPage.entriesPage <= 0}
                          onClick={() => setEntriesPageNum((p) => Math.max(0, p - 1))}
                          className="p-1 rounded border border-[#CBD5E1] bg-white disabled:opacity-40 cursor-pointer"
                        >
                          <ChevronLeft className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          disabled={ledgerPage.entriesPage + 1 >= ledgerPage.entriesTotalPages}
                          onClick={() => setEntriesPageNum((p) => p + 1)}
                          className="p-1 rounded border border-[#CBD5E1] bg-white disabled:opacity-40 cursor-pointer"
                        >
                          <ChevronRight className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              </div>
            </>
          )}
        </div>
      </div>

      {/* Edit Supplier Profile Modal */}
      {editingSupplier && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/45 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-lg overflow-hidden shadow-lg max-h-[92vh] overflow-y-auto">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Edit Distributor · {editingSupplier.name}
              </h3>
              <button
                type="button"
                onClick={() => setEditingSupplier(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={(e) => void handleSaveSupplierEdit(e)} className="p-4 space-y-3 text-xs">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Distributor Name *
                  </label>
                  <input
                    type="text"
                    required
                    value={supName}
                    onChange={(e) => setSupName(e.target.value)}
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Sales Representative
                  </label>
                  <input
                    type="text"
                    value={supContact}
                    onChange={(e) => setSupContact(e.target.value)}
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Phone
                  </label>
                  <input
                    type="text"
                    value={supPhone}
                    onChange={(e) => setSupPhone(e.target.value)}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Default Credit Days
                  </label>
                  <input
                    type="number"
                    min={0}
                    value={supCreditDays}
                    onChange={(e) => setSupCreditDays(Math.max(0, Number(e.target.value || 0)))}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    PAN / Tax ID
                  </label>
                  <input
                    type="text"
                    value={supTaxId}
                    onChange={(e) => setSupTaxId(e.target.value)}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    GST / VAT Number
                  </label>
                  <input
                    type="text"
                    value={supGstVat}
                    onChange={(e) => setSupGstVat(e.target.value)}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">
                  Address
                </label>
                <input
                  type="text"
                  value={supAddress}
                  onChange={(e) => setSupAddress(e.target.value)}
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">
                  Bank / ConnectIPS / QR Settlement Details
                </label>
                <input
                  type="text"
                  value={supBankUpi}
                  onChange={(e) => setSupBankUpi(e.target.value)}
                  className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex items-center justify-between gap-2">
                <label className="inline-flex items-center gap-2 font-medium text-[#334155]">
                  <input
                    type="checkbox"
                    checked={supActive}
                    onChange={(e) => setSupActive(e.target.checked)}
                    className="rounded border-[#CBD5E1]"
                  />
                  <span>Supplier Active</span>
                </label>
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">
                  Audit Change Reason
                </label>
                <input
                  type="text"
                  value={supEditReason}
                  onChange={(e) => setSupEditReason(e.target.value)}
                  placeholder="e.g. Updated credit window & bank account"
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setEditingSupplier(null)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingSupplier}
                  className="px-4 py-1.5 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white rounded font-medium cursor-pointer"
                >
                  {savingSupplier ? 'Saving...' : 'Save Distributor'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {historyTarget && (
        <EntityHistoryDrawer
          isOpen
          onClose={() => setHistoryTarget(null)}
          entityType={historyTarget.entityType}
          entityId={historyTarget.entityId}
          title={historyTarget.title}
          subtitle={historyTarget.subtitle}
        />
      )}
    </div>
  );
};
