import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronRight,
  Clock,
  Edit3,
  MessageCircle,
  Package,
  Plus,
  Search,
  SlidersHorizontal,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  AdjustmentType,
  DosageForm,
  DrugSchedule,
  InventoryItemSummaryDto,
  MedicineItemDto,
  SaltComponentDto,
  StockBatchDto,
  StockFilter,
  StoreSettingsDto,
  UnitType,
  UserRole,
} from '../types';
import { DistributorWhatsappModal, WhatsappOrderLine } from './DistributorWhatsappModal';
import { MultiSaltInput } from './MultiSaltInput';
import { formatMoney, formatScheduleBadge } from '../utils/formatters';

interface InventoryViewProps {
  storeSettings: StoreSettingsDto;
  userRole: UserRole;
}

export const InventoryView: React.FC<InventoryViewProps> = ({ storeSettings, userRole }) => {
  const currency = storeSettings.currencySymbol || '$';
  const canManage = userRole === 'ADMIN' || userRole === 'PHARMACIST';

  const [items, setItems] = useState<InventoryItemSummaryDto[]>([]);
  const [filter, setFilter] = useState<StockFilter>('ALL');
  const [dosageForm, setDosageForm] = useState<DosageForm | ''>('');
  const [q, setQ] = useState('');
  const [expandedIds, setExpandedIds] = useState<Set<number>>(new Set());
  const [loading, setLoading] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [waOrderOpen, setWaOrderOpen] = useState(false);
  const [waOrderLoading, setWaOrderLoading] = useState(false);
  const [waOrderLines, setWaOrderLines] = useState<WhatsappOrderLine[]>([]);

  // Stock Adjustment Modal
  const [adjustTarget, setAdjustTarget] = useState<{
    item: MedicineItemDto;
    batch: StockBatchDto;
  } | null>(null);
  const [adjType, setAdjType] = useState<AdjustmentType>('STOCK_COUNT_CORRECTION');
  const [adjDelta, setAdjDelta] = useState('-1');
  const [adjReason, setAdjReason] = useState('');

  // Add/Edit Medicine Modal
  const [medModalItem, setMedModalItem] = useState<MedicineItemDto | 'NEW' | null>(null);
  const [knownSalts, setKnownSalts] = useState<SaltComponentDto[]>([]);
  const [medForm, setMedForm] = useState({
    sku: '',
    barcode: '',
    brandName: '',
    genericSalt: '',
    saltComponents: [{ saltName: '', strength: '' }] as SaltComponentDto[],
    isSaltNotApplicable: false,
    defaultCourseDays: '',
    manufacturer: '',
    dosageForm: 'TABLET' as DosageForm,
    unitType: 'STRIP' as UnitType,
    unitsPerPack: 10,
    hsnOrCategoryCode: 'HSN-3004',
    taxRatePercent: 0,
    drugSchedule: 'GENERAL' as DrugSchedule,
    reorderLevelBaseUnits: 20,
    active: true,
  });

  const loadInventory = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    if (!silent) {
      setLoading(true);
    }
    try {
      const list = await pharmaApi.listInventory(q.trim(), filter, dosageForm);
      setItems(list);
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load inventory',
        });
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [q, filter, dosageForm]);

  useEffect(() => {
    void loadInventory();
    return subscribeRealtime(['INVENTORY', 'POS', 'PURCHASES', 'SALES', 'RECONNECTED'], () => {
      void loadInventory({ silent: true });
    });
  }, [loadInventory]);

  const toggleExpand = (itemId: number) => {
    setExpandedIds((prev) => {
      const next = new Set(prev);
      if (next.has(itemId)) next.delete(itemId);
      else next.add(itemId);
      return next;
    });
  };

  const openWhatsappOrderModal = async () => {
    setWaOrderLoading(true);
    try {
      const [lowStockRows, nearExpiryRows] = await Promise.all([
        pharmaApi.listInventory('', 'LOW_STOCK').catch(() => []),
        pharmaApi.listInventory('', 'NEAR_EXPIRY').catch(() => []),
      ]);
      const byItemId = new Map<number, WhatsappOrderLine>();

      const addRow = (row: InventoryItemSummaryDto, reason: 'LOW_STOCK' | 'NEAR_EXPIRY') => {
        const unitsPerPack = Math.max(1, row.item.unitsPerPack || 10);
        const targetUnits = Math.max(row.item.reorderLevelBaseUnits * 2, unitsPerPack * 2);
        const deficit = Math.max(unitsPerPack, targetUnits - row.totalAvailableBaseUnits);
        const suggestedPacks = Math.max(2, Math.ceil(deficit / unitsPerPack));
        const existing = byItemId.get(row.item.id);
        if (existing) {
          existing.reasonTag = 'LOW_AND_EXPIRING';
          existing.suggestedPacks = Math.max(existing.suggestedPacks, suggestedPacks);
          return;
        }
        byItemId.set(row.item.id, {
          itemId: row.item.id,
          brandName: row.item.brandName,
          genericSalt: row.item.genericSalt,
          currentStockLabel: `${row.formattedAvailable} (${row.totalAvailableBaseUnits} u / Min ${row.item.reorderLevelBaseUnits})`,
          reasonTag: reason,
          suggestedPacks,
          unitsPerPack,
          included: true,
        });
      };

      lowStockRows.forEach((row) => addRow(row, 'LOW_STOCK'));
      nearExpiryRows.forEach((row) => addRow(row, 'NEAR_EXPIRY'));

      if (byItemId.size === 0 && items.length > 0) {
        items.slice(0, 15).forEach((row) => {
          const unitsPerPack = Math.max(1, row.item.unitsPerPack || 10);
          byItemId.set(row.item.id, {
            itemId: row.item.id,
            brandName: row.item.brandName,
            genericSalt: row.item.genericSalt,
            currentStockLabel: `${row.formattedAvailable} (${row.totalAvailableBaseUnits} u)`,
            reasonTag: row.lowStock ? 'LOW_STOCK' : row.nearExpiryBatchCount > 0 ? 'NEAR_EXPIRY' : 'REORDER',
            suggestedPacks: 2,
            unitsPerPack,
            included: row.lowStock || row.nearExpiryBatchCount > 0,
          });
        });
      }

      setWaOrderLines(Array.from(byItemId.values()));
      setWaOrderOpen(true);
    } finally {
      setWaOrderLoading(false);
    }
  };

  const openMedModal = (target: MedicineItemDto | 'NEW') => {
    void pharmaApi.listCatalogSalts().then(setKnownSalts).catch(() => {});
    setMedModalItem(target);
    if (target === 'NEW') {
      setMedForm({
        sku: '',
        barcode: '',
        brandName: '',
        genericSalt: '',
        saltComponents: [{ saltName: '', strength: '' }],
        isSaltNotApplicable: false,
        defaultCourseDays: '',
        manufacturer: '',
        dosageForm: 'TABLET',
        unitType: 'STRIP',
        unitsPerPack: 10,
        hsnOrCategoryCode: 'HSN-3004',
        taxRatePercent: 0,
        drugSchedule: 'GENERAL',
        reorderLevelBaseUnits: 20,
        active: true,
      });
    } else {
      const isNa = Boolean(target.isSaltNotApplicable) || target.genericSalt.trim().toUpperCase() === 'N/A';
      const initialSalts = isNa
        ? []
        : target.saltComponents && target.saltComponents.length > 0
          ? target.saltComponents.map((s) => ({ saltName: s.saltName, strength: s.strength ?? '' }))
          : target.genericSalt.trim()
            ? [{ saltName: target.genericSalt.trim(), strength: '' }]
            : [{ saltName: '', strength: '' }];
      setMedForm({
        sku: target.sku,
        barcode: target.barcode ?? '',
        brandName: target.brandName,
        genericSalt: target.genericSalt,
        saltComponents: initialSalts,
        isSaltNotApplicable: isNa,
        defaultCourseDays: target.defaultCourseDays != null ? String(target.defaultCourseDays) : '',
        manufacturer: target.manufacturer,
        dosageForm: target.dosageForm,
        unitType: target.unitType,
        unitsPerPack: target.unitsPerPack,
        hsnOrCategoryCode: target.hsnOrCategoryCode,
        taxRatePercent: target.taxRatePercent,
        drugSchedule: target.drugSchedule,
        reorderLevelBaseUnits: target.reorderLevelBaseUnits,
        active: target.active,
      });
    }
  };

  const handleSaveMedicine = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanedSalts = medForm.isSaltNotApplicable
      ? []
      : medForm.saltComponents
          .filter((s) => s.saltName.trim().length > 0)
          .map((s) => ({ saltName: s.saltName.trim(), strength: s.strength.trim() }));
    if (!medForm.isSaltNotApplicable && cleanedSalts.length === 0) {
      setFeedback({
        kind: 'error',
        text: 'Add at least one active generic salt or mark salt combination as N/A.',
      });
      return;
    }
    const canonicalSalt = medForm.isSaltNotApplicable
      ? 'N/A'
      : cleanedSalts
          .map((s) => (s.strength ? `${s.saltName} ${s.strength}` : s.saltName))
          .join(' + ');
    const parsedCourseDays = medForm.defaultCourseDays.trim()
      ? Math.max(1, Number.parseInt(medForm.defaultCourseDays, 10) || 1)
      : null;

    try {
      const payload = {
        sku: medForm.sku,
        barcode: medForm.barcode.trim() || null,
        brandName: medForm.brandName,
        genericSalt: canonicalSalt,
        saltComponents: cleanedSalts,
        isSaltNotApplicable: medForm.isSaltNotApplicable,
        defaultCourseDays: parsedCourseDays,
        manufacturer: medForm.manufacturer,
        dosageForm: medForm.dosageForm,
        unitType: medForm.unitType,
        unitsPerPack: medForm.unitsPerPack,
        hsnOrCategoryCode: medForm.hsnOrCategoryCode,
        taxRatePercent: medForm.taxRatePercent,
        drugSchedule: medForm.drugSchedule,
        reorderLevelBaseUnits: medForm.reorderLevelBaseUnits,
        active: medForm.active,
      };
      if (medModalItem === 'NEW') {
        await pharmaApi.createMedicine(payload);
        setFeedback({ kind: 'success', text: `Created medicine ${medForm.brandName}.` });
      } else if (medModalItem) {
        await pharmaApi.updateMedicine(medModalItem.id, payload);
        setFeedback({ kind: 'success', text: `Updated medicine ${medForm.brandName}.` });
      }
      setMedModalItem(null);
      void pharmaApi.listCatalogSalts().then(setKnownSalts).catch(() => {});
      await loadInventory();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to save catalog item',
      });
    }
  };

  const handleSubmitAdjustment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!adjustTarget) return;
    const delta = Number.parseInt(adjDelta, 10);
    if (Number.isNaN(delta) || delta === 0 || adjReason.trim().length < 3) {
      setFeedback({
        kind: 'error',
        text: 'Enter a non-zero integer delta and a clear audit reason (min 3 chars).',
      });
      return;
    }
    try {
      await pharmaApi.adjustStock({
        batchId: adjustTarget.batch.id,
        deltaBaseUnits: delta,
        adjustmentType: adjType,
        reason: adjReason.trim(),
      });
      setFeedback({
        kind: 'success',
        text: `Adjusted ${adjustTarget.item.brandName} (${adjustTarget.batch.batchNumber}) by ${delta} base units.`,
      });
      setAdjustTarget(null);
      setAdjReason('');
      await loadInventory();
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to adjust stock',
      });
    }
  };

  const filterTabs: Array<{ id: StockFilter; label: string }> = [
    { id: 'ALL', label: 'All Stock' },
    { id: 'LOW_STOCK', label: 'Low Stock' },
    { id: 'NEAR_EXPIRY', label: 'Near Expiry (<30d)' },
    { id: 'EXPIRED', label: 'Expired' },
  ];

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

      {/* Filter Toolbar */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg p-3 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-1.5">
          {filterTabs.map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => setFilter(t.id)}
              className={`px-3 py-1.5 rounded text-xs font-medium border transition-colors cursor-pointer ${
                filter === t.id
                  ? 'bg-[#0F766E] text-white border-[#0F766E]'
                  : 'bg-[#F8FAFC] text-[#475569] border-[#E2E8F0] hover:border-[#CBD5E1]'
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2 flex-1 justify-end">
          <div className="relative min-w-[200px] max-w-xs flex-1">
            <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
            <input
              type="text"
              value={q}
              onChange={(e) => setQ(e.target.value)}
              placeholder="Filter brand, salt, SKU..."
              className="w-full pl-8 pr-3 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <select
            value={dosageForm}
            onChange={(e) => setDosageForm(e.target.value as DosageForm | '')}
            className="px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
          >
            <option value="">All Forms</option>
            <option value="TABLET">Tablet</option>
            <option value="CAPSULE">Capsule</option>
            <option value="SYRUP">Syrup</option>
            <option value="INJECTION">Injection</option>
            <option value="SURGICAL">Surgical</option>
            <option value="OTC">OTC</option>
          </select>

          <button
            type="button"
            disabled={waOrderLoading}
            onClick={() => void openWhatsappOrderModal()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded border border-[#BBF7D0] bg-[#F0FDF4] hover:bg-[#DCFCE7] text-[#15803D] text-xs font-semibold cursor-pointer disabled:opacity-60"
            title="Generate 1-click WhatsApp reorder list for Low Stock & Near-Expiry medicines"
          >
            <MessageCircle className="w-3.5 h-3.5" />
            <span>{waOrderLoading ? 'Preparing PO...' : 'WhatsApp Reorder PO'}</span>
          </button>

          {canManage && (
            <button
              type="button"
              onClick={() => openMedModal('NEW')}
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Add Medicine</span>
            </button>
          )}
        </div>
      </div>

      {/* Inventory Table */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                <th className="py-2.5 px-3 w-8"></th>
                <th className="py-2.5 px-2">Medicine / Generic Salt</th>
                <th className="py-2.5 px-2">Form / Tax</th>
                <th className="py-2.5 px-2 text-right">Valid Stock</th>
                <th className="py-2.5 px-2 text-right">Reorder</th>
                <th className="py-2.5 px-2">Earliest Expiry</th>
                <th className="py-2.5 px-2">Alerts</th>
                <th className="py-2.5 px-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0]">
              {loading && items.length === 0 ? (
                <tr>
                  <td colSpan={8} className="p-8 text-center text-[#64748B]">
                    Loading inventory batches...
                  </td>
                </tr>
              ) : items.length === 0 ? (
                <tr>
                  <td colSpan={8} className="p-8 text-center text-[#64748B]">
                    No items match the current inventory filter.
                  </td>
                </tr>
              ) : (
                items.map((row) => {
                  const expanded = expandedIds.has(row.item.id);
                  const sched = formatScheduleBadge(row.item.drugSchedule);
                  return (
                    <React.Fragment key={row.item.id}>
                      <tr className="hover:bg-[#F8FAFC]">
                        <td className="py-2.5 px-3">
                          <button
                            type="button"
                            onClick={() => toggleExpand(row.item.id)}
                            className="p-0.5 text-[#64748B] hover:text-[#0F172A] cursor-pointer"
                          >
                            {expanded ? (
                              <ChevronDown className="w-4 h-4" />
                            ) : (
                              <ChevronRight className="w-4 h-4" />
                            )}
                          </button>
                        </td>
                        <td className="py-2.5 px-2">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="font-semibold text-[#0F172A]">{row.item.brandName}</span>
                            <span className="font-mono-num text-[10px] text-[#64748B]">
                              {row.item.sku}
                            </span>
                            {row.item.drugSchedule !== 'GENERAL' && (
                              <span
                                className={`text-[9px] font-bold px-1 py-0.5 rounded border ${sched.tone}`}
                              >
                                {sched.label}
                              </span>
                            )}
                          </div>
                          <div className="text-[11px] text-[#475569]">{row.item.genericSalt}</div>
                        </td>
                        <td className="py-2.5 px-2 text-[#475569]">
                          <div>{row.item.dosageForm}</div>
                          <div className="font-mono-num text-[10px] text-[#64748B]">
                            {row.item.unitsPerPack}/pack · Tax {row.item.taxRatePercent}%
                          </div>
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num">
                          <div className="font-semibold text-[#0F172A]">{row.formattedAvailable}</div>
                          <div className="text-[10px] text-[#64748B]">
                            {row.totalAvailableBaseUnits} base units
                          </div>
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num text-[#64748B]">
                          {row.item.reorderLevelBaseUnits}
                        </td>
                        <td className="py-2.5 px-2 font-mono-num text-[#334155]">
                          {row.earliestValidExpiry ? (
                            <div>
                              <div>{row.earliestValidExpiry}</div>
                              <div className="text-[10px] text-[#64748B]">
                                MRP {formatMoney(row.earliestValidMrpPerPack ?? 0, currency)}
                              </div>
                            </div>
                          ) : (
                            <span className="text-[#94A3B8]">None</span>
                          )}
                        </td>
                        <td className="py-2.5 px-2">
                          <div className="flex flex-wrap gap-1">
                            {row.lowStock && (
                              <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded border border-[#FDE68A] bg-[#FFFBEB] text-[#B45309] text-[10px] font-semibold">
                                <AlertCircle className="w-2.5 h-2.5" />
                                LOW
                              </span>
                            )}
                            {row.nearExpiryBatchCount > 0 && (
                              <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded border border-[#FDE68A] bg-[#FFFBEB] text-[#B45309] text-[10px] font-semibold">
                                <Clock className="w-2.5 h-2.5" />
                                {row.nearExpiryBatchCount} NEAR EXP
                              </span>
                            )}
                            {row.expiredBatchCount > 0 && (
                              <span className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] text-[10px] font-semibold">
                                {row.expiredBatchCount} EXPIRED ({row.totalExpiredBaseUnits}u)
                              </span>
                            )}
                            {!row.lowStock && row.nearExpiryBatchCount === 0 && row.expiredBatchCount === 0 && (
                              <span className="px-1.5 py-0.5 rounded border border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] text-[10px] font-semibold">
                                HEALTHY
                              </span>
                            )}
                          </div>
                        </td>
                        <td className="py-2.5 px-3 text-right whitespace-nowrap space-x-1.5">
                          <button
                            type="button"
                            onClick={() => toggleExpand(row.item.id)}
                            className="px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium text-[#334155] cursor-pointer"
                          >
                            {row.batches.length} Batches
                          </button>
                          {canManage && (
                            <button
                              type="button"
                              onClick={() => openMedModal(row.item)}
                              title="Edit Medicine Catalog"
                              className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
                            >
                              <Edit3 className="w-3.5 h-3.5" />
                            </button>
                          )}
                        </td>
                      </tr>

                      {/* Expanded Batch Matrix */}
                      {expanded && (
                        <tr className="bg-[#F8FAFC]">
                          <td colSpan={8} className="px-6 py-3">
                            <div className="border border-[#E2E8F0] rounded bg-white overflow-x-auto">
                              <table className="w-full text-left border-collapse text-[11px]">
                                <thead>
                                  <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-[#64748B] uppercase">
                                    <th className="py-1.5 px-3">Batch #</th>
                                    <th className="py-1.5 px-2">Expiry Date</th>
                                    <th className="py-1.5 px-2">Status</th>
                                    <th className="py-1.5 px-2 text-right">Remaining</th>
                                    <th className="py-1.5 px-2 text-right">Purchase / MRP</th>
                                    <th className="py-1.5 px-2 text-right">Lock Ver</th>
                                    <th className="py-1.5 px-3 text-right">Adjustment</th>
                                  </tr>
                                </thead>
                                <tbody className="divide-y divide-[#F1F5F9]">
                                  {row.batches.length === 0 ? (
                                    <tr>
                                      <td colSpan={7} className="py-3 text-center text-[#64748B]">
                                        No batches received yet. Record a Purchase Invoice to add stock.
                                      </td>
                                    </tr>
                                  ) : (
                                    row.batches.map((b) => (
                                      <tr key={b.id}>
                                        <td className="py-1.5 px-3 font-mono-num font-semibold text-[#0F172A]">
                                          {b.batchNumber}
                                        </td>
                                        <td className="py-1.5 px-2 font-mono-num">
                                          {b.expiryDate} ({b.daysToExpiry}d)
                                        </td>
                                        <td className="py-1.5 px-2">
                                          <span
                                            className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold ${
                                              b.expiryStatus === 'EXPIRED'
                                                ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                                                : b.expiryStatus === 'NEAR_EXPIRY'
                                                  ? 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]'
                                                  : 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                            }`}
                                          >
                                            {b.expiryStatus === 'EXPIRED'
                                              ? 'BLOCKED (EXPIRED)'
                                              : b.expiryStatus === 'NEAR_EXPIRY'
                                                ? 'NEAR EXPIRY'
                                                : 'ACTIVE'}
                                          </span>
                                        </td>
                                        <td className="py-1.5 px-2 text-right font-mono-num font-medium">
                                          {b.formattedRemaining} ({b.baseUnitsAvailable}u)
                                        </td>
                                        <td className="py-1.5 px-2 text-right font-mono-num text-[#475569]">
                                          {formatMoney(b.purchaseRatePerPack, currency)} /{' '}
                                          {formatMoney(b.mrpPerPack, currency)}
                                        </td>
                                        <td className="py-1.5 px-2 text-right font-mono-num text-[#64748B]">
                                          v{b.version}
                                        </td>
                                        <td className="py-1.5 px-3 text-right">
                                          {canManage && (
                                            <button
                                              type="button"
                                              onClick={() => {
                                                setAdjustTarget({ item: row.item, batch: b });
                                                setAdjType(
                                                  b.expiryStatus === 'EXPIRED'
                                                    ? 'EXPIRED_WRITE_OFF'
                                                    : 'STOCK_COUNT_CORRECTION'
                                                );
                                                setAdjDelta(
                                                  b.expiryStatus === 'EXPIRED' && b.baseUnitsAvailable > 0
                                                    ? String(-b.baseUnitsAvailable)
                                                    : '-1'
                                                );
                                              }}
                                              className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#334155] cursor-pointer"
                                            >
                                              <SlidersHorizontal className="w-3 h-3 text-[#0F766E]" />
                                              <span>Adjust</span>
                                            </button>
                                          )}
                                        </td>
                                      </tr>
                                    ))
                                  )}
                                </tbody>
                              </table>
                            </div>
                          </td>
                        </tr>
                      )}
                    </React.Fragment>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Stock Adjustment Modal */}
      {adjustTarget && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md p-5 space-y-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Package className="w-4 h-4 text-[#0F766E]" />
                <h3 className="text-sm font-semibold text-[#0F172A]">
                  Audit-Logged Stock Adjustment
                </h3>
              </div>
              <button type="button" onClick={() => setAdjustTarget(null)} className="cursor-pointer">
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <div className="p-2.5 rounded bg-[#F8FAFC] border border-[#E2E8F0] text-xs">
              <div className="font-semibold text-[#0F172A]">{adjustTarget.item.brandName}</div>
              <div className="font-mono-num text-[#475569]">
                Batch {adjustTarget.batch.batchNumber} · Available:{' '}
                {adjustTarget.batch.baseUnitsAvailable} base units
              </div>
            </div>
            <form onSubmit={handleSubmitAdjustment} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Adjustment Type</label>
                <select
                  value={adjType}
                  onChange={(e) => setAdjType(e.target.value as AdjustmentType)}
                  className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded bg-white"
                >
                  <option value="STOCK_COUNT_CORRECTION">Stock Count Correction</option>
                  <option value="DAMAGED">Damaged / Breakage</option>
                  <option value="EXPIRED_WRITE_OFF">Expired Write-Off</option>
                  <option value="RETURN_TO_SUPPLIER">Return to Supplier</option>
                </select>
              </div>
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">
                  Delta Base Units (negative to deduct, positive to add)
                </label>
                <input
                  type="number"
                  required
                  value={adjDelta}
                  onChange={(e) => setAdjDelta(e.target.value)}
                  className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">
                  Mandatory Audit Reason *
                </label>
                <textarea
                  rows={2}
                  required
                  minLength={3}
                  value={adjReason}
                  onChange={(e) => setAdjReason(e.target.value)}
                  placeholder="Describe why stock is being adjusted..."
                  className="w-full px-3 py-1.5 text-xs border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setAdjustTarget(null)}
                  className="px-3 py-1.5 text-xs border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 text-xs bg-[#0F766E] text-white rounded font-medium cursor-pointer"
                >
                  Commit Adjustment
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Add / Edit Medicine Catalog Modal */}
      {medModalItem && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-xl p-5 space-y-3 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                {medModalItem === 'NEW' ? 'Add Medicine / Retail Item' : `Edit ${medModalItem.brandName}`}
              </h3>
              <button type="button" onClick={() => setMedModalItem(null)} className="cursor-pointer">
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={handleSaveMedicine} className="space-y-3 text-xs">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">SKU *</label>
                  <input
                    type="text"
                    required
                    value={medForm.sku}
                    onChange={(e) => setMedForm({ ...medForm, sku: e.target.value })}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Barcode</label>
                  <input
                    type="text"
                    value={medForm.barcode}
                    onChange={(e) => setMedForm({ ...medForm, barcode: e.target.value })}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Brand Name *</label>
                  <input
                    type="text"
                    required
                    value={medForm.brandName}
                    onChange={(e) => setMedForm({ ...medForm, brandName: e.target.value })}
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Manufacturer *</label>
                  <input
                    type="text"
                    required
                    value={medForm.manufacturer}
                    onChange={(e) => setMedForm({ ...medForm, manufacturer: e.target.value })}
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div>
                <MultiSaltInput
                  saltComponents={medForm.saltComponents}
                  isNotApplicable={medForm.isSaltNotApplicable}
                  suggestions={knownSalts}
                  onChange={(nextComponents, nextNotApplicable) =>
                    setMedForm({
                      ...medForm,
                      saltComponents: nextComponents,
                      isSaltNotApplicable: nextNotApplicable,
                      genericSalt: nextNotApplicable
                        ? 'N/A'
                        : nextComponents
                            .filter((s) => s.saltName.trim().length > 0)
                            .map((s) =>
                              s.strength.trim() ? `${s.saltName.trim()} ${s.strength.trim()}` : s.saltName.trim()
                            )
                            .join(' + '),
                    })
                  }
                />
              </div>

              <div className="grid grid-cols-3 gap-3">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Dosage Form</label>
                  <select
                    value={medForm.dosageForm}
                    onChange={(e) =>
                      setMedForm({ ...medForm, dosageForm: e.target.value as DosageForm })
                    }
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="TABLET">Tablet</option>
                    <option value="CAPSULE">Capsule</option>
                    <option value="SYRUP">Syrup</option>
                    <option value="INJECTION">Injection</option>
                    <option value="SURGICAL">Surgical</option>
                    <option value="OTC">OTC</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Pack Type</label>
                  <select
                    value={medForm.unitType}
                    onChange={(e) =>
                      setMedForm({ ...medForm, unitType: e.target.value as UnitType })
                    }
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="STRIP">Strip</option>
                    <option value="BOTTLE">Bottle</option>
                    <option value="BOX">Box</option>
                    <option value="PIECE">Piece</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Units / Pack *</label>
                  <input
                    type="number"
                    min={1}
                    required
                    value={medForm.unitsPerPack}
                    onChange={(e) =>
                      setMedForm({
                        ...medForm,
                        unitsPerPack: Math.max(1, Number.parseInt(e.target.value, 10) || 1),
                      })
                    }
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div className="grid grid-cols-3 gap-3">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Drug Schedule</label>
                  <select
                    value={medForm.drugSchedule}
                    onChange={(e) =>
                      setMedForm({ ...medForm, drugSchedule: e.target.value as DrugSchedule })
                    }
                    className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
                  >
                    <option value="GENERAL">General</option>
                    <option value="CONTROLLED_PSYCHOTROPIC">Controlled Psychotropic</option>
                    <option value="CONTROLLED_NARCOTIC">Controlled Narcotic</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Tax Rate %</label>
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={medForm.taxRatePercent}
                    onChange={(e) =>
                      setMedForm({
                        ...medForm,
                        taxRatePercent: Number.parseFloat(e.target.value) || 0,
                      })
                    }
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Reorder Level (Units)</label>
                  <input
                    type="number"
                    min={0}
                    value={medForm.reorderLevelBaseUnits}
                    onChange={(e) =>
                      setMedForm({
                        ...medForm,
                        reorderLevelBaseUnits: Math.max(0, Number.parseInt(e.target.value, 10) || 0),
                      })
                    }
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">
                    Default Course Days (Optional, Chronic Refills)
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={365}
                    placeholder="e.g. 30 for BP / Diabetes"
                    value={medForm.defaultCourseDays}
                    onChange={(e) =>
                      setMedForm({ ...medForm, defaultCourseDays: e.target.value })
                    }
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">HSN / Category Code</label>
                  <input
                    type="text"
                    value={medForm.hsnOrCategoryCode}
                    onChange={(e) =>
                      setMedForm({ ...medForm, hsnOrCategoryCode: e.target.value })
                    }
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setMedModalItem(null)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 bg-[#0F766E] text-white rounded font-medium cursor-pointer"
                >
                  Save Medicine
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <DistributorWhatsappModal
        open={waOrderOpen}
        onClose={() => setWaOrderOpen(false)}
        pharmacyName={storeSettings.storeName}
        initialLines={waOrderLines}
        subtitle="Pre-loaded from live Low Stock and Near-Expiry inventory across your pharmacy."
      />
    </div>
  );
};
