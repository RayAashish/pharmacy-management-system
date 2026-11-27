import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Plus, Save, Trash2, Truck, UserPlus, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import {
  MedicineItemDto,
  PurchaseInvoiceDto,
  StoreSettingsDto,
  SupplierDto,
  UserRole,
} from '../types';
import { formatMoney, round2 } from '../utils/formatters';

interface PurchaseRowDraft {
  rowId: string;
  itemId: number | '';
  batchNumber: string;
  expiryDate: string;
  packsQuantity: number;
  freePacksQuantity: number;
  purchaseRatePerPack: string;
  mrpPerPack: string;
}

interface PurchaseEntryViewProps {
  storeSettings: StoreSettingsDto;
  userRole: UserRole;
}

let pRowSeq = 1;
const createEmptyRow = (): PurchaseRowDraft => ({
  rowId: `prow-${pRowSeq++}`,
  itemId: '',
  batchNumber: '',
  expiryDate: '',
  packsQuantity: 10,
  freePacksQuantity: 0,
  purchaseRatePerPack: '',
  mrpPerPack: '',
});

export const PurchaseEntryView: React.FC<PurchaseEntryViewProps> = ({
  storeSettings,
  userRole,
}) => {
  const currency = storeSettings.currencySymbol || '$';
  const canWrite = userRole === 'ADMIN' || userRole === 'PHARMACIST';

  const [suppliers, setSuppliers] = useState<SupplierDto[]>([]);
  const [catalog, setCatalog] = useState<MedicineItemDto[]>([]);
  const [recentInvoices, setRecentInvoices] = useState<PurchaseInvoiceDto[]>([]);

  const [supplierId, setSupplierId] = useState<number | ''>('');
  const [invoiceNumber, setInvoiceNumber] = useState('');
  const [invoiceDate, setInvoiceDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [notes, setNotes] = useState('');
  const [rows, setRows] = useState<PurchaseRowDraft[]>(() => [createEmptyRow()]);

  const [showSupplierModal, setShowSupplierModal] = useState(false);
  const [newSupplierName, setNewSupplierName] = useState('');
  const [newSupplierContact, setNewSupplierContact] = useState('');
  const [newSupplierPhone, setNewSupplierPhone] = useState('');
  const [newSupplierTax, setNewSupplierTax] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  const loadData = useCallback(async () => {
    try {
      const [supList, medList, invList] = await Promise.all([
        pharmaApi.listSuppliers(),
        pharmaApi.searchCatalog(),
        pharmaApi.listPurchases(),
      ]);
      setSuppliers(supList);
      setCatalog(medList);
      setRecentInvoices(invList);
      if (supList.length > 0 && supplierId === '') {
        setSupplierId(supList[0].id);
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to load purchase data',
      });
    }
  }, [supplierId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const catalogMap = useMemo(() => {
    const map = new Map<number, MedicineItemDto>();
    catalog.forEach((m) => map.set(m.id, m));
    return map;
  }, [catalog]);

  const summary = useMemo(() => {
    let subtotal = 0;
    let taxTotal = 0;
    const computedRows = rows.map((row) => {
      const med = row.itemId !== '' ? catalogMap.get(row.itemId) : undefined;
      const rate = Number.parseFloat(row.purchaseRatePerPack) || 0;
      const cost = round2(rate * row.packsQuantity);
      const taxPct = med?.taxRatePercent ?? 0;
      const tax = round2((cost * taxPct) / 100);
      const total = round2(cost + tax);
      const addedUnits = med ? (row.packsQuantity + row.freePacksQuantity) * med.unitsPerPack : 0;
      subtotal = round2(subtotal + cost);
      taxTotal = round2(taxTotal + tax);
      return { row, med, cost, tax, total, addedUnits };
    });
    return { computedRows, subtotal, taxTotal, grandTotal: round2(subtotal + taxTotal) };
  }, [rows, catalogMap]);

  const handleSavePurchase = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canWrite) {
      setFeedback({ kind: 'error', text: 'Only Admin or Pharmacist roles can post wholesale purchases.' });
      return;
    }
    if (supplierId === '' || !invoiceNumber.trim()) {
      setFeedback({ kind: 'error', text: 'Select a supplier and enter the supplier invoice number.' });
      return;
    }

    const validItems = rows.filter((r) => r.itemId !== '' && r.batchNumber.trim() && r.expiryDate);
    if (validItems.length === 0) {
      setFeedback({ kind: 'error', text: 'Complete at least one valid purchase line item.' });
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    try {
      const created = await pharmaApi.recordPurchase({
        supplierId: Number(supplierId),
        invoiceNumber: invoiceNumber.trim(),
        invoiceDate,
        notes: notes.trim(),
        items: validItems.map((r) => ({
          itemId: Number(r.itemId),
          batchNumber: r.batchNumber.trim().toUpperCase(),
          expiryDate: r.expiryDate,
          packsQuantity: r.packsQuantity,
          freePacksQuantity: r.freePacksQuantity,
          purchaseRatePerPack: Number.parseFloat(r.purchaseRatePerPack) || 0,
          mrpPerPack: Number.parseFloat(r.mrpPerPack) || 0,
        })),
      });
      setFeedback({
        kind: 'success',
        text: `Purchase ${created.invoiceNumber} posted (${created.items.length} batches updated concurrently).`,
      });
      setInvoiceNumber('');
      setNotes('');
      setRows([createEmptyRow()]);
      await loadData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to post purchase invoice',
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateSupplier = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const sup = await pharmaApi.createSupplier({
        name: newSupplierName.trim(),
        contactPerson: newSupplierContact.trim(),
        phone: newSupplierPhone.trim(),
        taxId: newSupplierTax.trim(),
        address: '',
      });
      setSuppliers((prev) => [...prev, sup]);
      setSupplierId(sup.id);
      setShowSupplierModal(false);
      setNewSupplierName('');
      setNewSupplierContact('');
      setNewSupplierPhone('');
      setNewSupplierTax('');
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to create supplier',
      });
    }
  };

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-4">
      {!canWrite && (
        <div className="px-3 py-2 rounded border border-[#FDE68A] bg-[#FFFBEB] text-xs text-[#B45309]">
          Read-only preview: Login as <strong>Pharmacist</strong> or <strong>Admin</strong> to post parallel stock purchases.
        </div>
      )}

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

      {/* Parallel Purchase Invoice Entry Form */}
      <form onSubmit={handleSavePurchase} className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Truck className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h2 className="text-sm font-semibold text-[#0F172A]">
                Parallel Purchase & Batch Stock Entry
              </h2>
              <p className="text-[11px] text-[#64748B]">
                Safe to enter wholesale invoices concurrently while front counters bill via optimistic locking.
              </p>
            </div>
          </div>

          {canWrite && (
            <button
              type="button"
              onClick={() => setShowSupplierModal(true)}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
            >
              <UserPlus className="w-3.5 h-3.5 text-[#0F766E]" />
              <span>New Supplier</span>
            </button>
          )}
        </div>

        <div className="p-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 border-b border-[#E2E8F0]">
          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Supplier *</label>
            <select
              value={supplierId}
              onChange={(e) => setSupplierId(e.target.value ? Number(e.target.value) : '')}
              className="w-full px-2.5 py-1.5 text-sm border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
            >
              {suppliers.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Supplier Invoice # *</label>
            <input
              type="text"
              required
              value={invoiceNumber}
              onChange={(e) => setInvoiceNumber(e.target.value)}
              placeholder="e.g. APX-2026-8812"
              className="w-full px-2.5 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Invoice Date *</label>
            <input
              type="date"
              required
              value={invoiceDate}
              onChange={(e) => setInvoiceDate(e.target.value)}
              className="w-full px-2.5 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Receiving Notes</label>
            <input
              type="text"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Optional delivery note"
              className="w-full px-2.5 py-1.5 text-sm border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
            />
          </div>
        </div>

        {/* Tabular Entry Grid */}
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                <th className="py-2 px-3">Medicine Item</th>
                <th className="py-2 px-2">Batch #</th>
                <th className="py-2 px-2">Expiry Date</th>
                <th className="py-2 px-2 text-right">Packs</th>
                <th className="py-2 px-2 text-right">Free</th>
                <th className="py-2 px-2 text-right">Cost/Pack</th>
                <th className="py-2 px-2 text-right">MRP/Pack</th>
                <th className="py-2 px-2 text-right">Base Units</th>
                <th className="py-2 px-3 text-right">Line Total</th>
                <th className="py-2 px-2"></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0] text-xs">
              {summary.computedRows.map(({ row, total, addedUnits }) => (
                <tr key={row.rowId}>
                  <td className="py-2 px-3 min-w-[230px]">
                    <select
                      value={row.itemId}
                      onChange={(e) => {
                        const id = e.target.value ? Number(e.target.value) : '';
                        setRows((prev) =>
                          prev.map((r) => (r.rowId === row.rowId ? { ...r, itemId: id } : r))
                        );
                      }}
                      className="w-full px-2 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                    >
                      <option value="">Select medicine...</option>
                      {catalog.map((m) => (
                        <option key={m.id} value={m.id}>
                          {m.brandName} ({m.genericSalt}) · {m.unitsPerPack}/pack
                        </option>
                      ))}
                    </select>
                  </td>
                  <td className="py-2 px-2 min-w-[120px]">
                    <input
                      type="text"
                      value={row.batchNumber}
                      onChange={(e) => {
                        const val = e.target.value;
                        setRows((prev) =>
                          prev.map((r) => (r.rowId === row.rowId ? { ...r, batchNumber: val } : r))
                        );
                      }}
                      placeholder="BATCH-01"
                      className="w-full px-2 py-1.5 font-mono-num text-xs uppercase border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2">
                    <input
                      type="date"
                      value={row.expiryDate}
                      onChange={(e) => {
                        const val = e.target.value;
                        setRows((prev) =>
                          prev.map((r) => (r.rowId === row.rowId ? { ...r, expiryDate: val } : r))
                        );
                      }}
                      className="px-2 py-1.5 font-mono-num text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2">
                    <input
                      type="number"
                      min={0}
                      value={row.packsQuantity}
                      onChange={(e) => {
                        const val = Math.max(0, Number.parseInt(e.target.value, 10) || 0);
                        setRows((prev) =>
                          prev.map((r) => (r.rowId === row.rowId ? { ...r, packsQuantity: val } : r))
                        );
                      }}
                      className="w-16 text-right font-mono-num px-2 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2">
                    <input
                      type="number"
                      min={0}
                      value={row.freePacksQuantity}
                      onChange={(e) => {
                        const val = Math.max(0, Number.parseInt(e.target.value, 10) || 0);
                        setRows((prev) =>
                          prev.map((r) =>
                            r.rowId === row.rowId ? { ...r, freePacksQuantity: val } : r
                          )
                        );
                      }}
                      className="w-14 text-right font-mono-num px-2 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2">
                    <input
                      type="number"
                      min={0}
                      step="0.01"
                      value={row.purchaseRatePerPack}
                      onChange={(e) => {
                        const val = e.target.value;
                        setRows((prev) =>
                          prev.map((r) =>
                            r.rowId === row.rowId ? { ...r, purchaseRatePerPack: val } : r
                          )
                        );
                      }}
                      placeholder="0.00"
                      className="w-20 text-right font-mono-num px-2 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2">
                    <input
                      type="number"
                      min={0}
                      step="0.01"
                      value={row.mrpPerPack}
                      onChange={(e) => {
                        const val = e.target.value;
                        setRows((prev) =>
                          prev.map((r) => (r.rowId === row.rowId ? { ...r, mrpPerPack: val } : r))
                        );
                      }}
                      placeholder="0.00"
                      className="w-20 text-right font-mono-num px-2 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                    />
                  </td>
                  <td className="py-2 px-2 text-right font-mono-num text-[#475569]">
                    +{addedUnits}
                  </td>
                  <td className="py-2 px-3 text-right font-mono-num font-semibold text-[#0F172A]">
                    {formatMoney(total, currency)}
                  </td>
                  <td className="py-2 px-2 text-right">
                    {rows.length > 1 && (
                      <button
                        type="button"
                        onClick={() => setRows((prev) => prev.filter((r) => r.rowId !== row.rowId))}
                        className="p-1 text-[#94A3B8] hover:text-[#B91C1C] cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-3">
          <button
            type="button"
            onClick={() => setRows((prev) => [...prev, createEmptyRow()])}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#0F172A] cursor-pointer"
          >
            <Plus className="w-3.5 h-3.5 text-[#0F766E]" />
            <span>Add Line Row</span>
          </button>

          <div className="flex flex-wrap items-center gap-5">
            <div className="text-xs font-mono-num text-[#475569]">
              Sub: <strong className="text-[#0F172A]">{formatMoney(summary.subtotal, currency)}</strong> · Tax:{' '}
              <strong className="text-[#0F172A]">{formatMoney(summary.taxTotal, currency)}</strong> · Total:{' '}
              <strong className="text-[#0F766E] text-sm">{formatMoney(summary.grandTotal, currency)}</strong>
            </div>

            <button
              type="submit"
              disabled={!canWrite || submitting}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-xs font-semibold text-white cursor-pointer"
            >
              <Save className="w-3.5 h-3.5" />
              <span>{submitting ? 'Posting...' : 'Post Purchase & Add Stock'}</span>
            </button>
          </div>
        </div>
      </form>

      {/* Recent Wholesale Purchases Ledger */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
        <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC]">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
            Recent Wholesale Purchase Invoices ({recentInvoices.length})
          </h3>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-[#E2E8F0] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                <th className="py-2 px-3">Invoice #</th>
                <th className="py-2 px-3">Supplier</th>
                <th className="py-2 px-3">Date</th>
                <th className="py-2 px-3">Terminal / Staff</th>
                <th className="py-2 px-3 text-right">Lines</th>
                <th className="py-2 px-3 text-right">Total</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0]">
              {recentInvoices.map((inv) => (
                <tr key={inv.id} className="hover:bg-[#F8FAFC]">
                  <td className="py-2 px-3 font-mono-num font-semibold text-[#0F172A]">
                    {inv.invoiceNumber}
                  </td>
                  <td className="py-2 px-3 text-[#334155]">{inv.supplierName}</td>
                  <td className="py-2 px-3 font-mono-num text-[#475569]">{inv.invoiceDate}</td>
                  <td className="py-2 px-3 font-mono-num text-[#64748B]">
                    {inv.terminalCode} · {inv.enteredByUsername}
                  </td>
                  <td className="py-2 px-3 text-right font-mono-num">{inv.items.length}</td>
                  <td className="py-2 px-3 text-right font-mono-num font-semibold text-[#0F766E]">
                    {formatMoney(inv.totalAmount, currency)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Quick Create Supplier Modal */}
      {showSupplierModal && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">Register Supplier</h3>
              <button type="button" onClick={() => setShowSupplierModal(false)} className="cursor-pointer">
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleCreateSupplier} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Supplier Name *</label>
                <input
                  type="text"
                  required
                  value={newSupplierName}
                  onChange={(e) => setNewSupplierName(e.target.value)}
                  className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-xs font-medium text-[#334155] mb-1">Contact Person</label>
                  <input
                    type="text"
                    value={newSupplierContact}
                    onChange={(e) => setNewSupplierContact(e.target.value)}
                    className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#334155] mb-1">Phone</label>
                  <input
                    type="text"
                    value={newSupplierPhone}
                    onChange={(e) => setNewSupplierPhone(e.target.value)}
                    className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Tax ID</label>
                <input
                  type="text"
                  value={newSupplierTax}
                  onChange={(e) => setNewSupplierTax(e.target.value)}
                  className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowSupplierModal(false)}
                  className="px-3 py-1.5 text-xs border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 text-xs bg-[#0F766E] text-white rounded font-medium cursor-pointer"
                >
                  Save Supplier
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
