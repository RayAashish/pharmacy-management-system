import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { History, Pencil, Plus, Printer, RotateCcw, Save, Sparkles, Trash2, Truck, UserPlus, Wallet, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  InsightsExpiryRiskBatch,
  InventoryItemSummaryDto,
  MedicineItemDto,
  PurchaseInvoiceDto,
  QuarantineStockLogDto,
  SaltComponentDto,
  StoreSettingsDto,
  SupplierDto,
  SupplierReturnDto,
  UserRole,
} from '../types';
import { AiInvoiceScannerWorkbench } from './AiInvoiceScannerWorkbench';
import { EntityHistoryDrawer } from './EntityHistoryDrawer';
import { MedicineCatalogFormFields, type MedicineFormValues } from './MedicineCatalogFormFields';
import { addDaysIso } from './PurchasePaymentTermsBar';
import {
  PurchaseSplitPaymentPanel,
  serializeSplitRows,
  type SplitPaymentDraftRow,
} from './PurchaseSplitPaymentPanel';
import { SupplierDebitNoteModal } from './SupplierDebitNoteModal';
import { SupplierLedgerTab } from './SupplierLedgerTab';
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

interface SupplierReturnLineDraft {
  rowId: string;
  label: string;
  batchId: number;
  quarantineLogId: number | null;
  baseUnitsReturned: number;
  maxUnits: number;
  purchaseRatePerPack: number;
  unitsPerPack: number;
  reason: string;
}

interface PurchaseEntryViewProps {
  storeSettings: StoreSettingsDto;
  userRole: UserRole;
  pendingPrnBatch?: InsightsExpiryRiskBatch | null;
  onClearPendingPrnBatch?: () => void;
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
  pendingPrnBatch,
  onClearPendingPrnBatch,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';
  const canWrite = userRole === 'ADMIN' || userRole === 'PHARMACIST';

  const [tab, setTab] = useState<'receive' | 'ai-scan' | 'returns' | 'ledger'>('receive');

  const [suppliers, setSuppliers] = useState<SupplierDto[]>([]);
  const [catalog, setCatalog] = useState<MedicineItemDto[]>([]);
  const [recentInvoices, setRecentInvoices] = useState<PurchaseInvoiceDto[]>([]);
  const [quarantineLogs, setQuarantineLogs] = useState<QuarantineStockLogDto[]>([]);
  const [inventorySummary, setInventorySummary] = useState<InventoryItemSummaryDto[]>([]);
  const [supplierReturns, setSupplierReturns] = useState<SupplierReturnDto[]>([]);
  const [latestPurchaseRates, setLatestPurchaseRates] = useState<Record<string, number>>({});
  const [previewDebitNote, setPreviewDebitNote] = useState<SupplierReturnDto | null>(null);

