import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Cpu,
  FileText,
  Image as ImageIcon,
  Plus,
  RotateCw,
  ScanLine,
  Sparkles,
  Trash2,
  Upload,
  XCircle,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import {
  DosageForm,
  DrugSchedule,
  InvoiceScanResponse,
  MedicineItemDto,
  PurchaseInvoiceDto,
  ScannedInvoiceLineDto,
  ScannerStatusDto,
  StoreSettingsDto,
  SupplierDto,
  UnitType,
} from '../types';
import { addDaysIso } from './PurchasePaymentTermsBar';
import {
  PurchaseSplitPaymentPanel,
  serializeSplitRows,
  type SplitPaymentDraftRow,
} from './PurchaseSplitPaymentPanel';
import { formatMoney, round2 } from '../utils/formatters';

interface EditableScannedRow {
  rowKey: string;
  rawMedicineName: string;
  existingMedicineId: number | '';
  createNewCatalogItem: boolean;
  brandName: string;
  genericSalt: string;
  manufacturer: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  unitsPerPack: number;
  taxRatePercent: number;
  drugSchedule: DrugSchedule;
  batchNumber: string;
  expiryDate: string;
  packQuantity: number;
  freePackQuantity: number;
  purchaseRatePerPack: string;
  mrpPerPack: string;
  discountPercent: number;
  printedLineTotal: number | null;
  confidenceStatus: ScannedInvoiceLineDto['confidenceStatus'];
  matchReason: string;
  suggestions: ScannedInvoiceLineDto['suggestedMedicines'];
}

interface AiInvoiceScannerWorkbenchProps {
  storeSettings: StoreSettingsDto;
  suppliers: SupplierDto[];
  catalog: MedicineItemDto[];
  canWrite: boolean;
  onCommitted: (created: PurchaseInvoiceDto) => Promise<void>;
  onFeedback: (msg: { kind: 'error' | 'success'; text: string } | null) => void;
}