  const [supplierId, setSupplierId] = useState<number | ''>('');
  const [invoiceNumber, setInvoiceNumber] = useState('');
  const [invoiceDate, setInvoiceDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [notes, setNotes] = useState('');
  const [rows, setRows] = useState<PurchaseRowDraft[]>(() => [createEmptyRow()]);
  const [creditDays, setCreditDays] = useState(30);
  const [paymentSplits, setPaymentSplits] = useState<SplitPaymentDraftRow[]>([]);

  const [purchaseHistoryTarget, setPurchaseHistoryTarget] = useState<PurchaseInvoiceDto | null>(null);
  const [editingPurchase, setEditingPurchase] = useState<PurchaseInvoiceDto | null>(null);
  const [editInvNumber, setEditInvNumber] = useState('');
  const [editInvDate, setEditInvDate] = useState('');
  const [editCreditDays, setEditCreditDays] = useState(30);
  const [editDueDate, setEditDueDate] = useState('');
  const [editNotes, setEditNotes] = useState('');
  const [editReason, setEditReason] = useState('');
  const [savingEditPurchase, setSavingEditPurchase] = useState(false);

  // Supplier Return (PRN) form state
  const [prnSupplierId, setPrnSupplierId] = useState<number | ''>('');
  const [prnDate, setPrnDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [prnNotes, setPrnNotes] = useState('');
  const [prnAdjustPayable, setPrnAdjustPayable] = useState(true);
  const [prnLines, setPrnLines] = useState<SupplierReturnLineDraft[]>([]);
  const [pickerItemId, setPickerItemId] = useState<number | ''>('');
  const [pickerBatchId, setPickerBatchId] = useState<number | ''>('');

  const [showSupplierModal, setShowSupplierModal] = useState(false);
  const [newSupplierName, setNewSupplierName] = useState('');
  const [newSupplierContact, setNewSupplierContact] = useState('');
  const [newSupplierPhone, setNewSupplierPhone] = useState('');
  const [newSupplierTax, setNewSupplierTax] = useState('');
  const [newSupplierCreditDays, setNewSupplierCreditDays] = useState(30);
  const [newSupplierBankUpi, setNewSupplierBankUpi] = useState('');

  const [showQuickMedModal, setShowQuickMedModal] = useState(false);
  const [knownSalts, setKnownSalts] = useState<SaltComponentDto[]>([]);
  const [savingQuickMed, setSavingQuickMed] = useState(false);
  const [quickMedForm, setQuickMedForm] = useState<MedicineFormValues>({
    sku: '',
    barcode: '',
    brandName: '',
    manufacturer: '',
    saltComponents: [{ saltName: '', strength: '' }],
    isSaltNotApplicable: false,
    defaultCourseDays: '',
    dosageForm: 'TABLET',
    unitType: 'STRIP',
    unitsPerPack: 10,
    hsnOrCategoryCode: 'HSN-3004',
    taxRatePercent: 0,
    drugSchedule: 'GENERAL',
    reorderLevelBaseUnits: 20,
  });

  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  const loadData = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    try {
      const [supList, medList, invList, qList, stockList, srList, rateMap] = await Promise.all([
        pharmaApi.listSuppliers(),
        pharmaApi.searchCatalog(),
        pharmaApi.listPurchases(),
        pharmaApi.listQuarantine('PENDING_SUPPLIER_RETURN'),
        pharmaApi.listInventory(),
        pharmaApi.listSupplierReturns(),
        pharmaApi.getLatestPurchaseRates().catch(() => ({})),
      ]);
      setSuppliers(supList);
      setCatalog(medList);
      setRecentInvoices(invList);
      setQuarantineLogs(qList);
      setInventorySummary(stockList);
      setSupplierReturns(srList);
      setLatestPurchaseRates(rateMap);
      if (supList.length > 0 && supplierId === '') {
        setSupplierId(supList[0].id);
      }
      if (supList.length > 0 && prnSupplierId === '') {
        setPrnSupplierId(supList[0].id);
      }
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load purchase data',
        });
      }
    }
  }, [supplierId, prnSupplierId]);

  useEffect(() => {
    void loadData();
    return subscribeRealtime(['PURCHASES', 'INVENTORY', 'POS', 'RECONNECTED'], () => {
      void loadData({ silent: true });
    });
  }, [loadData]);

  useEffect(() => {
    if (!pendingPrnBatch || inventorySummary.length === 0) return;
    setTab('returns');
    if (pendingPrnBatch.lastSupplierId) {
      setPrnSupplierId(pendingPrnBatch.lastSupplierId);
    }
    const summary = inventorySummary.find((s) => s.item.id === pendingPrnBatch.itemId);
    const batch = summary?.batches.find((b) => b.id === pendingPrnBatch.batchId);
    if (summary && batch && batch.baseUnitsAvailable > 0) {
      setPrnLines((prev) => {
        if (prev.some((l) => l.quarantineLogId === null && l.batchId === batch.id)) {
          return prev;
        }
        return [
          ...prev,
          {
            rowId: `prn-b-${batch.id}`,
            label: `${summary.item.brandName} · Batch ${batch.batchNumber} (${batch.expiryStatus})`,
            batchId: batch.id,
            quarantineLogId: null,
            baseUnitsReturned: batch.baseUnitsAvailable,
            maxUnits: batch.baseUnitsAvailable,
            purchaseRatePerPack: batch.purchaseRatePerPack,
            unitsPerPack: batch.unitsPerPackSnapshot,
            reason: `Near-expiry PRN return (Exp ${pendingPrnBatch.expiryDate})`,
          },
        ];
      });
    }
    onClearPendingPrnBatch?.();
  }, [pendingPrnBatch, inventorySummary, onClearPendingPrnBatch]);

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

  useEffect(() => {
    const sup = suppliers.find((s) => s.id === Number(supplierId));
    setCreditDays(sup?.defaultCreditDays ?? 30);
  }, [supplierId, suppliers]);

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

    const serializedSplits = serializeSplitRows(paymentSplits);
    const totalPaidNow = round2(serializedSplits.reduce((sum, s) => sum + s.amount, 0));
    if (summary.grandTotal > 0 && totalPaidNow > summary.grandTotal + 0.01) {
      setFeedback({ kind: 'error', text: 'Total upfront payment splits cannot exceed invoice grand total.' });
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    try {
      const dueDateIso = addDaysIso(invoiceDate, creditDays);
      const created = await pharmaApi.recordPurchase({
        supplierId: Number(supplierId),
        invoiceNumber: invoiceNumber.trim(),
        invoiceDate,
        notes: notes.trim(),
        paymentMode:
          serializedSplits.length === 0
            ? 'CREDIT'
            : serializedSplits.length === 1
              ? serializedSplits[0].paymentMode
              : 'MIXED_SPLIT',
        amountPaid: totalPaidNow,
        creditDays,
        dueDate: dueDateIso,
        paymentReference: serializedSplits.find((s) => s.referenceNumber)?.referenceNumber ?? undefined,
        paymentSplits: serializedSplits,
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
        text: `Purchase ${created.invoiceNumber} posted (${created.paymentStatus || 'POSTED'} · balance payable ${formatMoney(created.balancePayable ?? 0, currency)}).`,
      });
      setInvoiceNumber('');
      setNotes('');
      setRows([createEmptyRow()]);
      setPaymentSplits([]);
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

  const openEditPurchaseModal = (inv: PurchaseInvoiceDto) => {
    setEditingPurchase(inv);
    setEditInvNumber(inv.invoiceNumber);
    setEditInvDate(inv.invoiceDate);
    setEditCreditDays(inv.creditDays ?? 30);
    setEditDueDate(inv.dueDate ?? addDaysIso(inv.invoiceDate, inv.creditDays ?? 30));
    setEditNotes(inv.notes || '');
    setEditReason('');
  };

  const handleSavePurchaseEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingPurchase || !editInvNumber.trim()) return;
    setSavingEditPurchase(true);
    setFeedback(null);
    try {
      const updated = await pharmaApi.updatePurchaseMetadata(editingPurchase.id, {
        invoiceNumber: editInvNumber.trim(),
        invoiceDate: editInvDate,
        creditDays: editCreditDays,
        dueDate: editDueDate || null,
        notes: editNotes.trim(),
        reason: editReason.trim() || null,
      });
      setFeedback({
        kind: 'success',
        text: `Updated purchase invoice ${updated.invoiceNumber} (audit revision logged).`,
      });
      setEditingPurchase(null);
      await loadData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to update purchase metadata',
      });
    } finally {
      setSavingEditPurchase(false);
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
        defaultCreditDays: Math.max(0, newSupplierCreditDays || 30),
        gstVatNumber: newSupplierTax.trim() || undefined,
        bankOrUpiDetails: newSupplierBankUpi.trim() || undefined,
      });
      setSuppliers((prev) => [...prev, sup]);
      setSupplierId(sup.id);
      setShowSupplierModal(false);
      setNewSupplierName('');
      setNewSupplierContact('');
      setNewSupplierPhone('');
      setNewSupplierTax('');
      setNewSupplierCreditDays(30);
      setNewSupplierBankUpi('');
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to create supplier',
      });
    }
  };

  const openQuickMedModal = () => {
    void pharmaApi.listCatalogSalts().then(setKnownSalts).catch(() => {});
    setQuickMedForm({
      sku: '',
      barcode: '',
      brandName: '',
      manufacturer: '',
      saltComponents: [{ saltName: '', strength: '' }],
      isSaltNotApplicable: false,
      defaultCourseDays: '',
      dosageForm: 'TABLET',
      unitType: 'STRIP',
      unitsPerPack: 10,
      hsnOrCategoryCode: 'HSN-3004',
      taxRatePercent: 0,
      drugSchedule: 'GENERAL',
      reorderLevelBaseUnits: 20,
    });
    setShowQuickMedModal(true);
  };

  const handleCreateQuickMedicine = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanedSalts = quickMedForm.isSaltNotApplicable
      ? []
      : quickMedForm.saltComponents
          .filter((s) => s.saltName.trim().length > 0)
          .map((s) => ({ saltName: s.saltName.trim(), strength: s.strength.trim() }));
    if (!quickMedForm.isSaltNotApplicable && cleanedSalts.length === 0) {
      setFeedback({
        kind: 'error',
        text: 'Add at least one active salt or mark salt combination as N/A.',
      });
      return;
    }
    const canonicalSalt = quickMedForm.isSaltNotApplicable
      ? 'N/A'
      : cleanedSalts
          .map((s) => (s.strength ? `${s.saltName} ${s.strength}` : s.saltName))
          .join(' + ');

    setSavingQuickMed(true);
    try {
      const created = await pharmaApi.createMedicine({
        sku: quickMedForm.sku.trim(),
        barcode: quickMedForm.barcode.trim() || null,
        brandName: quickMedForm.brandName.trim(),
        genericSalt: canonicalSalt,
        saltComponents: cleanedSalts,
        isSaltNotApplicable: quickMedForm.isSaltNotApplicable,
        defaultCourseDays: quickMedForm.defaultCourseDays.trim()
          ? Math.max(1, Number.parseInt(quickMedForm.defaultCourseDays, 10) || 1)
          : null,
        manufacturer: quickMedForm.manufacturer.trim(),
        dosageForm: quickMedForm.dosageForm,
        unitType: quickMedForm.unitType,
        unitsPerPack: quickMedForm.unitsPerPack,
        hsnOrCategoryCode: quickMedForm.hsnOrCategoryCode.trim() || 'HSN-3004',
        taxRatePercent: quickMedForm.taxRatePercent,
        drugSchedule: quickMedForm.drugSchedule,
        reorderLevelBaseUnits: quickMedForm.reorderLevelBaseUnits,
        active: true,
      });
      setCatalog((prev) => [created, ...prev]);
      setRows((prev) => {
        const emptyIdx = prev.findIndex((r) => r.itemId === '');
        if (emptyIdx >= 0) {
          return prev.map((r, i) => (i === emptyIdx ? { ...r, itemId: created.id } : r));
        }
        return [...prev, { ...createEmptyRow(), itemId: created.id }];
      });
      setShowQuickMedModal(false);
      setFeedback({
        kind: 'success',
        text: `Added medicine "${created.brandName}" (${created.genericSalt}) to catalog and selected in purchase row.`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to create medicine',
      });
    } finally {
      setSavingQuickMed(false);
    }
  };

  const addQuarantineLine = (q: QuarantineStockLogDto) => {
    if (prnLines.some((l) => l.quarantineLogId === q.id)) return;
    setPrnLines((prev) => [
      ...prev,
      {
        rowId: `prn-q-${q.id}`,
        label: `${q.brandName} · Batch ${q.batchNumber} (Quarantine ${q.sourceType})`,
        batchId: q.batchId,
        quarantineLogId: q.id,
        baseUnitsReturned: q.baseUnits,
        maxUnits: q.baseUnits,
        purchaseRatePerPack: q.purchaseRatePerPack,
        unitsPerPack: q.unitsPerPack,
        reason: q.reason || 'Quarantine return to supplier',
      },
    ]);
  };

  const addBatchReturnLine = () => {
    const summary = inventorySummary.find((s) => s.item.id === Number(pickerItemId));
    const batch = summary?.batches.find((b) => b.id === Number(pickerBatchId));
    if (!summary || !batch || batch.baseUnitsAvailable <= 0) return;
    if (prnLines.some((l) => l.quarantineLogId === null && l.batchId === batch.id)) return;
    setPrnLines((prev) => [
      ...prev,
      {
        rowId: `prn-b-${batch.id}`,
        label: `${summary.item.brandName} · Batch ${batch.batchNumber} (${batch.expiryStatus})`,
        batchId: batch.id,
        quarantineLogId: null,
        baseUnitsReturned: batch.baseUnitsAvailable,
        maxUnits: batch.baseUnitsAvailable,
        purchaseRatePerPack: batch.purchaseRatePerPack,
        unitsPerPack: batch.unitsPerPackSnapshot,
        reason:
          batch.expiryStatus === 'EXPIRED'
            ? `Expired batch (${batch.expiryDate})`
            : 'Supplier return debit note',
      },
    ]);
  };

  const handleCreateSupplierReturn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canWrite || prnSupplierId === '' || prnLines.length === 0) return;
    setSubmitting(true);
    setFeedback(null);
    try {
      const created = await pharmaApi.createSupplierReturn({
        supplierId: Number(prnSupplierId),
        returnDate: prnDate,
        notes: prnNotes.trim(),
        adjustAgainstPayable: prnAdjustPayable,
        items: prnLines.map((l) => ({
          batchId: l.batchId,
          quarantineLogId: l.quarantineLogId,
          baseUnitsReturned: l.baseUnitsReturned,
          reason: l.reason,
        })),
      });
      setPrnLines([]);
      setPrnNotes('');
      setPreviewDebitNote(created);
      const offsetMsg =
        created.adjustAgainstPayable && (created.creditOffsetApplied ?? 0) > 0
          ? ` (Supplier payable reduced by ${formatMoney(created.creditOffsetApplied ?? 0, currency)})`
          : '';
      setFeedback({
        kind: 'success',
        text: `Issued Supplier Debit Note ${created.debitNoteNumber} (${formatMoney(created.totalAmount, currency)})${offsetMsg}.`,
      });
      await loadData();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to issue supplier debit note',
      });
    } finally {
      setSubmitting(false);
    }
  };

  const selectedPickerSummary = inventorySummary.find((s) => s.item.id === Number(pickerItemId));

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-4">
      <div className="bg-white border border-[#E2E8F0] rounded-lg px-3 py-2 flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-1.5 text-xs font-medium">
          <button
            type="button"
            onClick={() => setTab('receive')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded cursor-pointer ${
              tab === 'receive' ? 'bg-[#0F766E] text-white' : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <Truck className="w-3.5 h-3.5" />
            <span>Receive Wholesale Purchase</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('ai-scan')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded cursor-pointer ${
              tab === 'ai-scan' ? 'bg-[#0F766E] text-white' : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <Sparkles className="w-3.5 h-3.5" />
            <span>Scan / Upload Bill (AI)</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('returns')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded cursor-pointer ${
              tab === 'returns' ? 'bg-[#0F766E] text-white' : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Supplier Returns & Debit Notes (PRN)</span>
            {quarantineLogs.length > 0 && (
              <span className="font-mono-num px-1.5 py-0.5 rounded bg-amber-100 text-[#B45309] text-[10px] font-bold">
                {quarantineLogs.length} Quarantine
              </span>
            )}
          </button>
          <button
            type="button"
            onClick={() => setTab('ledger')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded cursor-pointer ${
              tab === 'ledger' ? 'bg-[#0F766E] text-white' : 'text-[#475569] hover:bg-[#F8FAFC]'
            }`}
          >
            <Wallet className="w-3.5 h-3.5" />
            <span>Supplier Ledger &amp; Payables</span>
          </button>
        </div>
      </div>

      {!canWrite && (
        <div className="px-3 py-2 rounded border border-[#FDE68A] bg-[#FFFBEB] text-xs text-[#B45309]">
          Read-only preview: Login as <strong>Pharmacist</strong> or <strong>Admin</strong> to post wholesale purchases or supplier debit notes.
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

      {tab === 'ledger' ? (
        <SupplierLedgerTab
          suppliers={suppliers}
          currency={currency}
          canWrite={canWrite}
          onRefreshAll={loadData}
          onFeedback={setFeedback}
        />
      ) : tab === 'ai-scan' ? (
        <AiInvoiceScannerWorkbench
          storeSettings={storeSettings}
          suppliers={suppliers}
          catalog={catalog}
          canWrite={canWrite}
          onFeedback={setFeedback}
          onCommitted={async (created) => {
            setFeedback({
              kind: 'success',
              text: `AI-Verified Purchase ${created.invoiceNumber} posted (${created.items.length} batch lines updated atomically).`,
            });
            setTab('receive');
            await loadData();
          }}
        />
      ) : tab === 'receive' ? (
        <>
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
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={openQuickMedModal}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#0F766E] bg-[#F0FDFA] hover:bg-[#CCFBF1] text-xs font-medium text-[#0F766E] cursor-pointer"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Quick Medicine</span>
              </button>
              <button
                type="button"
                onClick={() => setShowSupplierModal(true)}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#334155] cursor-pointer"
              >
                <UserPlus className="w-3.5 h-3.5 text-[#0F766E]" />
                <span>New Supplier</span>
              </button>
            </div>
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
                    <div>{formatMoney(total, currency)}</div>
                    {(() => {
                      const buyNum = Number.parseFloat(row.purchaseRatePerPack) || 0;
                      const effBuy =
                        buyNum > 0 && row.packsQuantity > 0
                          ? (buyNum * row.packsQuantity) / Math.max(1, row.packsQuantity + row.freePacksQuantity)
                          : buyNum;
                      const mrpNum = Number.parseFloat(row.mrpPerPack) || 0;
                      const marginPct = mrpNum > 0 && effBuy > 0 ? ((mrpNum - effBuy) / mrpNum) * 100 : null;
                      const prevRate = row.itemId !== '' ? latestPurchaseRates[String(row.itemId)] : undefined;
                      const hikePct =
                        prevRate && prevRate > 0 && effBuy > prevRate + 0.01
                          ? ((effBuy - prevRate) / prevRate) * 100
                          : null;
                      return (
                        <div className="flex flex-wrap justify-end gap-1 mt-0.5 text-[10px]">
                          {marginPct != null && (
                            <span
                              className={`px-1 rounded font-semibold ${
                                marginPct >= 20
                                  ? 'bg-[#ECFDF5] text-[#047857]'
                                  : marginPct >= 10
                                    ? 'bg-[#FFFBEB] text-[#B45309]'
                                    : 'bg-[#FEF2F2] text-[#B91C1C]'
                              }`}
                            >
                              {marginPct.toFixed(1)}% Margin
                            </span>
                          )}
                          {hikePct != null && (
                            <span
                              title={`Previous batch rate: ${formatMoney(prevRate!, currency)}`}
                              className="px-1 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] font-semibold"
                            >
                              +{hikePct.toFixed(1)}% Hike
                            </span>
                          )}
                        </div>
                      );
                    })()}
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

        <div className="px-4 py-3 border-t border-[#E2E8F0]">
          <PurchaseSplitPaymentPanel
            title="Upfront Payment Splits & Wholesale Credit Terms"
            totalAmount={summary.grandTotal}
            currency={currency}
            splits={paymentSplits}
            onSplitsChange={setPaymentSplits}
            allowCreditPresets
            creditDays={creditDays}
            onCreditDaysChange={setCreditDays}
            invoiceDate={invoiceDate}
          />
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
                <th className="py-2 px-3">Date / Due</th>
                <th className="py-2 px-3">Payment Status &amp; Splits</th>
                <th className="py-2 px-3">Terminal / Staff</th>
                <th className="py-2 px-3 text-right">Lines</th>
                <th className="py-2 px-3 text-right">Due / Total</th>
                <th className="py-2 px-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0]">
              {recentInvoices.map((inv) => {
                const due = inv.balancePayable ?? 0;
                return (
                  <tr key={inv.id} className="hover:bg-[#F8FAFC]">
                    <td className="py-2 px-3 font-mono-num font-semibold text-[#0F172A]">
                      {inv.invoiceNumber}
                    </td>
                    <td className="py-2 px-3 text-[#334155]">{inv.supplierName}</td>
                    <td className="py-2 px-3 font-mono-num text-[#475569]">
                      {inv.invoiceDate}
                      {inv.dueDate && (
                        <span className="block text-[10px] text-[#64748B]">Due {inv.dueDate}</span>
                      )}
                    </td>
                    <td className="py-2 px-3 space-y-1">
                      <span
                        className={`inline-block px-1.5 py-0.5 rounded text-[10px] font-semibold ${
                          inv.paymentStatus === 'PAID'
                            ? 'bg-[#DCFCE7] text-[#15803D]'
                            : inv.paymentStatus === 'PARTIAL_CREDIT'
                              ? 'bg-[#FEF3C7] text-[#B45309]'
                              : 'bg-[#FEE2E2] text-[#B91C1C]'
                        }`}
                      >
                        {inv.paymentStatus || 'PAID'}
                      </span>
                      {inv.paymentSplits && inv.paymentSplits.length > 0 && (
                        <div className="flex flex-wrap gap-1">
                          {inv.paymentSplits.map((sp) => (
                            <span
                              key={sp.id}
                              className="px-1.5 py-0.5 rounded bg-[#F1F5F9] border border-[#E2E8F0] text-[10px] font-mono-num text-[#334155]"
                            >
                              {sp.paymentMode}: {formatMoney(sp.amount, currency)}
                              {sp.referenceNumber ? ` (${sp.referenceNumber})` : ''}
                            </span>
                          ))}
                        </div>
                      )}
                    </td>
                    <td className="py-2 px-3 font-mono-num text-[#64748B]">
                      {inv.terminalCode} · {inv.enteredByUsername}
                    </td>
                    <td className="py-2 px-3 text-right font-mono-num">{inv.items.length}</td>
                    <td className="py-2 px-3 text-right font-mono-num font-semibold text-[#0F766E]">
                      {due > 0 && (
                        <span className="block text-[10px] text-[#B91C1C]">
                          Due {formatMoney(due, currency)}
                        </span>
                      )}
                      {formatMoney(inv.totalAmount, currency)}
                    </td>
                    <td className="py-2 px-3 text-right whitespace-nowrap">
                      <div className="inline-flex items-center gap-1">
                        {canWrite && (
                          <button
                            type="button"
                            onClick={() => openEditPurchaseModal(inv)}
                            title="Edit invoice number / dates / notes"
                            className="p-1 rounded border border-[#E2E8F0] hover:bg-[#F1F5F9] text-[#475569] cursor-pointer"
                          >
                            <Pencil className="w-3.5 h-3.5" />
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => setPurchaseHistoryTarget(inv)}
                          title="View purchase audit history"
                          className="p-1 rounded border border-[#E2E8F0] hover:bg-[#F0FDFA] text-[#0F766E] cursor-pointer"
                        >
                          <History className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>
        </>
      ) : (
        <div className="space-y-4">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
            {/* Left: Quarantine Pool + Expired/Shelf Batch Picker */}
            <div className="lg:col-span-5 space-y-4">
              <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
                <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#FFFBEB] flex items-center justify-between">
                  <div>
                    <h3 className="text-xs font-semibold text-[#B45309] uppercase">
                      Quarantine Stock Pending Supplier Return ({quarantineLogs.length})
                    </h3>
                    <p className="text-[11px] text-[#78350F]">
                      Returned damaged/expired units isolated from resellable shelf FEFO stock
                    </p>
                  </div>
                </div>
                {quarantineLogs.length === 0 ? (
                  <div className="p-4 text-xs text-[#64748B]">
                    No pending quarantine stock. Damaged or expired sales returns appear here automatically.
                  </div>
                ) : (
                  <div className="divide-y divide-[#F1F5F9] max-h-[280px] overflow-y-auto">
                    {quarantineLogs.map((q) => {
                      const alreadyAdded = prnLines.some((l) => l.quarantineLogId === q.id);
                      return (
                        <div key={q.id} className="p-3 flex items-center justify-between gap-2 text-xs">
                          <div className="min-w-0">
                            <div className="font-semibold text-[#0F172A] truncate">
                              {q.brandName}{' '}
                              <span className="font-mono-num text-[11px] text-[#64748B]">· {q.batchNumber}</span>
                            </div>
                            <div className="text-[11px] text-[#64748B] truncate">
                              {q.unitsDisplay} ({q.baseUnits} units) · Exp {q.expiryDate} · {q.sourceType}
                            </div>
                            <div className="text-[10px] text-[#94A3B8] truncate">{q.reason}</div>
                          </div>
                          <button
                            type="button"
                            disabled={!canWrite || alreadyAdded}
                            onClick={() => addQuarantineLine(q)}
                            className="shrink-0 px-2.5 py-1 rounded border border-[#0F766E] text-[#0F766E] hover:bg-[#F0FDFA] disabled:opacity-40 text-[11px] font-medium cursor-pointer"
                          >
                            {alreadyAdded ? 'Added' : '+ Add PRN'}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              <div className="bg-white border border-[#E2E8F0] rounded-lg p-4 space-y-3">
                <div>
                  <h3 className="text-xs font-semibold text-[#0F172A] uppercase">
                    Add Expired or Shelf Batch Directly
                  </h3>
                  <p className="text-[11px] text-[#64748B]">
                    Pull slow-moving or expired shelf stock directly onto a supplier debit note.
                  </p>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
                  <select
                    value={pickerItemId}
                    onChange={(e) => {
                      const val = e.target.value ? Number(e.target.value) : '';
                      setPickerItemId(val);
                      setPickerBatchId('');
                    }}
                    className="h-9 px-2.5 rounded border border-[#CBD5E1] bg-white text-xs"
                  >
                    <option value="">Select medicine...</option>
                    {inventorySummary
                      .filter((s) => s.batches.some((b) => b.baseUnitsAvailable > 0))
                      .map((s) => (
                        <option key={s.item.id} value={s.item.id}>
                          {s.item.brandName} ({s.formattedAvailable})
                        </option>
                      ))}
                  </select>
                  <select
                    value={pickerBatchId}
                    disabled={!selectedPickerSummary}
                    onChange={(e) => setPickerBatchId(e.target.value ? Number(e.target.value) : '')}
                    className="h-9 px-2.5 rounded border border-[#CBD5E1] bg-white text-xs disabled:opacity-50"
                  >
                    <option value="">Select batch...</option>
                    {(selectedPickerSummary?.batches ?? [])
                      .filter((b) => b.baseUnitsAvailable > 0)
                      .map((b) => (
                        <option key={b.id} value={b.id}>
                          {b.batchNumber} · {b.formattedRemaining} · {b.expiryStatus} ({b.expiryDate})
                        </option>
                      ))}
                  </select>
                </div>
                <button
                  type="button"
                  disabled={!canWrite || pickerItemId === '' || pickerBatchId === ''}
                  onClick={addBatchReturnLine}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] disabled:opacity-40 text-xs font-medium text-[#0F172A] cursor-pointer"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Shelf Batch to Debit Note</span>
                </button>
              </div>
            </div>

            {/* Right: Draft Debit Note Form */}
            <form
              onSubmit={handleCreateSupplierReturn}
              className="lg:col-span-7 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden"
            >
              <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <RotateCcw className="w-4 h-4 text-[#0F766E]" />
                  <div>
                    <h2 className="text-sm font-semibold text-[#0F172A]">
                      Issue Supplier Return & Debit Note (PRN)
                    </h2>
                    <p className="text-[11px] text-[#64748B]">
                      Generates sequential PRN debit note and settles selected quarantine or shelf stock
                    </p>
                  </div>
                </div>
              </div>

              <div className="p-4 space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                  <label className="space-y-1">
                    <span className="font-medium text-[#475569]">Wholesale Supplier</span>
                    <select
                      value={prnSupplierId}
                      onChange={(e) => setPrnSupplierId(e.target.value ? Number(e.target.value) : '')}
                      className="w-full h-9 px-2.5 rounded border border-[#CBD5E1] bg-white"
                      required
                    >
                      <option value="">Select supplier...</option>
                      {suppliers.map((sup) => (
                        <option key={sup.id} value={sup.id}>
                          {sup.name}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="space-y-1">
                    <span className="font-medium text-[#475569]">Return Date</span>
                    <input
                      type="date"
                      value={prnDate}
                      onChange={(e) => setPrnDate(e.target.value)}
                      className="w-full h-9 px-2.5 rounded border border-[#CBD5E1] bg-white font-mono-num"
                      required
                    />
                  </label>
                  <label className="space-y-1">
                    <span className="font-medium text-[#475569]">Debit Note Remarks</span>
                    <input
                      type="text"
                      value={prnNotes}
                      onChange={(e) => setPrnNotes(e.target.value)}
                      placeholder="Expiry / Transit damage claim"
                      className="w-full h-9 px-2.5 rounded border border-[#CBD5E1] bg-white"
                    />
                  </label>
                </div>

                <div className="border border-[#E2E8F0] rounded overflow-x-auto">
                  <table className="w-full text-left border-collapse text-xs">
                    <thead>
                      <tr className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[10px] uppercase text-[#64748B]">
                        <th className="py-2 px-3">Item & Batch</th>
                        <th className="py-2 px-2">Reason</th>
                        <th className="py-2 px-2 text-right">Base Units</th>
                        <th className="py-2 px-2 text-right">Est. Debit</th>
                        <th className="py-2 px-2 text-right">Action</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[#F1F5F9]">
                      {prnLines.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="py-6 text-center text-[#64748B]">
                            Add items from Quarantine Stock or the Shelf Batch picker on the left.
                          </td>
                        </tr>
                      ) : (
                        prnLines.map((line) => {
                          const estDebit = round2(
                            (line.purchaseRatePerPack / Math.max(1, line.unitsPerPack)) * line.baseUnitsReturned
                          );
                          return (
                            <tr key={line.rowId}>
                              <td className="py-2 px-3 font-medium text-[#0F172A]">
                                <div>{line.label}</div>
                                <div className="text-[10px] text-[#64748B] font-mono-num">
                                  Max: {line.maxUnits} units · Rate {formatMoney(line.purchaseRatePerPack, currency)}/pack
                                </div>
                              </td>
                              <td className="py-2 px-2">
                                <input
                                  type="text"
                                  value={line.reason}
                                  onChange={(e) =>
                                    setPrnLines((prev) =>
                                      prev.map((l) => (l.rowId === line.rowId ? { ...l, reason: e.target.value } : l))
                                    )
                                  }
                                  className="w-full h-8 px-2 rounded border border-[#CBD5E1] text-xs"
                                />
                              </td>
                              <td className="py-2 px-2 text-right">
                                <input
                                  type="number"
                                  min={1}
                                  max={line.maxUnits}
                                  value={line.baseUnitsReturned}
                                  disabled={line.quarantineLogId !== null}
                                  onChange={(e) => {
                                    const next = Math.max(
                                      1,
                                      Math.min(line.maxUnits, Number.parseInt(e.target.value, 10) || 1)
                                    );
                                    setPrnLines((prev) =>
                                      prev.map((l) =>
                                        l.rowId === line.rowId ? { ...l, baseUnitsReturned: next } : l
                                      )
                                    );
                                  }}
                                  className="w-20 h-8 px-2 rounded border border-[#CBD5E1] text-right font-mono-num disabled:bg-[#F8FAFC]"
                                />
                              </td>
                              <td className="py-2 px-2 text-right font-mono-num font-semibold text-[#0F766E]">
                                {formatMoney(estDebit, currency)}
                              </td>
                              <td className="py-2 px-2 text-right">
                                <button
                                  type="button"
                                  onClick={() => setPrnLines((prev) => prev.filter((l) => l.rowId !== line.rowId))}
                                  className="p-1 rounded text-[#B91C1C] hover:bg-[#FEF2F2] cursor-pointer"
                                >
                                  <Trash2 className="w-3.5 h-3.5" />
                                </button>
                              </td>
                            </tr>
                          );
                        })
                      )}
                    </tbody>
                  </table>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-[#E2E8F0]">
                  <div className="space-y-1">
                    <div className="text-xs text-[#64748B]">
                      Selected lines: <span className="font-mono-num font-semibold text-[#0F172A]">{prnLines.length}</span>
                    </div>
                    <label className="inline-flex items-center gap-1.5 text-xs font-medium text-[#0F766E] cursor-pointer">
                      <input
                        type="checkbox"
                        checked={prnAdjustPayable}
                        onChange={(e) => setPrnAdjustPayable(e.target.checked)}
                        className="rounded border-[#CBD5E1]"
                      />
                      <span>Adjust / Deduct from Supplier Payable Balance</span>
                    </label>
                  </div>
                  <button
                    type="submit"
                    disabled={!canWrite || submitting || prnLines.length === 0 || prnSupplierId === ''}
                    className="inline-flex items-center gap-1.5 px-4 py-2 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-45 text-white text-xs font-medium cursor-pointer"
                  >
                    <Save className="w-3.5 h-3.5" />
                    <span>{submitting ? 'Issuing Debit Note...' : 'Issue Supplier Debit Note'}</span>
                  </button>
                </div>
              </div>
            </form>
          </div>

          {/* Supplier Return Debit Notes History */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
            <div className="px-4 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC]">
              <h3 className="text-xs font-semibold text-[#0F172A] uppercase">
                Issued Supplier Return Debit Notes ({supplierReturns.length})
              </h3>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="border-b border-[#E2E8F0] text-[10px] uppercase text-[#64748B] bg-[#F8FAFC]">
                    <th className="py-2 px-3">Debit Note #</th>
                    <th className="py-2 px-3">Date</th>
                    <th className="py-2 px-3">Supplier</th>
                    <th className="py-2 px-3">Counter · User</th>
                    <th className="py-2 px-3 text-right">Lines</th>
                    <th className="py-2 px-3 text-right">Total Debit</th>
                    <th className="py-2 px-3 text-right">Print</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#F1F5F9]">
                  {supplierReturns.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="py-6 text-center text-[#64748B]">
                        No supplier return debit notes issued yet.
                      </td>
                    </tr>
                  ) : (
                    supplierReturns.map((sr) => (
                      <tr key={sr.id} className="hover:bg-[#F8FAFC]">
                        <td className="py-2 px-3 font-mono-num font-semibold text-[#B45309]">
                          {sr.debitNoteNumber}
                        </td>
                        <td className="py-2 px-3 font-mono-num">{sr.returnDate}</td>
                        <td className="py-2 px-3 font-medium">{sr.supplierName}</td>
                        <td className="py-2 px-3 text-[#64748B]">
                          {sr.terminalDisplayName || sr.terminalCode} · {sr.createdBy}
                        </td>
                        <td className="py-2 px-3 text-right font-mono-num">{sr.items.length}</td>
                        <td className="py-2 px-3 text-right font-mono-num font-semibold text-[#0F766E]">
                          {formatMoney(sr.totalAmount, currency)}
                        </td>
                        <td className="py-2 px-3 text-right">
                          <button
                            type="button"
                            onClick={() => setPreviewDebitNote(sr)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                          >
                            <Printer className="w-3 h-3" />
                            <span>Debit Note</span>
                          </button>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {previewDebitNote && (
        <SupplierDebitNoteModal
          supplierReturn={previewDebitNote}
          onClose={() => setPreviewDebitNote(null)}
        />
      )}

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
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-xs font-medium text-[#334155] mb-1">Tax / GST / VAT ID</label>
                  <input
                    type="text"
                    value={newSupplierTax}
                    onChange={(e) => setNewSupplierTax(e.target.value)}
                    className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#334155] mb-1">Default Credit Terms (Days)</label>
                  <input
                    type="number"
                    min={0}
                    value={newSupplierCreditDays}
                    onChange={(e) => setNewSupplierCreditDays(Math.max(0, Number(e.target.value) || 0))}
                    className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Bank / UPI Settlement Details</label>
                <input
                  type="text"
                  value={newSupplierBankUpi}
                  onChange={(e) => setNewSupplierBankUpi(e.target.value)}
                  placeholder="Optional A/C #, IFSC or UPI ID"
                  className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded"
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

      {/* Quick Create Medicine Modal with Smart SKU, USB Barcode & HSN */}
      {showQuickMedModal && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-xl overflow-hidden shadow-lg max-h-[92vh] overflow-y-auto">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Quick Create Medicine (Catalog + Multi-Salt)
              </h3>
              <button
                type="button"
                onClick={() => setShowQuickMedModal(false)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleCreateQuickMedicine} className="p-4 space-y-3 text-xs">
              <MedicineCatalogFormFields
                key="QUICK-NEW"
                value={quickMedForm}
                onChange={setQuickMedForm}
                knownSalts={knownSalts}
                isNewItem
                compact
                saltListId="quickmed-salts-datalist"
              />

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowQuickMedModal(false)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingQuickMed}
                  className="px-4 py-1.5 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white rounded font-medium cursor-pointer"
                >
                  {savingQuickMed ? 'Saving...' : 'Save & Select Medicine'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Edit Purchase Metadata Modal */}
      {editingPurchase && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/45 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md overflow-hidden shadow-lg">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Edit Purchase Invoice Metadata
              </h3>
              <button
                type="button"
                onClick={() => setEditingPurchase(null)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={(e) => void handleSavePurchaseEdit(e)} className="p-4 space-y-3 text-xs">
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">
                  Supplier Invoice Number *
                </label>
                <input
                  type="text"
                  required
                  value={editInvNumber}
                  onChange={(e) => setEditInvNumber(e.target.value)}
                  className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Invoice Date *
                  </label>
                  <input
                    type="date"
                    required
                    value={editInvDate}
                    onChange={(e) => setEditInvDate(e.target.value)}
                    className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Credit Days
                  </label>
                  <input
                    type="number"
                    min={0}
                    value={editCreditDays}
                    onChange={(e) => {
                      const d = Math.max(0, Number(e.target.value || 0));
                      setEditCreditDays(d);
                      if (editInvDate) setEditDueDate(addDaysIso(editInvDate, d));
                    }}
                    className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">
                    Due Date
                  </label>
                  <input
                    type="date"
                    value={editDueDate}
                    onChange={(e) => setEditDueDate(e.target.value)}
                    className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Notes</label>
                <textarea
                  rows={2}
                  value={editNotes}
                  onChange={(e) => setEditNotes(e.target.value)}
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">
                  Audit Change Reason
                </label>
                <input
                  type="text"
                  value={editReason}
                  onChange={(e) => setEditReason(e.target.value)}
                  placeholder="e.g. Corrected supplier challan date"
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setEditingPurchase(null)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingEditPurchase}
                  className="px-4 py-1.5 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white rounded font-medium cursor-pointer"
                >
                  {savingEditPurchase ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {purchaseHistoryTarget && (
        <EntityHistoryDrawer
          isOpen
          onClose={() => setPurchaseHistoryTarget(null)}
          entityType="PURCHASE"
          entityId={purchaseHistoryTarget.id}
          title={`Purchase Audit · ${purchaseHistoryTarget.invoiceNumber}`}
          subtitle={`${purchaseHistoryTarget.supplierName} · ${purchaseHistoryTarget.invoiceDate}`}
        />
      )}
    </div>
  );
};