export const AiInvoiceScannerWorkbench: React.FC<AiInvoiceScannerWorkbenchProps> = ({
  storeSettings,
  suppliers,
  catalog,
  canWrite,
  onCommitted,
  onFeedback,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [scannerStatus, setScannerStatus] = useState<ScannerStatusDto | null>(null);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);

  const [scanning, setScanning] = useState(false);
  const [committing, setCommitting] = useState(false);
  const [scanResult, setScanResult] = useState<InvoiceScanResponse | null>(null);

  const [supplierId, setSupplierId] = useState<number | ''>('');
  const [newSupplierName, setNewSupplierName] = useState('');
  const [invoiceNumber, setInvoiceNumber] = useState('');
  const [invoiceDate, setInvoiceDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [notes, setNotes] = useState('');
  const [rows, setRows] = useState<EditableScannedRow[]>([]);
  const [latestRates, setLatestRates] = useState<Record<string, number>>({});
  const [creditDays, setCreditDays] = useState(30);
  const [paymentSplits, setPaymentSplits] = useState<SplitPaymentDraftRow[]>([]);

  useEffect(() => {
    void pharmaApi.getScannerStatus().then(setScannerStatus).catch(() => null);
    void pharmaApi.getLatestPurchaseRates().then(setLatestRates).catch(() => ({}));
  }, []);

  useEffect(() => {
    const matchedSup = suppliers.find((s) => s.id === Number(supplierId));
    setCreditDays(matchedSup?.defaultCreditDays ?? 30);
  }, [supplierId, suppliers]);

  useEffect(() => {
    return () => {
      if (previewUrl) URL.revokeObjectURL(previewUrl);
    };
  }, [previewUrl]);

  const toEditableRow = (line: ScannedInvoiceLineDto): EditableScannedRow => ({
    rowKey: line.rowKey,
    rawMedicineName: line.rawMedicineName,
    existingMedicineId: line.matchedMedicineId ?? '',
    createNewCatalogItem: line.createNewCatalogItem,
    brandName: line.rawMedicineName,
    genericSalt: line.genericSaltGuess || line.rawMedicineName,
    manufacturer: line.manufacturerGuess || 'Wholesale Entry',
    dosageForm: line.dosageFormGuess,
    unitType: line.unitTypeGuess,
    unitsPerPack: line.unitsPerPack || 10,
    taxRatePercent: line.taxRatePercent ?? 0,
    drugSchedule: 'GENERAL',
    batchNumber: line.batchNumber || '',
    expiryDate: line.expiryDate || '',
    packQuantity: line.packQuantity,
    freePackQuantity: line.freePackQuantity,
    purchaseRatePerPack: line.purchaseRatePerPack > 0 ? String(line.purchaseRatePerPack) : '',
    mrpPerPack: line.mrpPerPack > 0 ? String(line.mrpPerPack) : '',
    discountPercent: line.discountPercent ?? 0,
    printedLineTotal: line.printedLineTotal,
    confidenceStatus: line.confidenceStatus,
    matchReason: line.matchReason,
    suggestions: line.suggestedMedicines,
  });

  const handleFilePicked = async (file: File) => {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    const nextUrl = URL.createObjectURL(file);
    setSelectedFile(file);
    setPreviewUrl(nextUrl);
    setZoom(1);
    setRotation(0);

    setScanning(true);
    onFeedback(null);
    try {
      const res = await pharmaApi.scanPurchaseInvoice(file);
      setScanResult(res);
      setSupplierId(res.matchedSupplierId ?? (suppliers[0]?.id ?? ''));
      setNewSupplierName(res.matchedSupplierId ? '' : (res.supplierName ?? ''));
      setInvoiceNumber(res.supplierInvoiceNumber ?? '');
      setInvoiceDate(res.invoiceDate ?? new Date().toISOString().slice(0, 10));
      setNotes(`Extracted via ${res.extractionEngine} (${res.fileName})`);
      setRows(res.lineItems.map(toEditableRow));
      void pharmaApi.getScannerStatus().then(setScannerStatus).catch(() => null);
    } catch (err) {
      onFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to scan invoice document.',
      });
    } finally {
      setScanning(false);
    }
  };

  const catalogMap = useMemo(() => {
    const m = new Map<number, MedicineItemDto>();
    catalog.forEach((c) => m.set(c.id, c));
    return m;
  }, [catalog]);

  const computedSummary = useMemo(() => {
    let total = 0;
    let readyCount = 0;
    let reviewCount = 0;
    let blockedCount = 0;

    const evaluated = rows.map((row) => {
      const rate = Number.parseFloat(row.purchaseRatePerPack) || 0;
      const med = row.existingMedicineId !== '' ? catalogMap.get(Number(row.existingMedicineId)) : undefined;
      const taxPct = med ? med.taxRatePercent : row.taxRatePercent;
      const netRate = rate * (1 - (row.discountPercent || 0) / 100);
      const lineTotal = round2(netRate * row.packQuantity * (1 + taxPct / 100));
      total = round2(total + lineTotal);

      const hasMed = row.createNewCatalogItem ? row.brandName.trim().length > 0 : row.existingMedicineId !== '';
      const validExpiry = Boolean(row.expiryDate) && row.expiryDate > new Date().toISOString().slice(0, 10);
      const validQty = row.packQuantity + row.freePackQuantity > 0;
      const validBatch = row.batchNumber.trim().length > 0;

      let status = row.confidenceStatus;
      if (!validBatch || !validExpiry || !validQty || !hasMed) {
        status = 'BLOCKED_RED';
        blockedCount++;
      } else if (row.confidenceStatus === 'NEEDS_REVIEW_AMBER' || row.createNewCatalogItem) {
        status = 'NEEDS_REVIEW_AMBER';
        reviewCount++;
      } else {
        status = 'READY_GREEN';
        readyCount++;
      }

      return { row, lineTotal, status, taxPct };
    });

    const printedGrandTotal = scanResult?.printedGrandTotal ?? null;
    const discrepancy = printedGrandTotal != null ? round2(Math.abs(printedGrandTotal - total)) : 0;

    return { evaluated, total, printedGrandTotal, discrepancy, readyCount, reviewCount, blockedCount };
  }, [rows, catalogMap, scanResult]);

  const updateRow = (rowKey: string, patch: Partial<EditableScannedRow>) => {
    setRows((prev) => prev.map((r) => (r.rowKey === rowKey ? { ...r, ...patch } : r)));
  };

  const handleSelectMedicine = (rowKey: string, medIdRaw: string) => {
    if (medIdRaw === '__NEW__') {
      updateRow(rowKey, {
        existingMedicineId: '',
        createNewCatalogItem: true,
        confidenceStatus: 'NEEDS_REVIEW_AMBER',
      });
      return;
    }
    const id = medIdRaw ? Number(medIdRaw) : '';
    const med = id !== '' ? catalogMap.get(id) : undefined;
    updateRow(rowKey, {
      existingMedicineId: id,
      createNewCatalogItem: false,
      unitsPerPack: med ? med.unitsPerPack : 10,
      taxRatePercent: med ? med.taxRatePercent : 0,
      dosageForm: med ? med.dosageForm : 'TABLET',
      unitType: med ? med.unitType : 'STRIP',
      confidenceStatus: id !== '' ? 'READY_GREEN' : 'NEEDS_REVIEW_AMBER',
    });
  };

  const handleCommitAll = async () => {
    if (!canWrite) {
      onFeedback({ kind: 'error', text: 'Admin or Pharmacist permission is required to post stock.' });
      return;
    }
    if (rows.length === 0 || !invoiceNumber.trim()) {
      onFeedback({ kind: 'error', text: 'Invoice number and at least one verified medicine row are required.' });
      return;
    }
    if (computedSummary.blockedCount > 0) {
      onFeedback({ kind: 'error', text: `Resolve ${computedSummary.blockedCount} blocked row(s) (batch, expiry, quantity, medicine) before committing.` });
      return;
    }

    const serializedSplits = serializeSplitRows(paymentSplits);
    const totalPaidNow = serializedSplits.reduce((sum, s) => sum + s.amount, 0);
    if (computedSummary.total > 0 && totalPaidNow > computedSummary.total + 0.01) {
      onFeedback({ kind: 'error', text: 'Total upfront payment splits cannot exceed computed invoice total.' });
      return;
    }

    setCommitting(true);
    onFeedback(null);
    try {
      const calculatedDueDate = addDaysIso(invoiceDate, creditDays);
      const saved = await pharmaApi.commitScannedPurchase({
        scanId: scanResult?.scanId ?? null,
        supplierId: supplierId !== '' ? Number(supplierId) : null,
        createNewSupplierName: supplierId === '' ? newSupplierName.trim() || null : null,
        invoiceNumber: invoiceNumber.trim(),
        invoiceDate,
        notes: notes.trim() || null,
        paymentMode:
          serializedSplits.length === 0
            ? 'CREDIT'
            : serializedSplits.length === 1
              ? serializedSplits[0].paymentMode
              : 'MIXED_SPLIT',
        amountPaid: round2(totalPaidNow),
        creditDays,
        dueDate: calculatedDueDate,
        paymentReference: serializedSplits.find((s) => s.referenceNumber)?.referenceNumber ?? undefined,
        paymentSplits: serializedSplits,
        items: rows.map((r) => ({
          existingMedicineId: r.createNewCatalogItem || r.existingMedicineId === '' ? null : Number(r.existingMedicineId),
          createNewCatalogItem: r.createNewCatalogItem || r.existingMedicineId === '',
          brandName: r.brandName.trim() || r.rawMedicineName,
          genericSalt: r.genericSalt.trim() || r.brandName.trim(),
          manufacturer: r.manufacturer.trim() || 'Wholesale Entry',
          dosageForm: r.dosageForm,
          unitType: r.unitType,
          unitsPerPack: Math.max(1, r.unitsPerPack || 10),
          taxRatePercent: r.taxRatePercent || 0,
          drugSchedule: r.drugSchedule,
          batchNumber: r.batchNumber.trim().toUpperCase(),
          expiryDate: r.expiryDate,
          packQuantity: r.packQuantity,
          freePackQuantity: r.freePackQuantity,
          purchaseRatePerPack: Number.parseFloat(r.purchaseRatePerPack) || 0,
          mrpPerPack: Number.parseFloat(r.mrpPerPack) || 0,
        })),
      });
      await onCommitted(saved);
      setScanResult(null);
      setRows([]);
      setSelectedFile(null);
      setPaymentSplits([]);
    } catch (err) {
      onFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to commit scanned invoice to stock.',
      });
    } finally {
      setCommitting(false);
    }
  };

  const isPdfFile = selectedFile?.name.toLowerCase().endsWith('.pdf') || selectedFile?.type === 'application/pdf';

  return (
    <div
      className="space-y-4 text-xs"
      onKeyDown={(e) => {
        if ((e.metaKey || e.ctrlKey) && e.key === 'Enter' && rows.length > 0 && !committing) {
          e.preventDefault();
          void handleCommitAll();
        }
      }}
    >
      {/* Top Upload & Engine Status Bar */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg p-3.5 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-9 h-9 rounded-lg bg-[#F0FDFA] border border-[#99F6E4] flex items-center justify-center shrink-0">
            <Sparkles className="w-4 h-4 text-[#0F766E]" />
          </div>
          <div className="min-w-0">
            <div className="text-sm font-semibold text-[#0F172A] flex items-center gap-2 flex-wrap">
              <span>Hybrid AI Purchase Invoice Scanner</span>
              {scanResult && (
                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-mono-num font-semibold bg-[#ECFDF5] text-[#047857] border border-[#A7F3D0]">
                  <Cpu className="w-3 h-3" />
                  {scanResult.extractionEngine}
                </span>
              )}
            </div>
            <p className="text-[11px] text-[#64748B]">
              Digital PDFs extract instantaneously via PDFBox; scanned PDFs &amp; photos route cleanly to Gemini Vision ({scannerStatus?.monthlyScanCount ?? 0} scans this month).
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <input
            ref={fileInputRef}
            type="file"
            accept=".pdf,image/png,image/jpeg,image/webp"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void handleFilePicked(f);
              e.target.value = '';
            }}
          />
          <button
            type="button"
            disabled={!canWrite || scanning}
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
          >
            <Upload className="w-3.5 h-3.5" />
            <span>{scanning ? 'Extracting Invoice...' : selectedFile ? 'Scan Another Bill' : 'Upload PDF / Photo'}</span>
          </button>
        </div>
      </div>

      {!scannerStatus?.hasGeminiKey && (
        <div className="px-3 py-2 rounded border border-amber-200 bg-amber-50 text-[11px] text-[#92400E]">
          <strong>Note:</strong> Digital text PDFs work immediately without an API key. For scanned PDFs or bill photos, paste your free Google AI Studio Gemini key in <strong>Store &amp; Backups → AI Invoice Scanner</strong>.
        </div>
      )}

      {/* Split-Screen Workbench */}
      {selectedFile ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
          {/* LEFT: Document Preview (Zoom + Rotate) */}
          <div className="lg:col-span-5 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden flex flex-col">
            <div className="px-3 py-2 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
              <div className="flex items-center gap-1.5 font-semibold text-[#0F172A] min-w-0">
                {isPdfFile ? (
                  <FileText className="w-4 h-4 text-[#0F766E] shrink-0" />
                ) : (
                  <ImageIcon className="w-4 h-4 text-[#0F766E] shrink-0" />
                )}
                <span className="truncate max-w-[180px]">{selectedFile.name}</span>
              </div>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => setZoom((z) => Math.max(0.5, round2(z - 0.25)))}
                  title="Zoom Out"
                  className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] cursor-pointer"
                >
                  <ZoomOut className="w-3.5 h-3.5" />
                </button>
                <span className="font-mono-num text-[10px] px-1 text-[#475569]">{Math.round(zoom * 100)}%</span>
                <button
                  type="button"
                  onClick={() => setZoom((z) => Math.min(2.5, round2(z + 0.25)))}
                  title="Zoom In"
                  className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] cursor-pointer"
                >
                  <ZoomIn className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => setRotation((r) => (r + 90) % 360)}
                  title="Rotate 90°"
                  className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] cursor-pointer"
                >
                  <RotateCw className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>

            <div className="h-[540px] bg-[#1E293B] overflow-auto flex items-center justify-center p-3">
              {previewUrl && isPdfFile ? (
                <iframe
                  title="Invoice PDF Preview"
                  src={previewUrl}
                  className="w-full h-full bg-white rounded border-0"
                  style={{ transform: `scale(${zoom})`, transformOrigin: 'top center' }}
                />
              ) : previewUrl ? (
                <img
                  src={previewUrl}
                  alt="Scanned wholesale invoice"
                  className="max-w-full max-h-full object-contain transition-transform"
                  style={{
                    transform: `scale(${zoom}) rotate(${rotation}deg)`,
                  }}
                />
              ) : null}
            </div>
          </div>

          {/* RIGHT: Verification & Edit Grid */}
          <div className="lg:col-span-7 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
            <div className="px-3.5 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <span className="px-2 py-0.5 rounded bg-[#ECFDF5] border border-[#A7F3D0] text-[#047857] font-mono-num font-semibold">
                  {computedSummary.readyCount} Ready
                </span>
                <span className="px-2 py-0.5 rounded bg-[#FFFBEB] border border-[#FDE68A] text-[#B45309] font-mono-num font-semibold">
                  {computedSummary.reviewCount} Review
                </span>
                <span className="px-2 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] font-mono-num font-semibold">
                  {computedSummary.blockedCount} Blocked
                </span>
              </div>

              <div className="flex items-center gap-2 font-mono-num text-[11px]">
                {computedSummary.printedGrandTotal != null && (
                  <span className="text-[#475569]">
                    Printed: <strong>{formatMoney(computedSummary.printedGrandTotal, currency)}</strong>
                  </span>
                )}
                <span className="text-[#0F766E]">
                  Computed: <strong>{formatMoney(computedSummary.total, currency)}</strong>
                </span>
                {computedSummary.printedGrandTotal != null && computedSummary.discrepancy > 0.75 && (
                  <span className="px-1.5 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] font-semibold">
                    Δ {formatMoney(computedSummary.discrepancy, currency)}
                  </span>
                )}
              </div>
            </div>

            {/* Header Metadata */}
            <div className="p-3 border-b border-[#E2E8F0] grid grid-cols-1 sm:grid-cols-4 gap-2">
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Supplier</label>
                <select
                  value={supplierId}
                  onChange={(e) => setSupplierId(e.target.value ? Number(e.target.value) : '')}
                  className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                >
                  <option value="">+ Quick Create Supplier</option>
                  {suppliers.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name}
                    </option>
                  ))}
                </select>
                {supplierId === '' && (
                  <input
                    type="text"
                    value={newSupplierName}
                    onChange={(e) => setNewSupplierName(e.target.value)}
                    placeholder="New Supplier Name"
                    className="mt-1 w-full px-2 py-1 border border-[#0F766E] rounded"
                  />
                )}
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Invoice # *</label>
                <input
                  type="text"
                  value={invoiceNumber}
                  onChange={(e) => setInvoiceNumber(e.target.value)}
                  className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Invoice Date *</label>
                <input
                  type="date"
                  value={invoiceDate}
                  onChange={(e) => setInvoiceDate(e.target.value)}
                  className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Notes</label>
                <input
                  type="text"
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
            </div>

            {/* Editable Scanned Lines */}
            <div className="divide-y divide-[#E2E8F0] max-h-[430px] overflow-y-auto">
              {scanning ? (
                <div className="p-10 text-center text-[#64748B]">
                  <ScanLine className="w-6 h-6 text-[#0F766E] mx-auto mb-2 animate-pulse" />
                  Running hybrid PDFBox / Gemini Vision extraction...
                </div>
              ) : computedSummary.evaluated.length === 0 ? (
                <div className="p-8 text-center text-[#64748B]">
                  No line items detected automatically. Click <strong>+ Add Manual Row</strong> below if needed.
                </div>
              ) : (
                computedSummary.evaluated.map(({ row, lineTotal, status }, idx) => (
                  <div key={row.rowKey} className="p-3 space-y-2 hover:bg-[#F8FAFC]/60">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2 min-w-0">
                        <span className="font-mono-num text-[10px] text-[#64748B]">#{idx + 1}</span>
                        <span className="font-semibold text-[#0F172A] truncate max-w-[240px]">
                          {row.rawMedicineName}
                        </span>
                        <span
                          className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-semibold border ${
                            status === 'READY_GREEN'
                              ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                              : status === 'NEEDS_REVIEW_AMBER'
                                ? 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                                : 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                          }`}
                        >
                          {status === 'READY_GREEN' ? (
                            <CheckCircle2 className="w-2.5 h-2.5" />
                          ) : status === 'NEEDS_REVIEW_AMBER' ? (
                            <AlertTriangle className="w-2.5 h-2.5" />
                          ) : (
                            <XCircle className="w-2.5 h-2.5" />
                          )}
                          {status.replace('_', ' ')}
                        </span>
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="text-[10px] text-[#64748B]">{row.matchReason}</span>
                        <button
                          type="button"
                          onClick={() => setRows((prev) => prev.filter((r) => r.rowKey !== row.rowKey))}
                          className="text-[#64748B] hover:text-[#B91C1C] cursor-pointer"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>

                    <div className="grid grid-cols-12 gap-2 items-end">
                      <div className="col-span-12 sm:col-span-5">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Catalog Match / Quick-Create</label>
                        <select
                          value={row.createNewCatalogItem ? '__NEW__' : row.existingMedicineId}
                          onChange={(e) => handleSelectMedicine(row.rowKey, e.target.value)}
                          className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        >
                          <option value="__NEW__">+ Quick-Create Medicine in Catalog</option>
                          {row.suggestions.length > 0 && (
                            <optgroup label="Top Fuzzy Matches">
                              {row.suggestions.map((s) => (
                                <option key={`sug-${s.id}`} value={s.id}>
                                  {s.brandName} ({s.sku}) · {Math.round(s.score * 100)}% match
                                </option>
                              ))}
                            </optgroup>
                          )}
                          <optgroup label="All Tenant Catalog">
                            {catalog.map((m) => (
                              <option key={m.id} value={m.id}>
                                {m.brandName} ({m.sku}) · {m.unitsPerPack}u/pack
                              </option>
                            ))}
                          </optgroup>
                        </select>
                      </div>

                      <div className="col-span-6 sm:col-span-2">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Batch *</label>
                        <input
                          type="text"
                          value={row.batchNumber}
                          onChange={(e) => updateRow(row.rowKey, { batchNumber: e.target.value.toUpperCase() })}
                          className="w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-6 sm:col-span-3">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Expiry *</label>
                        <input
                          type="date"
                          value={row.expiryDate}
                          onChange={(e) => updateRow(row.rowKey, { expiryDate: e.target.value })}
                          className="w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-4 sm:col-span-2">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Packs</label>
                        <input
                          type="number"
                          min={0}
                          value={row.packQuantity}
                          onChange={(e) => updateRow(row.rowKey, { packQuantity: Math.max(0, Number(e.target.value)) })}
                          className="w-full px-2 py-1 font-mono-num text-right border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-4 sm:col-span-2">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Free</label>
                        <input
                          type="number"
                          min={0}
                          value={row.freePackQuantity}
                          onChange={(e) => updateRow(row.rowKey, { freePackQuantity: Math.max(0, Number(e.target.value)) })}
                          className="w-full px-2 py-1 font-mono-num text-right border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-4 sm:col-span-3">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">Buy Rate / Pack</label>
                        <input
                          type="number"
                          step="0.01"
                          min={0}
                          value={row.purchaseRatePerPack}
                          onChange={(e) => updateRow(row.rowKey, { purchaseRatePerPack: e.target.value })}
                          className="w-full px-2 py-1 font-mono-num text-right border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-6 sm:col-span-3">
                        <label className="block text-[10px] text-[#64748B] mb-0.5">MRP / Pack</label>
                        <input
                          type="number"
                          step="0.01"
                          min={0}
                          value={row.mrpPerPack}
                          onChange={(e) => updateRow(row.rowKey, { mrpPerPack: e.target.value })}
                          className="w-full px-2 py-1 font-mono-num text-right border border-[#CBD5E1] rounded"
                        />
                      </div>

                      <div className="col-span-6 sm:col-span-4 text-right font-mono-num">
                        <div className="text-[10px] text-[#64748B]">Line Total & Margin</div>
                        <div className="font-bold text-[#0F172A]">{formatMoney(lineTotal, currency)}</div>
                        {(() => {
                          const rateNum = Number.parseFloat(row.purchaseRatePerPack) || 0;
                          const effBuy = rateNum * (1 - (row.discountPercent || 0) / 100);
                          const mrpNum = Number.parseFloat(row.mrpPerPack) || 0;
                          const marginPct = mrpNum > 0 && effBuy > 0 ? ((mrpNum - effBuy) / mrpNum) * 100 : null;
                          const prevRate =
                            row.existingMedicineId !== '' ? latestRates[String(row.existingMedicineId)] : undefined;
                          const hikePct =
                            prevRate && prevRate > 0 && effBuy > prevRate + 0.01
                              ? ((effBuy - prevRate) / prevRate) * 100
                              : null;
                          return (
                            <div className="flex flex-wrap justify-end gap-1 mt-0.5 text-[10px]">
                              {marginPct != null && (
                                <span
                                  className={`px-1 py-0.2 rounded font-semibold ${
                                    marginPct >= 20
                                      ? 'bg-[#ECFDF5] text-[#047857]'
                                      : marginPct >= 10
                                        ? 'bg-[#FFFBEB] text-[#B45309]'
                                        : 'bg-[#FEF2F2] text-[#B91C1C]'
                                  }`}
                                >
                                  Margin {marginPct.toFixed(1)}%
                                </span>
                              )}
                              {hikePct != null && (
                                <span
                                  title={`Previous batch rate: ${formatMoney(prevRate!, currency)}`}
                                  className="px-1 py-0.2 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] font-semibold"
                                >
                                  Rate +{hikePct.toFixed(1)}%
                                </span>
                              )}
                            </div>
                          );
                        })()}
                      </div>
                    </div>

                    {row.createNewCatalogItem && (
                      <div className="p-2 rounded bg-[#F0FDFA] border border-[#99F6E4] grid grid-cols-2 sm:grid-cols-5 gap-2">
                        <input
                          type="text"
                          value={row.brandName}
                          onChange={(e) => updateRow(row.rowKey, { brandName: e.target.value })}
                          placeholder="Brand Name *"
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        />
                        <input
                          type="text"
                          value={row.genericSalt}
                          onChange={(e) => updateRow(row.rowKey, { genericSalt: e.target.value })}
                          placeholder="Generic Salt *"
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        />
                        <select
                          value={row.dosageForm}
                          onChange={(e) => updateRow(row.rowKey, { dosageForm: e.target.value as DosageForm })}
                          className="px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                        >
                          <option value="TABLET">Tablet</option>
                          <option value="CAPSULE">Capsule</option>
                          <option value="SYRUP">Syrup</option>
                          <option value="INJECTION">Injection</option>
                          <option value="SURGICAL">Surgical</option>
                          <option value="OTC">OTC</option>
                        </select>
                        <input
                          type="number"
                          min={1}
                          value={row.unitsPerPack}
                          onChange={(e) => updateRow(row.rowKey, { unitsPerPack: Math.max(1, Number(e.target.value)) })}
                          placeholder="Units/Pack"
                          className="px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
                        />
                        <input
                          type="number"
                          min={0}
                          step="0.01"
                          value={row.taxRatePercent}
                          onChange={(e) => updateRow(row.rowKey, { taxRatePercent: Math.max(0, Number(e.target.value)) })}
                          placeholder="Tax %"
                          className="px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
                        />
                      </div>
                    )}
                  </div>
                ))
              )}
            </div>

            <PurchaseSplitPaymentPanel
              title="Upfront Payment Splits & Wholesale Credit Terms"
              totalAmount={computedSummary.total}
              currency={currency}
              splits={paymentSplits}
              onSplitsChange={setPaymentSplits}
              allowCreditPresets
              creditDays={creditDays}
              onCreditDaysChange={setCreditDays}
              invoiceDate={invoiceDate}
            />

            <div className="px-3.5 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
              <button
                type="button"
                onClick={() =>
                  setRows((prev) => [
                    ...prev,
                    {
                      rowKey: `ocr-manual-${Date.now()}`,
                      rawMedicineName: 'New Medicine Line',
                      existingMedicineId: '',
                      createNewCatalogItem: true,
                      brandName: '',
                      genericSalt: '',
                      manufacturer: 'Wholesale Entry',
                      dosageForm: 'TABLET',
                      unitType: 'STRIP',
                      unitsPerPack: 10,
                      taxRatePercent: 0,
                      drugSchedule: 'GENERAL',
                      batchNumber: '',
                      expiryDate: '',
                      packQuantity: 10,
                      freePackQuantity: 0,
                      purchaseRatePerPack: '',
                      mrpPerPack: '',
                      discountPercent: 0,
                      printedLineTotal: null,
                      confidenceStatus: 'NEEDS_REVIEW_AMBER',
                      matchReason: 'Added manually',
                      suggestions: [],
                    },
                  ])
                }
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] font-medium cursor-pointer"
              >
                <Plus className="w-3.5 h-3.5 text-[#0F766E]" />
                <span>Add Row</span>
              </button>

              <button
                type="button"
                disabled={!canWrite || committing || rows.length === 0 || computedSummary.blockedCount > 0}
                onClick={() => void handleCommitAll()}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
              >
                <CheckCircle2 className="w-4 h-4" />
                <span>{committing ? 'Posting Stock...' : 'Verify & Post All to Stock (Ctrl+Enter)'}</span>
              </button>
            </div>
          </div>
        </div>
      ) : (
        <div
          onClick={() => canWrite && fileInputRef.current?.click()}
          className="bg-white border-2 border-dashed border-[#CBD5E1] hover:border-[#0F766E] rounded-lg p-12 text-center cursor-pointer transition-colors"
        >
          <ScanLine className="w-10 h-10 text-[#0F766E] mx-auto mb-3" />
          <div className="text-sm font-semibold text-[#0F172A]">
            Drop or choose a Wholesale Purchase Bill (PDF, JPG, PNG, WEBP)
          </div>
          <p className="text-xs text-[#64748B] mt-1 max-w-md mx-auto">
            Digital supplier PDFs extract locally via PDFBox with zero API cost. Scanned PDFs &amp; phone photos are parsed cleanly into matched batches via Gemini Vision.
          </p>
        </div>
      )}
    </div>
  );
};
