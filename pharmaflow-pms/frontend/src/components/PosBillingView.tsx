import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeftRight,
  CheckCircle2,
  Clock,
  CreditCard,
  Keyboard,
  PauseCircle,
  Plus,
  Printer,
  RefreshCw,
  Search,
  ShieldAlert,
  Trash2,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import { usePosKeyboardEngine } from '../hooks/usePosKeyboardEngine';
import { ApiError } from '../platform/apiClient';
import {
  ControlledPatientDetails,
  CustomerDto,
  HeldBillSummaryDto,
  PaymentMode,
  PosSearchItemDto,
  SalesBillDto,
  SellUnitMode,
  StockBatchDto,
  StoreSettingsDto,
} from '../types';
import { ControlledDrugModal } from './ControlledDrugModal';
import { PosKeyboardCheatSheetModal } from './PosKeyboardCheatSheetModal';
import { ReceiptPreviewModal } from './ReceiptPreviewModal';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney, formatScheduleBadge, formatUnitLabel, round2 } from '../utils/formatters';

interface CartLine {
  lineId: string;
  posItem: PosSearchItemDto;
  requestedBatchId: number | null; // null = Auto FEFO
  sellUnitMode: SellUnitMode;
  quantity: number;
  discountPercent: number;
  courseDays: number | '';
}

interface PaymentRow {
  id: string;
  paymentMode: PaymentMode;
  amount: string; // Entered in tenderCurrency (NPR or INR)
  referenceNo: string;
  tenderCurrency: 'NPR' | 'INR';
  exchangeRateApplied: string;
}

interface PosBillingViewProps {
  storeSettings: StoreSettingsDto;
  pendingRefillCustomerId?: number | null;
  onClearPendingRefill?: () => void;
  onSaleCompleted?: () => void;
}

let lineCounter = 1;
const nextLineId = () => `line-${lineCounter++}`;

export const PosBillingView: React.FC<PosBillingViewProps> = ({
  storeSettings,
  pendingRefillCustomerId,
  onClearPendingRefill,
  onSaleCompleted,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';
  const secondaryEnabled = storeSettings.secondaryCurrencyEnabled !== false;
  const allowCashierFxOverride = storeSettings.allowCashierFxOverride !== false;
  const configuredInrRate =
    storeSettings.fxRateMode === 'CUSTOM'
      ? (storeSettings.customFxRate ?? 1.6)
      : (storeSettings.officialPeggedRate ?? 1.6);

  const searchInputRef = useRef<HTMLInputElement>(null);
  const searchResultRefs = useRef<Array<HTMLDivElement | null>>([]);
  const cartCellRefs = useRef<Record<string, Array<HTMLElement | null>>>({});
  const customerSelectRef = useRef<HTMLSelectElement>(null);
  const billDiscountRef = useRef<HTMLInputElement>(null);
  const paymentAmountRefs = useRef<Record<string, HTMLInputElement | null>>({});

  const [catalog, setCatalog] = useState<PosSearchItemDto[]>([]);
  const [customers, setCustomers] = useState<CustomerDto[]>([]);
  const [selectedCustomerId, setSelectedCustomerId] = useState<number | null>(null);
  const [loadingCatalog, setLoadingCatalog] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [highlightedIdx, setHighlightedIdx] = useState(0);
  const [searchDropdownOpen, setSearchDropdownOpen] = useState(false);

  const [liveFxRate, setLiveFxRate] = useState<number>(configuredInrRate);
  const [changeCurrency, setChangeCurrency] = useState<'NPR' | 'INR'>('NPR');
  const [activeCartRowIdx, setActiveCartRowIdx] = useState<number | null>(null);
  const [focusedPayRowId, setFocusedPayRowId] = useState<string>('pay-1');
  const [showCheatSheet, setShowCheatSheet] = useState(false);

  // Quick Inline Customer Registration Modal (Alt+N)
  const [showQuickCustomerModal, setShowQuickCustomerModal] = useState(false);
  const [quickCustName, setQuickCustName] = useState('');
  const [quickCustPhone, setQuickCustPhone] = useState('');
  const [quickCustLimit, setQuickCustLimit] = useState('5000');
  const [quickCustSaving, setQuickCustSaving] = useState(false);

  // Keyboard selection indices inside Held Drawer & Substitutes Modal
  const [heldSelectedIdx, setHeldSelectedIdx] = useState(0);
  const [subSelectedIdx, setSubSelectedIdx] = useState(0);

  const [subModalSource, setSubModalSource] = useState<{
    item: PosSearchItemDto['item'];
    replaceLineId?: string;
    sourceMarginPercent?: number | null;
  } | null>(null);
  const [substitutes, setSubstitutes] = useState<PosSearchItemDto[]>([]);
  const [loadingSubs, setLoadingSubs] = useState(false);

  const [cart, setCart] = useState<CartLine[]>([]);
  const [activeHeldBillId, setActiveHeldBillId] = useState<number | null>(null);
  const [customerName, setCustomerName] = useState('Walk-in Customer');
  const [customerPhone, setCustomerPhone] = useState('');
  const [billDiscountPercent, setBillDiscountPercent] = useState(0);
  const [holdLabel, setHoldLabel] = useState('');
  const [notes, setNotes] = useState('');

  const [controlledDetails, setControlledDetails] = useState<ControlledPatientDetails | null>(null);
  const [showControlledModal, setShowControlledModal] = useState(false);

  const [payments, setPayments] = useState<PaymentRow[]>([
    {
      id: 'pay-1',
      paymentMode: 'CASH',
      amount: '',
      referenceNo: '',
      tenderCurrency: 'NPR',
      exchangeRateApplied: configuredInrRate.toFixed(4),
    },
  ]);
  const [isPaymentManuallyEdited, setIsPaymentManuallyEdited] = useState(false);

  const [heldBills, setHeldBills] = useState<HeldBillSummaryDto[]>([]);
  const [showHeldDrawer, setShowHeldDrawer] = useState(false);

  const [previewBill, setPreviewBill] = useState<SalesBillDto | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  const loadPosData = useCallback(async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent === true;
    if (!silent) {
      setLoadingCatalog(true);
    }
    try {
      const [items, held, custs] = await Promise.all([
        pharmaApi.searchPosItems(),
        pharmaApi.listHeldBills(),
        pharmaApi.listCustomers().catch(() => []),
      ]);
      setCatalog(items);
      setCart((prevCart) => {
        if (prevCart.length === 0) return prevCart;
        const byId = new Map(items.map((item) => [item.item.id, item]));
        let changed = false;
        const next = prevCart.map((line) => {
          const fresh = byId.get(line.posItem.item.id);
          if (!fresh) return line;
          changed = true;
          return { ...line, posItem: fresh };
        });
        return changed ? next : prevCart;
      });
      setHeldBills(held);
      setCustomers(custs);
      setFeedback((prev) => (prev?.kind === 'error' && prev.text.includes('Failed to load POS') ? null : prev));
    } catch (err) {
      if (!silent) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load POS catalog',
        });
      }
    } finally {
      if (!silent) {
        setLoadingCatalog(false);
      }
    }
  }, []);

  const selectedCustomer = useMemo(
    () => customers.find((c) => c.id === selectedCustomerId) ?? null,
    [customers, selectedCustomerId]
  );

  const handleOpenSubstitutes = async (
    item: PosSearchItemDto['item'],
    replaceLineId?: string
  ) => {
    const sourceEntry = catalog.find((c) => c.item.id === item.id);
    setSubModalSource({
      item,
      replaceLineId,
      sourceMarginPercent: sourceEntry?.estimatedMarginPercent ?? null,
    });
    setLoadingSubs(true);
    setSubstitutes([]);
    try {
      const list = await pharmaApi.findGenericSubstitutes(item.id);
      setSubstitutes(list);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to query generic salt substitutes',
      });
    } finally {
      setLoadingSubs(false);
    }
  };

  const handleRefillCustomerRx = useCallback(
    async (custId: number) => {
      try {
        const [rx, latestCatalog, custList] = await Promise.all([
          pharmaApi.getLastCustomerRx(custId),
          catalog.length > 0 ? Promise.resolve(catalog) : pharmaApi.searchPosItems(),
          customers.length > 0 ? Promise.resolve(customers) : pharmaApi.listCustomers(),
        ]);
        const cust = custList.find((c) => c.id === custId);
        if (cust) {
          setSelectedCustomerId(cust.id);
          setCustomerName(cust.name);
          setCustomerPhone(cust.phone);
        }
        if (rx.lines.length === 0) {
          setFeedback({
            kind: 'error',
            text: `No finalized prescription history found for ${rx.customerName}.`,
          });
          return;
        }
        const newLines: CartLine[] = [];
        const unavailable: string[] = [];
        for (const line of rx.lines) {
          const posItem = latestCatalog.find((c) => c.item.id === line.itemId);
          if (posItem && posItem.totalAvailableBaseUnits > 0) {
            newLines.push({
              lineId: nextLineId(),
              posItem,
              requestedBatchId: null,
              sellUnitMode: line.sellUnitMode,
              quantity: line.quantity,
              discountPercent: 0,
              courseDays: posItem.item.defaultCourseDays ?? '',
            });
          } else {
            unavailable.push(line.brandName);
          }
        }
        if (newLines.length > 0) {
          setCart(newLines);
        }
        if (rx.controlledPatientDetails) {
          setControlledDetails(rx.controlledPatientDetails);
        }
        setFeedback({
          kind: newLines.length > 0 ? 'success' : 'error',
          text:
            unavailable.length > 0
              ? `Loaded refill from ${rx.sourceInvoiceNumber} (${newLines.length} item(s); out of stock: ${unavailable.join(', ')}).`
              : `Loaded ${newLines.length} chronic Rx items from ${rx.sourceInvoiceNumber} for ${rx.customerName}.`,
        });
      } catch (err) {
        setFeedback({
          kind: 'error',
          text: err instanceof ApiError ? err.message : 'Failed to load previous prescription',
        });
      }
    },
    [catalog, customers]
  );

  useEffect(() => {
    if (pendingRefillCustomerId != null && !loadingCatalog) {
      void handleRefillCustomerRx(pendingRefillCustomerId);
      onClearPendingRefill?.();
    }
  }, [pendingRefillCustomerId, loadingCatalog, handleRefillCustomerRx, onClearPendingRefill]);

  useEffect(() => {
    setLiveFxRate(configuredInrRate);
    if (secondaryEnabled && storeSettings.fxRateMode === 'LIVE_AUTO') {
      void pharmaApi
        .getLiveFxRate('INR', 'NPR')
        .then((res) => {
          if (res.rate > 0) setLiveFxRate(res.rate);
        })
        .catch(() => null);
    }
  }, [configuredInrRate, secondaryEnabled, storeSettings.fxRateMode]);

  useEffect(() => {
    void loadPosData();
    searchInputRef.current?.focus();
    return subscribeRealtime(['POS', 'INVENTORY', 'PURCHASES', 'CUSTOMERS', 'RECONNECTED'], () => {
      void loadPosData({ silent: true });
    });
  }, [loadPosData]);

  // Sub-5ms instant local search over preloaded POS catalog
  const filteredSearchResults = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return catalog.slice(0, 12);
    return catalog
      .filter(({ item }) => {
        return (
          item.brandName.toLowerCase().includes(q) ||
          item.genericSalt.toLowerCase().includes(q) ||
          item.sku.toLowerCase().includes(q) ||
          (item.barcode && item.barcode.toLowerCase().includes(q)) ||
          item.manufacturer.toLowerCase().includes(q)
        );
      })
      .slice(0, 15);
  }, [catalog, searchQuery]);

  useEffect(() => {
    setHighlightedIdx(0);
  }, [searchQuery]);

  const controlledLines = useMemo(
    () => cart.filter((l) => l.posItem.item.drugSchedule !== 'GENERAL'),
    [cart]
  );
  const hasControlledItems = controlledLines.length > 0;

  // Accurate preview calculations matching backend BigDecimal HALF_UP
  const totals = useMemo(() => {
    let subtotal = 0;
    let lineDiscTotal = 0;

    const lineCalcs = cart.map((line) => {
      const { item, validBatches } = line.posItem;
      const selectedBatch: StockBatchDto | undefined = line.requestedBatchId
        ? validBatches.find((b) => b.id === line.requestedBatchId)
        : validBatches[0];

      const mrpPerPack = selectedBatch?.mrpPerPack ?? 0;
      const gross =
        line.sellUnitMode === 'PACK'
          ? round2(mrpPerPack * line.quantity)
          : round2((mrpPerPack * line.quantity) / item.unitsPerPack);
      const disc = round2((gross * line.discountPercent) / 100);
      const netAfterLine = round2(gross - disc);
      subtotal = round2(subtotal + gross);
      lineDiscTotal = round2(lineDiscTotal + disc);
      return { line, selectedBatch, mrpPerPack, gross, disc, netAfterLine };
    });

    const netAfterLineTotal = round2(subtotal - lineDiscTotal);
    const billDiscAmount = round2((netAfterLineTotal * billDiscountPercent) / 100);

    let allocatedBillDisc = 0;
    let taxableTotal = 0;
    let taxTotal = 0;

    const finalLines = lineCalcs.map((entry, idx) => {
      let billDiscShare = 0;
      if (billDiscAmount > 0 && netAfterLineTotal > 0) {
        if (idx === lineCalcs.length - 1) {
          billDiscShare = round2(billDiscAmount - allocatedBillDisc);
        } else {
          billDiscShare = round2((billDiscAmount * entry.netAfterLine) / netAfterLineTotal);
        }
      }
      allocatedBillDisc = round2(allocatedBillDisc + billDiscShare);
      const taxable = Math.max(0, round2(entry.netAfterLine - billDiscShare));
      const tax = round2((taxable * entry.line.posItem.item.taxRatePercent) / 100);
      const lineTotal = round2(taxable + tax);
      taxableTotal = round2(taxableTotal + taxable);
      taxTotal = round2(taxTotal + tax);
      return { ...entry, taxable, tax, lineTotal };
    });

    const grandTotal = round2(taxableTotal + taxTotal);
    const paidAmount = round2(
      payments.reduce((acc, p) => {
        const entered = Math.max(0, Number.parseFloat(p.amount) || 0);
        if (p.tenderCurrency === 'INR') {
          const r = Math.max(0.01, Number.parseFloat(p.exchangeRateApplied) || liveFxRate);
          return acc + round2(entered * r);
        }
        return acc + entered;
      }, 0)
    );
    const changeAmount = Math.max(0, round2(paidAmount - grandTotal));
    const balanceDue = Math.max(0, round2(grandTotal - paidAmount));

    return {
      finalLines,
      subtotal,
      lineDiscTotal,
      billDiscAmount,
      taxableTotal,
      taxTotal,
      grandTotal,
      paidAmount,
      changeAmount,
      balanceDue,
    };
  }, [cart, billDiscountPercent, payments, liveFxRate]);

  // Auto-synchronize single payment input with Grand Total unless manually edited or split
  useEffect(() => {
    if (cart.length === 0) {
      setIsPaymentManuallyEdited(false);
      setChangeCurrency('NPR');
      setPayments((prev) =>
        prev.length === 1 &&
        prev[0].amount === '' &&
        prev[0].paymentMode === 'CASH' &&
        prev[0].tenderCurrency === 'NPR'
          ? prev
          : [
              {
                id: 'pay-1',
                paymentMode: 'CASH',
                amount: '',
                referenceNo: '',
                tenderCurrency: 'NPR',
                exchangeRateApplied: liveFxRate.toFixed(4),
              },
            ]
      );
      return;
    }
    if (!isPaymentManuallyEdited && payments.length === 1) {
      const p0 = payments[0];
      const r0 = p0.tenderCurrency === 'INR' ? Math.max(0.01, Number.parseFloat(p0.exchangeRateApplied) || liveFxRate) : 1;
      const targetStr =
        p0.tenderCurrency === 'INR'
          ? round2(totals.grandTotal / r0).toFixed(2)
          : totals.grandTotal.toFixed(2);
      if (p0.amount !== targetStr) {
        setPayments([{ ...p0, amount: targetStr }]);
      }
    }
  }, [totals.grandTotal, cart.length, isPaymentManuallyEdited, payments, liveFxRate]);

  const focusCartCell = useCallback(
    (rowIdx: number, colIdx = 2) => {
      if (cart.length === 0) return;
      const safeRow = Math.max(0, Math.min(cart.length - 1, rowIdx));
      const safeCol = Math.max(0, Math.min(5, colIdx));
      const targetLine = cart[safeRow];
      setActiveCartRowIdx(safeRow);
      requestAnimationFrame(() => {
        const el = cartCellRefs.current[targetLine.lineId]?.[safeCol];
        if (el) {
          el.focus();
          if (el instanceof HTMLInputElement) {
            el.select();
          }
        }
      });
    },
    [cart]
  );

  const addItemToCart = useCallback(
    (posItem: PosSearchItemDto, jumpToCartQty = false) => {
      setFeedback(null);
      if (posItem.totalAvailableBaseUnits <= 0) {
        setFeedback({
          kind: 'error',
          text: `${posItem.item.brandName} has zero non-expired stock available.`,
        });
        return;
      }

      const newLineId = nextLineId();
      let targetIdx = 0;

      setCart((prev) => {
        const existingIdx = prev.findIndex(
          (l) => l.posItem.item.id === posItem.item.id && l.requestedBatchId === null
        );
        if (existingIdx >= 0) {
          targetIdx = existingIdx;
          const next = [...prev];
          next[existingIdx] = {
            ...next[existingIdx],
            quantity: next[existingIdx].quantity + 1,
          };
          return next;
        }
        targetIdx = prev.length;
        return [
          ...prev,
          {
            lineId: newLineId,
            posItem,
            requestedBatchId: null,
            sellUnitMode: 'PACK',
            quantity: 1,
            discountPercent: 0,
            courseDays: posItem.item.defaultCourseDays ?? '',
          },
        ];
      });

      if (posItem.item.drugSchedule !== 'GENERAL' && !controlledDetails) {
        setShowControlledModal(true);
      }
      setSearchQuery('');
      setSearchDropdownOpen(false);
      if (jumpToCartQty) {
        setTimeout(() => {
          const idx = Math.max(0, targetIdx);
          setActiveCartRowIdx(idx);
          const lineList = cartCellRefs.current;
          const targetId = Object.keys(lineList)[idx] ?? newLineId;
          const qtyEl = lineList[targetId]?.[2] ?? lineList[newLineId]?.[2];
          if (qtyEl) {
            qtyEl.focus();
            if (qtyEl instanceof HTMLInputElement) qtyEl.select();
          }
        }, 20);
      } else {
        searchInputRef.current?.focus();
      }
    },
    [controlledDetails]
  );

  const handleSearchKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setSearchDropdownOpen(true);
      setHighlightedIdx((prev) => {
        const next = Math.min(prev + 1, Math.max(0, filteredSearchResults.length - 1));
        requestAnimationFrame(() => searchResultRefs.current[next]?.scrollIntoView({ block: 'nearest' }));
        return next;
      });
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setHighlightedIdx((prev) => {
        const next = Math.max(0, prev - 1);
        requestAnimationFrame(() => searchResultRefs.current[next]?.scrollIntoView({ block: 'nearest' }));
        return next;
      });
    } else if (e.altKey && e.key.toLowerCase() === 's') {
      e.preventDefault();
      if (filteredSearchResults[highlightedIdx]) {
        void handleOpenSubstitutes(filteredSearchResults[highlightedIdx].item);
      }
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const q = searchQuery.trim().toLowerCase();
      const exactBarcode = catalog.find(
        (c) =>
          (c.item.barcode && c.item.barcode.toLowerCase() === q) ||
          c.item.sku.toLowerCase() === q
      );
      if (exactBarcode) {
        addItemToCart(exactBarcode, e.shiftKey);
      } else if (filteredSearchResults[highlightedIdx]) {
        addItemToCart(filteredSearchResults[highlightedIdx], e.shiftKey);
      }
    } else if (e.key === 'Escape') {
      setSearchDropdownOpen(false);
    }
  };

  const resetCart = useCallback(() => {
    setCart([]);
    setActiveCartRowIdx(null);
    setActiveHeldBillId(null);
    setSelectedCustomerId(null);
    setCustomerName('Walk-in Customer');
    setCustomerPhone('');
    setBillDiscountPercent(0);
    setHoldLabel('');
    setNotes('');
    setControlledDetails(null);
    setChangeCurrency('NPR');
    setIsPaymentManuallyEdited(false);
    setPayments([
      {
        id: 'pay-1',
        paymentMode: 'CASH',
        amount: '',
        referenceNo: '',
        tenderCurrency: 'NPR',
        exchangeRateApplied: liveFxRate.toFixed(4),
      },
    ]);
    setFocusedPayRowId('pay-1');
    requestAnimationFrame(() => searchInputRef.current?.focus());
  }, [liveFxRate]);

  const handleHoldBill = useCallback(async () => {
    if (cart.length === 0) {
      setFeedback({ kind: 'error', text: 'Add at least one medicine before parking a bill.' });
      return;
    }
    setSubmitting(true);
    setFeedback(null);
    try {
      const held = await pharmaApi.holdBill({
        heldBillId: activeHeldBillId,
        customerId: selectedCustomerId,
        customerName: customerName.trim() || 'Walk-in Customer',
        customerPhone: customerPhone.trim(),
        billDiscountPercent,
        holdLabel: holdLabel.trim(),
        notes: notes.trim(),
        controlledPatientDetails: hasControlledItems ? controlledDetails : null,
        items: cart.map((l) => ({
          itemId: l.posItem.item.id,
          requestedBatchId: l.requestedBatchId,
          sellUnitMode: l.sellUnitMode,
          quantity: l.quantity,
          discountPercent: l.discountPercent,
          courseDays: l.courseDays === '' ? null : l.courseDays,
        })),
      });
      setFeedback({
        kind: 'success',
        text: held.offlineQueued
          ? `Held bill "${held.holdLabel ?? 'Queued'}" saved offline — will sync automatically when connection returns.`
          : `Bill parked (${held.holdLabel ?? `#${held.id}`}). Counter ready for next customer.`,
      });
      resetCart();
      if (!held.offlineQueued) {
        await loadPosData();
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to park bill',
      });
    } finally {
      setSubmitting(false);
    }
  }, [
    cart,
    activeHeldBillId,
    customerName,
    customerPhone,
    billDiscountPercent,
    holdLabel,
    notes,
    hasControlledItems,
    controlledDetails,
    loadPosData,
  ]);

  const handleFinalizeBill = useCallback(async () => {
    if (cart.length === 0) {
      setFeedback({ kind: 'error', text: 'Cart is empty.' });
      return;
    }
    if (hasControlledItems && !controlledDetails) {
      setShowControlledModal(true);
      setFeedback({
        kind: 'error',
        text: 'Controlled substance compliance details are required before checkout.',
      });
      return;
    }

    const parsedPayments = payments
      .map((p) => {
        const entered = Math.max(0, Number.parseFloat(p.amount) || 0);
        const rate =
          p.tenderCurrency === 'INR'
            ? Math.max(0.01, Number.parseFloat(p.exchangeRateApplied) || liveFxRate)
            : 1;
        const nprEquiv = p.tenderCurrency === 'INR' ? round2(entered * rate) : entered;
        return {
          paymentMode: p.paymentMode,
          amount: nprEquiv,
          referenceNo: p.referenceNo.trim(),
          tenderCurrency: p.tenderCurrency,
          tenderAmount: entered,
          exchangeRateApplied: rate,
        };
      })
      .filter((p) => p.amount > 0);

    if (parsedPayments.length === 0) {
      parsedPayments.push({
        paymentMode: payments[0]?.paymentMode ?? 'CASH',
        amount: isPaymentManuallyEdited ? 0 : totals.grandTotal,
        referenceNo: '',
        tenderCurrency: 'NPR',
        tenderAmount: isPaymentManuallyEdited ? 0 : totals.grandTotal,
        exchangeRateApplied: 1,
      });
    }

    const walkInHasUnpaidCredit =
      selectedCustomerId === null &&
      (totals.balanceDue > 0 || parsedPayments.some((p) => p.paymentMode === 'CREDIT_ACCOUNT'));
    if (walkInHasUnpaidCredit) {
      setFeedback({
        kind: 'error',
        text: 'Walk-in customers cannot purchase on credit. Collect full payment or select/register a customer.',
      });
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    try {
      const finalized = await pharmaApi.finalizeBill({
        heldBillId: activeHeldBillId,
        customerId: selectedCustomerId,
        customerName: customerName.trim() || 'Walk-in Customer',
        customerPhone: customerPhone.trim(),
        billDiscountPercent,
        notes: notes.trim(),
        controlledPatientDetails: hasControlledItems ? controlledDetails : null,
        changeCurrency,
        items: cart.map((l) => ({
          itemId: l.posItem.item.id,
          requestedBatchId: l.requestedBatchId,
          sellUnitMode: l.sellUnitMode,
          quantity: l.quantity,
          discountPercent: l.discountPercent,
          courseDays: l.courseDays === '' ? null : l.courseDays,
        })),
        payments: parsedPayments,
      });
      setPreviewBill(finalized);
      setFeedback({
        kind: 'success',
        text: finalized.offlineQueued
          ? `Sale ${finalized.invoiceNumber} (${formatMoney(finalized.grandTotal, currency)}) queued in offline outbox — will sync automatically.`
          : `Invoice ${finalized.invoiceNumber} finalized (${formatMoney(finalized.grandTotal, currency)}).`,
      });
      resetCart();
      if (!finalized.offlineQueued) {
        await loadPosData();
        onSaleCompleted?.();
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        void loadPosData({ silent: true });
      }
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Checkout failed',
      });
    } finally {
      setSubmitting(false);
    }
  }, [
    cart,
    hasControlledItems,
    controlledDetails,
    payments,
    totals.grandTotal,
    totals.balanceDue,
    isPaymentManuallyEdited,
    selectedCustomerId,
    activeHeldBillId,
    customerName,
    customerPhone,
    billDiscountPercent,
    notes,
    changeCurrency,
    liveFxRate,
    currency,
    resetCart,
    loadPosData,
    onSaleCompleted,
  ]);

  const handleResumeHeldBill = async (heldId: number) => {
    try {
      const fullBill = await pharmaApi.getBill(heldId);
      const latestCatalog = await pharmaApi.searchPosItems();
      setCatalog(latestCatalog);

      const resumedLines: CartLine[] = [];
      for (const itemLine of fullBill.items) {
        const posItem = latestCatalog.find((c) => c.item.id === itemLine.itemId);
        if (posItem) {
          resumedLines.push({
            lineId: nextLineId(),
            posItem,
            requestedBatchId: itemLine.requestedBatchId,
            sellUnitMode: itemLine.sellUnitMode,
            quantity: itemLine.quantity,
            discountPercent: itemLine.discountPercent,
            courseDays: itemLine.courseDays ?? posItem.item.defaultCourseDays ?? '',
          });
        }
      }

      setCart(resumedLines);
      setActiveHeldBillId(fullBill.id);
      setCustomerName(fullBill.customerName);
      setCustomerPhone(fullBill.customerPhone);
      setBillDiscountPercent(fullBill.billDiscountPercent);
      setHoldLabel(fullBill.holdLabel ?? '');
      setNotes(fullBill.notes ?? '');
      setControlledDetails(fullBill.controlledPatientDetails);
      setPayments([
        {
          id: 'pay-1',
          paymentMode: 'CASH',
          amount: '',
          referenceNo: '',
          tenderCurrency: 'NPR',
          exchangeRateApplied: liveFxRate.toFixed(4),
        },
      ]);
      setShowHeldDrawer(false);
      setFeedback({
        kind: 'success',
        text: `Resumed held bill: ${fullBill.holdLabel ?? `#${fullBill.id}`}`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to resume held bill',
      });
    }
  };

  const handleDiscardHeld = async (heldId: number) => {
    try {
      await pharmaApi.discardHeldBill(heldId);
      setHeldBills((prev) => prev.filter((h) => h.id !== heldId));
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Could not discard held bill',
      });
    }
  };

  const handleQuickRegisterCustomer = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!quickCustName.trim()) return;
    setQuickCustSaving(true);
    setFeedback(null);
    try {
      const created = await pharmaApi.createCustomer({
        name: quickCustName.trim(),
        phone: quickCustPhone.trim(),
        phoneCountryCode: '+977',
        creditLimit: Number.parseFloat(quickCustLimit) || 5000,
      });
      setCustomers((prev) => [created, ...prev]);
      setSelectedCustomerId(created.id);
      setCustomerName(created.name);
      setCustomerPhone(created.phone ? `${created.phoneCountryCode ?? '+977'} ${created.phone}` : '');
      setShowQuickCustomerModal(false);
      setQuickCustName('');
      setQuickCustPhone('');
      setFeedback({ kind: 'success', text: `Customer "${created.name}" registered & selected on POS.` });
      requestAnimationFrame(() => searchInputRef.current?.focus());
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof ApiError ? err.message : 'Failed to quick-register customer',
      });
    } finally {
      setQuickCustSaving(false);
    }
  };

  const togglePaymentRowCurrency = useCallback(
    (targetRowId?: string) => {
      if (!secondaryEnabled) return;
      const rowId = targetRowId || focusedPayRowId || payments[0]?.id;
      setPayments((prev) =>
        prev.map((p) => {
          if (p.id !== rowId) return p;
          const nextCur: 'NPR' | 'INR' = p.tenderCurrency === 'NPR' ? 'INR' : 'NPR';
          const rate = Math.max(0.01, Number.parseFloat(p.exchangeRateApplied) || liveFxRate);
          const curVal = Number.parseFloat(p.amount) || 0;
          let nextAmount = p.amount;
          if (!isPaymentManuallyEdited && payments.length === 1) {
            nextAmount =
              nextCur === 'INR'
                ? round2(totals.grandTotal / rate).toFixed(2)
                : totals.grandTotal.toFixed(2);
          } else if (curVal > 0) {
            nextAmount =
              nextCur === 'INR'
                ? round2(curVal / rate).toFixed(2)
                : round2(curVal * rate).toFixed(2);
          }
          return {
            ...p,
            tenderCurrency: nextCur,
            amount: nextAmount,
            exchangeRateApplied: rate.toFixed(4),
          };
        })
      );
    },
    [secondaryEnabled, focusedPayRowId, payments, liveFxRate, isPaymentManuallyEdited, totals.grandTotal]
  );

  const addPaymentSplitRow = useCallback(() => {
    const newId = `pay-${Date.now()}`;
    setIsPaymentManuallyEdited(true);
    setPayments((prev) => [
      ...prev,
      {
        id: newId,
        paymentMode: 'QR_DIGITAL',
        amount: totals.balanceDue > 0 ? totals.balanceDue.toFixed(2) : '0.00',
        referenceNo: '',
        tenderCurrency: 'NPR',
        exchangeRateApplied: liveFxRate.toFixed(4),
      },
    ]);
    setFocusedPayRowId(newId);
    requestAnimationFrame(() => {
      paymentAmountRefs.current[newId]?.focus();
      paymentAmountRefs.current[newId]?.select();
    });
  }, [totals.balanceDue, liveFxRate]);

  const applyExactPayment = useCallback(() => {
    setIsPaymentManuallyEdited(false);
    const activeRow = payments.find((p) => p.id === focusedPayRowId) ?? payments[0];
    const mode = activeRow?.paymentMode ?? 'CASH';
    const cur = activeRow?.tenderCurrency ?? 'NPR';
    const rate = Math.max(0.01, Number.parseFloat(activeRow?.exchangeRateApplied || '') || liveFxRate);
    const amt =
      cur === 'INR'
        ? round2(totals.grandTotal / rate).toFixed(2)
        : totals.grandTotal.toFixed(2);
    const id = 'pay-1';
    setPayments([
      {
        id,
        paymentMode: mode,
        amount: amt,
        referenceNo: '',
        tenderCurrency: cur,
        exchangeRateApplied: rate.toFixed(4),
      },
    ]);
    setFocusedPayRowId(id);
    requestAnimationFrame(() => {
      paymentAmountRefs.current[id]?.focus();
      paymentAmountRefs.current[id]?.select();
    });
  }, [payments, focusedPayRowId, liveFxRate, totals.grandTotal]);

  const handleCartCellKeyDown = (
    e: React.KeyboardEvent<HTMLElement>,
    rowIdx: number,
    colIdx: number,
    line: CartLine
  ) => {
    const tag = (e.target as HTMLElement).tagName;
    const isSelect = tag === 'SELECT';
    const isInput = tag === 'INPUT';

    if (e.altKey && e.key.toLowerCase() === 's') {
      e.preventDefault();
      void handleOpenSubstitutes(line.posItem.item, line.lineId);
      return;
    }

    if ((e.key === 'ArrowUp' || e.key === 'ArrowDown') && (!isSelect || e.altKey)) {
      e.preventDefault();
      const delta = e.key === 'ArrowDown' ? 1 : -1;
      focusCartCell(rowIdx + delta, colIdx);
      return;
    }

    if (e.key === 'ArrowRight') {
      if (!isInput) {
        e.preventDefault();
        focusCartCell(rowIdx, colIdx + 1);
      } else {
        const inp = e.target as HTMLInputElement;
        if (inp.selectionEnd == null || inp.selectionEnd >= inp.value.length) {
          e.preventDefault();
          focusCartCell(rowIdx, colIdx + 1);
        }
      }
      return;
    }

    if (e.key === 'ArrowLeft') {
      if (!isInput) {
        e.preventDefault();
        focusCartCell(rowIdx, colIdx - 1);
      } else {
        const inp = e.target as HTMLInputElement;
        if (inp.selectionStart == null || inp.selectionStart <= 0) {
          e.preventDefault();
          focusCartCell(rowIdx, colIdx - 1);
        }
      }
      return;
    }

    if (e.key === ' ' && (colIdx === 1 || e.ctrlKey || e.shiftKey)) {
      if (line.posItem.item.unitsPerPack > 1) {
        e.preventDefault();
        setCart((prev) =>
          prev.map((c) =>
            c.lineId === line.lineId
              ? { ...c, sellUnitMode: c.sellUnitMode === 'PACK' ? 'BASE_UNIT' : 'PACK' }
              : c
          )
        );
      }
      return;
    }

    if (e.key === '+' || e.key === '=') {
      e.preventDefault();
      setCart((prev) =>
        prev.map((c) => (c.lineId === line.lineId ? { ...c, quantity: c.quantity + 1 } : c))
      );
      return;
    }

    if (e.key === '-' && !e.ctrlKey && !e.metaKey) {
      e.preventDefault();
      setCart((prev) =>
        prev.map((c) =>
          c.lineId === line.lineId ? { ...c, quantity: Math.max(1, c.quantity - 1) } : c
        )
      );
      return;
    }

    if (e.key === 'Delete' || (e.key === 'Backspace' && (!isInput || e.shiftKey))) {
      e.preventDefault();
      const remainingCount = cart.length - 1;
      setCart((prev) => prev.filter((c) => c.lineId !== line.lineId));
      if (remainingCount <= 0) {
        setActiveCartRowIdx(null);
        requestAnimationFrame(() => searchInputRef.current?.focus());
      } else {
        setTimeout(() => focusCartCell(Math.min(rowIdx, remainingCount - 1), 2), 10);
      }
    }
  };

  // Overlay modal keyboard navigation (Held Drawer & Substitutes Modal)
  useEffect(() => {
    if (!showHeldDrawer && !subModalSource) return;
    const onOverlayKey = (e: KeyboardEvent) => {
      if (showHeldDrawer) {
        if (e.key === 'ArrowDown') {
          e.preventDefault();
          setHeldSelectedIdx((p) => Math.min(p + 1, Math.max(0, heldBills.length - 1)));
        } else if (e.key === 'ArrowUp') {
          e.preventDefault();
          setHeldSelectedIdx((p) => Math.max(0, p - 1));
        } else if (e.key === 'Enter' && heldBills[heldSelectedIdx]) {
          e.preventDefault();
          void handleResumeHeldBill(heldBills[heldSelectedIdx].id);
        } else if (e.key === 'Delete' && heldBills[heldSelectedIdx]) {
          e.preventDefault();
          void handleDiscardHeld(heldBills[heldSelectedIdx].id);
        }
      } else if (subModalSource && !loadingSubs && substitutes.length > 0) {
        if (e.key === 'ArrowDown') {
          e.preventDefault();
          setSubSelectedIdx((p) => Math.min(p + 1, substitutes.length - 1));
        } else if (e.key === 'ArrowUp') {
          e.preventDefault();
          setSubSelectedIdx((p) => Math.max(0, p - 1));
        } else if (e.key === 'Enter' && substitutes[subSelectedIdx]) {
          e.preventDefault();
          const alt = substitutes[subSelectedIdx];
          if (subModalSource.replaceLineId) {
            setCart((prev) =>
              prev.map((c) =>
                c.lineId === subModalSource.replaceLineId
                  ? { ...c, posItem: alt, requestedBatchId: null }
                  : c
              )
            );
          } else {
            addItemToCart(alt);
          }
          setSubModalSource(null);
        }
      }
    };
    window.addEventListener('keydown', onOverlayKey);
    return () => window.removeEventListener('keydown', onOverlayKey);
  });

  const hasOpenOverlay = Boolean(
    showCheatSheet ||
      showControlledModal ||
      showQuickCustomerModal ||
      subModalSource ||
      showHeldDrawer ||
      previewBill
  );

  usePosKeyboardEngine({
    enabled: true,
    hasOpenOverlay,
    onFocusSearch: () => {
      setSearchDropdownOpen(true);
      searchInputRef.current?.focus();
      searchInputRef.current?.select();
    },
    onFocusCart: () => {
      if (cart.length > 0) {
        focusCartCell(activeCartRowIdx ?? cart.length - 1, 2);
      } else {
        searchInputRef.current?.focus();
      }
    },
    onFocusCustomer: () => {
      customerSelectRef.current?.focus();
    },
    onOpenQuickRegisterCustomer: () => {
      setShowQuickCustomerModal(true);
    },
    onHoldBill: () => {
      void handleHoldBill();
    },
    onToggleHeldDrawer: () => {
      setHeldSelectedIdx(0);
      setShowHeldDrawer((prev) => !prev);
    },
    onFocusBillDiscount: () => {
      billDiscountRef.current?.focus();
      billDiscountRef.current?.select();
    },
    onToggleCurrency: () => {
      togglePaymentRowCurrency();
    },
    onFocusPayment: () => {
      const targetId = payments[0]?.id ?? 'pay-1';
      setFocusedPayRowId(targetId);
      paymentAmountRefs.current[targetId]?.focus();
      paymentAmountRefs.current[targetId]?.select();
    },
    onAddPaymentSplit: () => {
      addPaymentSplitRow();
    },
    onExactPayment: () => {
      applyExactPayment();
    },
    onFinalizeBill: () => {
      void handleFinalizeBill();
    },
    onOpenSubstitutesForActive: () => {
      if (activeCartRowIdx != null && cart[activeCartRowIdx]) {
        const line = cart[activeCartRowIdx];
        void handleOpenSubstitutes(line.posItem.item, line.lineId);
      } else if (filteredSearchResults[highlightedIdx]) {
        void handleOpenSubstitutes(filteredSearchResults[highlightedIdx].item);
      }
    },
    onToggleHelpModal: () => {
      setShowCheatSheet((v) => !v);
    },
    onEscapeHierarchy: () => {
      if (showCheatSheet) {
        setShowCheatSheet(false);
      } else if (showControlledModal) {
        setShowControlledModal(false);
      } else if (showQuickCustomerModal) {
        setShowQuickCustomerModal(false);
      } else if (subModalSource) {
        setSubModalSource(null);
      } else if (showHeldDrawer) {
        setShowHeldDrawer(false);
      } else if (previewBill) {
        setPreviewBill(null);
        requestAnimationFrame(() => searchInputRef.current?.focus());
      } else {
        setSearchDropdownOpen(false);
        searchInputRef.current?.focus();
      }
    },
  });

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4">
      {feedback && (
        <div
          className={`mb-3 px-3 py-2 rounded border text-xs font-medium flex items-center justify-between ${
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

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-3.5 items-start">
        {/* LEFT COLUMN (8 cols): Search + Active POS Cart */}
        <div className="lg:col-span-8 space-y-3">
          {/* Instant Autofocus Search Bar */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg p-3 relative">
            <div className="flex flex-wrap items-center gap-2">
              <div className="relative flex-1 min-w-[220px]">
                <Search className="w-4 h-4 text-[#64748B] absolute left-3 top-2.5" />
                <input
                  ref={searchInputRef}
                  type="text"
                  value={searchQuery}
                  onFocus={() => setSearchDropdownOpen(true)}
                  onChange={(e) => {
                    setSearchQuery(e.target.value);
                    setSearchDropdownOpen(true);
                  }}
                  onKeyDown={handleSearchKeyDown}
                  placeholder="Scan barcode or search Brand Name, Generic Salt, SKU... (/, Cmd+F, or F2)"
                  className="w-full pl-9 pr-9 py-2 text-sm bg-[#F8FAFC] border border-[#CBD5E1] rounded-md focus:bg-white focus:outline-none focus:border-[#0F766E]"
                />
                {searchQuery && (
                  <button
                    type="button"
                    onClick={() => {
                      setSearchQuery('');
                      searchInputRef.current?.focus();
                    }}
                    className="absolute right-2.5 top-2.5 text-[#94A3B8] hover:text-[#0F172A] cursor-pointer"
                  >
                    <X className="w-4 h-4" />
                  </button>
                )}
              </div>

              <button
                type="button"
                onClick={() => {
                  setHeldSelectedIdx(0);
                  setShowHeldDrawer(true);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#0F172A] cursor-pointer"
              >
                <PauseCircle className="w-4 h-4 text-[#B45309]" />
                <span>Held Queue</span>
                <kbd className="font-mono-num text-[10px] px-1 rounded border border-[#CBD5E1] bg-[#F8FAFC] text-[#475569]">F9</kbd>
                <span className="font-mono-num px-1.5 py-0.5 rounded bg-[#FEF3C7] text-[#B45309] text-[11px] font-semibold">
                  {heldBills.length}
                </span>
              </button>

              <button
                type="button"
                onClick={() => setShowCheatSheet(true)}
                title="View zero-mouse keyboard shortcuts (F1)"
                className="inline-flex items-center gap-1 px-2.5 py-2 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] text-xs font-medium text-[#0F766E] cursor-pointer"
              >
                <Keyboard className="w-4 h-4" />
                <span className="hidden sm:inline">Shortcuts</span>
                <kbd className="font-mono-num text-[10px] px-1 rounded border border-[#99F6E4] bg-[#F0FDFA]">F1</kbd>
              </button>

              <button
                type="button"
                onClick={() => void loadPosData()}
                title="Refresh stock & prices"
                className="p-2 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
              >
                <RefreshCw className={`w-4 h-4 ${loadingCatalog ? 'animate-spin' : ''}`} />
              </button>
            </div>

            {/* Search Dropdown Results */}
            {searchDropdownOpen && (
              <div className="mt-2 border border-[#CBD5E1] rounded-md bg-white max-h-[340px] overflow-y-auto divide-y divide-[#F1F5F9]">
                {filteredSearchResults.length === 0 ? (
                  <div className="px-4 py-6 text-center text-xs text-[#64748B]">
                    No active catalog matches for "{searchQuery}".
                  </div>
                ) : (
                  filteredSearchResults.map((entry, idx) => {
                    const earliest = entry.validBatches[0];
                    const badge = formatScheduleBadge(entry.item.drugSchedule);
                    const outOfStock = entry.totalAvailableBaseUnits <= 0;
                    return (
                      <div
                        key={entry.item.id}
                        ref={(el) => {
                          searchResultRefs.current[idx] = el;
                        }}
                        onClick={() => addItemToCart(entry)}
                        onMouseEnter={() => setHighlightedIdx(idx)}
                        className={`w-full text-left px-3 py-2 flex items-center justify-between gap-3 transition-colors cursor-pointer ${
                          idx === highlightedIdx ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                        } ${outOfStock ? 'opacity-70' : ''}`}
                      >
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="text-sm font-semibold text-[#0F172A]">
                              {entry.item.brandName}
                            </span>
                            <span className="font-mono-num text-[11px] text-[#64748B]">
                              {entry.item.sku}
                            </span>
                            {entry.item.drugSchedule !== 'GENERAL' && (
                              <span
                                className={`text-[10px] font-semibold px-1.5 py-0.5 rounded border ${badge.tone}`}
                              >
                                {badge.label}
                              </span>
                            )}
                            {entry.item.taxRatePercent > 0 && (
                              <span className="text-[10px] font-mono-num px-1.5 py-0.5 rounded border border-[#E2E8F0] bg-[#F8FAFC] text-[#475569]">
                                Tax {entry.item.taxRatePercent}%
                              </span>
                            )}
                            {entry.nearExpiryWarning && (
                              <span className="inline-flex items-center gap-0.5 text-[10px] font-semibold px-1.5 py-0.5 rounded border border-[#FDE68A] bg-[#FFFBEB] text-[#B45309]">
                                <Clock className="w-2.5 h-2.5" />
                                Near Expiry
                              </span>
                            )}
                          </div>
                          <div className="text-xs text-[#475569] truncate">
                            {entry.item.genericSalt} · {entry.item.manufacturer} · {entry.item.unitsPerPack}{' '}
                            {formatUnitLabel(entry.item.unitType, entry.item.dosageForm, 'BASE_UNIT', entry.item.unitsPerPack)}
                            /{formatUnitLabel(entry.item.unitType, entry.item.dosageForm, 'PACK', 1)}
                          </div>
                        </div>

                        <div className="flex items-center gap-2 shrink-0">
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              void handleOpenSubstitutes(entry.item);
                            }}
                            title="Find generic salt substitutes"
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F0FDFA] hover:border-[#0F766E] text-[11px] font-medium text-[#0F766E] cursor-pointer"
                          >
                            <ArrowLeftRight className="w-3 h-3" />
                            <span>Substitutes</span>
                          </button>
                          <div className="text-right min-w-[92px]">
                            <div className="font-mono-num text-sm font-semibold text-[#0F172A]">
                              {earliest ? formatMoney(earliest.mrpPerPack, currency) : '—'}
                              <span className="text-[10px] font-normal text-[#64748B]">
                                /{formatUnitLabel(entry.item.unitType, entry.item.dosageForm, 'PACK', 1)}
                              </span>
                            </div>
                            <div
                              className={`font-mono-num text-[11px] font-medium ${
                                outOfStock
                                  ? 'text-[#B91C1C]'
                                  : entry.totalAvailableBaseUnits <= entry.item.reorderLevelBaseUnits
                                    ? 'text-[#B45309]'
                                    : 'text-[#047857]'
                              }`}
                            >
                              {outOfStock
                                ? 'Out of Stock'
                                : `${entry.formattedAvailable}${earliest ? ` · Exp ${earliest.expiryDate}` : ''}`}
                            </div>
                          </div>
                        </div>
                      </div>
                    );
                  })
                )}
              </div>
            )}
          </div>

          {/* Active Cart Table */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
            <div className="px-3.5 py-2.5 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div className="flex items-center gap-2">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-[#334155]">
                  Active Dispense Cart ({cart.length})
                </h2>
                {activeHeldBillId && (
                  <span className="text-[11px] font-medium px-2 py-0.5 rounded bg-[#FFFBEB] text-[#B45309] border border-[#FDE68A]">
                    Resumed Held Bill #{activeHeldBillId}
                  </span>
                )}
              </div>
              {cart.length > 0 && (
                <button
                  type="button"
                  onClick={resetCart}
                  className="text-xs text-[#64748B] hover:text-[#B91C1C] font-medium cursor-pointer"
                >
                  Clear Cart
                </button>
              )}
            </div>

            {cart.length === 0 ? (
              <div className="p-10 text-center">
                <div className="text-sm font-medium text-[#475569]">Cart is ready for fast billing</div>
                <p className="text-xs text-[#64748B] mt-1">
                  Focus search above (<kbd className="font-mono-num px-1 border border-[#CBD5E1] rounded">/</kbd>), scan a barcode, or resume a parked bill (<kbd className="font-mono-num px-1 border border-[#CBD5E1] rounded">F9</kbd>).
                </p>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse">
                  <thead>
                    <tr className="border-b border-[#E2E8F0] text-[11px] font-semibold uppercase tracking-wider text-[#64748B] bg-[#F8FAFC]">
                      <th className="py-2 px-3">Medicine</th>
                      <th className="py-2 px-2">Batch (FEFO)</th>
                      <th className="py-2 px-2">Unit Mode</th>
                      <th className="py-2 px-2 text-center">Qty</th>
                      <th className="py-2 px-2 text-center">Course (d)</th>
                      <th className="py-2 px-2 text-right">Disc %</th>
                      <th className="py-2 px-2 text-right">Tax</th>
                      <th className="py-2 px-3 text-right">Line Total</th>
                      <th className="py-2 px-2"></th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#E2E8F0] text-xs">
                    {totals.finalLines.map(({ line, selectedBatch, lineTotal }, rowIdx) => {
                      const item = line.posItem.item;
                      const batches = line.posItem.validBatches;
                      const badge = formatScheduleBadge(item.drugSchedule);
                      const effectiveRate =
                        selectedBatch == null
                          ? 0
                          : line.sellUnitMode === 'PACK'
                            ? selectedBatch.mrpPerPack
                            : selectedBatch.mrpPerPack / item.unitsPerPack;
                      const neededUnits =
                        line.sellUnitMode === 'PACK'
                          ? line.quantity * item.unitsPerPack
                          : line.quantity;
                      const maxAvailable = line.requestedBatchId
                        ? selectedBatch?.baseUnitsAvailable ?? 0
                        : line.posItem.totalAvailableBaseUnits;
                      const overStock = neededUnits > maxAvailable;
                      const isActiveRow = activeCartRowIdx === rowIdx;

                      return (
                        <tr
                          key={line.lineId}
                          onClick={() => setActiveCartRowIdx(rowIdx)}
                          className={
                            isActiveRow
                              ? 'bg-[#F0FDFA]/80 ring-1 ring-inset ring-[#0F766E]/40'
                              : 'hover:bg-[#F8FAFC]'
                          }
                        >
                          <td className="py-2.5 px-3 min-w-[180px]">
                            <div className="flex items-center gap-1.5">
                              <span className="font-semibold text-[#0F172A]">{item.brandName}</span>
                              {item.drugSchedule !== 'GENERAL' && (
                                <span className={`text-[9px] font-bold px-1 py-0.5 rounded border ${badge.tone}`}>
                                  {badge.label}
                                </span>
                              )}
                            </div>
                            <div className="text-[11px] text-[#64748B] truncate max-w-[230px] flex items-center gap-1.5">
                              <span className="truncate">{item.genericSalt}</span>
                              <button
                                type="button"
                                onClick={() => void handleOpenSubstitutes(item, line.lineId)}
                                className="text-[10px] font-medium text-[#0F766E] hover:underline shrink-0 cursor-pointer"
                              >
                                Substitutes
                              </button>
                            </div>
                            <div className="font-mono-num text-[10px] text-[#475569] mt-0.5">
                              Rate: {formatMoney(effectiveRate, currency)} /{' '}
                              {formatUnitLabel(item.unitType, item.dosageForm, line.sellUnitMode, 1)}
                            </div>
                            {selectedBatch && selectedBatch.daysToExpiry <= 45 && (
                              <div
                                className={`mt-1 inline-flex items-center gap-1 px-1.5 py-0.5 rounded border text-[10px] font-semibold ${
                                  line.courseDays !== '' && Number(line.courseDays) > selectedBatch.daysToExpiry
                                    ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                                    : 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                                }`}
                              >
                                <AlertTriangle className="w-3 h-3 shrink-0" />
                                <span>
                                  {line.courseDays !== '' && Number(line.courseDays) > selectedBatch.daysToExpiry
                                    ? `Course (${line.courseDays}d) exceeds batch expiry (${selectedBatch.daysToExpiry}d)!`
                                    : `Exp in ${selectedBatch.daysToExpiry}d — Verify course fits before expiry`}
                                </span>
                              </div>
                            )}
                            {overStock && (
                              <div className="mt-1 inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-[#FFFBEB] border border-[#FDE68A] text-[#B45309] text-[10px] font-semibold">
                                <AlertTriangle className="w-3 h-3 shrink-0" />
                                <span>
                                  {maxAvailable === 0
                                    ? 'Stock updated on another counter: Out of stock (0 left)'
                                    : `Stock updated: only ${maxAvailable} ${maxAvailable === 1 ? 'unit' : 'units'} remaining`}
                                </span>
                              </div>
                            )}
                          </td>

                          <td className="py-2.5 px-2 min-w-[185px]">
                            <select
                              ref={(el) => {
                                if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                cartCellRefs.current[line.lineId][0] = el;
                              }}
                              onFocus={() => setActiveCartRowIdx(rowIdx)}
                              onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 0, line)}
                              value={line.requestedBatchId ?? ''}
                              onChange={(e) => {
                                const val = e.target.value ? Number(e.target.value) : null;
                                setCart((prev) =>
                                  prev.map((c) =>
                                    c.lineId === line.lineId ? { ...c, requestedBatchId: val } : c
                                  )
                                );
                              }}
                              className="w-full px-2 py-1 text-[11px] font-mono-num border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                            >
                              <option value="">
                                Auto FEFO ({batches[0]?.batchNumber} · {batches[0]?.expiryDate})
                              </option>
                              {batches.map((b) => (
                                <option key={b.id} value={b.id}>
                                  {b.batchNumber} · Exp {b.expiryDate} ({b.formattedRemaining}) · {formatMoney(b.mrpPerPack, currency)}
                                </option>
                              ))}
                            </select>
                            {selectedBatch?.expiryStatus === 'NEAR_EXPIRY' && (
                              <div className="text-[10px] text-[#B45309] font-medium mt-0.5">
                                Near expiry ({selectedBatch.daysToExpiry}d left)
                              </div>
                            )}
                          </td>

                          <td className="py-2.5 px-2 whitespace-nowrap">
                            {item.unitsPerPack > 1 ? (
                              <div
                                tabIndex={0}
                                ref={(el) => {
                                  if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                  cartCellRefs.current[line.lineId][1] = el;
                                }}
                                onFocus={() => setActiveCartRowIdx(rowIdx)}
                                onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 1, line)}
                                title="Press Space to toggle Strip vs Pack"
                                className="inline-flex rounded border border-[#CBD5E1] bg-white overflow-hidden focus:outline-none focus:ring-2 focus:ring-[#0F766E]"
                              >
                                <button
                                  type="button"
                                  tabIndex={-1}
                                  onClick={() =>
                                    setCart((prev) =>
                                      prev.map((c) =>
                                        c.lineId === line.lineId ? { ...c, sellUnitMode: 'PACK' } : c
                                      )
                                    )
                                  }
                                  className={`px-2 py-1 text-[11px] font-medium cursor-pointer ${
                                    line.sellUnitMode === 'PACK'
                                      ? 'bg-[#0F766E] text-white'
                                      : 'text-[#475569] hover:bg-[#F8FAFC]'
                                  }`}
                                >
                                  {formatUnitLabel(item.unitType, item.dosageForm, 'PACK', 1)}
                                </button>
                                <button
                                  type="button"
                                  tabIndex={-1}
                                  onClick={() =>
                                    setCart((prev) =>
                                      prev.map((c) =>
                                        c.lineId === line.lineId ? { ...c, sellUnitMode: 'BASE_UNIT' } : c
                                      )
                                    )
                                  }
                                  className={`px-2 py-1 text-[11px] font-medium cursor-pointer ${
                                    line.sellUnitMode === 'BASE_UNIT'
                                      ? 'bg-[#0F766E] text-white'
                                      : 'text-[#475569] hover:bg-[#F8FAFC]'
                                  }`}
                                >
                                  {formatUnitLabel(item.unitType, item.dosageForm, 'BASE_UNIT', 1)}
                                </button>
                              </div>
                            ) : (
                              <span
                                tabIndex={0}
                                ref={(el) => {
                                  if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                  cartCellRefs.current[line.lineId][1] = el;
                                }}
                                onFocus={() => setActiveCartRowIdx(rowIdx)}
                                onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 1, line)}
                                className="text-[11px] text-[#475569] font-medium focus:outline-none focus:ring-1 focus:ring-[#0F766E] rounded px-1"
                              >
                                {formatUnitLabel(item.unitType, item.dosageForm, 'PACK', 1)}
                              </span>
                            )}
                          </td>

                          <td className="py-2.5 px-2">
                            <div className="inline-flex items-center border border-[#CBD5E1] rounded bg-white">
                              <button
                                type="button"
                                tabIndex={-1}
                                onClick={() =>
                                  setCart((prev) =>
                                    prev.map((c) =>
                                      c.lineId === line.lineId
                                        ? { ...c, quantity: Math.max(1, c.quantity - 1) }
                                        : c
                                    )
                                  )
                                }
                                className="px-2 py-1 text-[#475569] hover:bg-[#F8FAFC] cursor-pointer"
                              >
                                -
                              </button>
                              <input
                                ref={(el) => {
                                  if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                  cartCellRefs.current[line.lineId][2] = el;
                                }}
                                onFocus={() => setActiveCartRowIdx(rowIdx)}
                                onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 2, line)}
                                type="number"
                                min={1}
                                value={line.quantity}
                                onChange={(e) => {
                                  const qty = Math.max(1, Number.parseInt(e.target.value, 10) || 1);
                                  setCart((prev) =>
                                    prev.map((c) =>
                                      c.lineId === line.lineId ? { ...c, quantity: qty } : c
                                    )
                                  );
                                }}
                                className="w-12 text-center font-mono-num text-xs py-1 focus:outline-none focus:bg-[#F0FDFA]"
                              />
                              <button
                                type="button"
                                tabIndex={-1}
                                onClick={() =>
                                  setCart((prev) =>
                                    prev.map((c) =>
                                      c.lineId === line.lineId ? { ...c, quantity: c.quantity + 1 } : c
                                    )
                                  )
                                }
                                className="px-2 py-1 text-[#475569] hover:bg-[#F8FAFC] cursor-pointer"
                              >
                                +
                              </button>
                            </div>
                          </td>

                          <td className="py-2.5 px-2 text-center">
                            <input
                              ref={(el) => {
                                if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                cartCellRefs.current[line.lineId][3] = el;
                              }}
                              onFocus={() => setActiveCartRowIdx(rowIdx)}
                              onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 3, line)}
                              type="number"
                              min={1}
                              max={365}
                              placeholder="—"
                              title="Optional chronic course duration in days for 3-day early refill alerts"
                              value={line.courseDays}
                              onChange={(e) => {
                                const raw = e.target.value;
                                const parsed = raw.trim()
                                  ? Math.min(365, Math.max(1, Number.parseInt(raw, 10) || 1))
                                  : '';
                                setCart((prev) =>
                                  prev.map((c) =>
                                    c.lineId === line.lineId ? { ...c, courseDays: parsed } : c
                                  )
                                );
                              }}
                              className="w-12 text-center font-mono-num text-xs px-1 py-1 border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                            />
                          </td>

                          <td className="py-2.5 px-2 text-right">
                            <input
                              ref={(el) => {
                                if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                cartCellRefs.current[line.lineId][4] = el;
                              }}
                              onFocus={() => setActiveCartRowIdx(rowIdx)}
                              onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 4, line)}
                              type="number"
                              min={0}
                              max={100}
                              step="0.5"
                              value={line.discountPercent}
                              onChange={(e) => {
                                const val = Math.min(100, Math.max(0, Number.parseFloat(e.target.value) || 0));
                                setCart((prev) =>
                                  prev.map((c) =>
                                    c.lineId === line.lineId ? { ...c, discountPercent: val } : c
                                  )
                                );
                              }}
                              className="w-14 text-right font-mono-num text-xs px-1.5 py-1 border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                            />
                          </td>

                          <td className="py-2.5 px-2 text-right font-mono-num text-[#475569]">
                            {item.taxRatePercent > 0 ? `${item.taxRatePercent}%` : '0%'}
                          </td>

                          <td className="py-2.5 px-3 text-right font-mono-num font-semibold text-[#0F172A]">
                            {formatMoney(lineTotal, currency)}
                          </td>

                          <td className="py-2.5 px-2 text-right">
                            <button
                              ref={(el) => {
                                if (!cartCellRefs.current[line.lineId]) cartCellRefs.current[line.lineId] = [];
                                cartCellRefs.current[line.lineId][5] = el;
                              }}
                              onFocus={() => setActiveCartRowIdx(rowIdx)}
                              onKeyDown={(e) => handleCartCellKeyDown(e, rowIdx, 5, line)}
                              type="button"
                              onClick={() =>
                                setCart((prev) => prev.filter((c) => c.lineId !== line.lineId))
                              }
                              title="Remove item (Del)"
                              className="p-1 text-[#94A3B8] hover:text-[#B91C1C] focus:outline-none focus:ring-1 focus:ring-[#B91C1C] rounded cursor-pointer"
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                            </button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>

        {/* RIGHT COLUMN (4 cols): Customer, Compliance, Totals & Split Payment */}
        <div className="lg:col-span-4 space-y-3">
          {/* Controlled Drug Banner */}
          {hasControlledItems && (
            <div
              className={`p-3 rounded-lg border text-xs flex items-start justify-between gap-2 ${
                controlledDetails
                  ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                  : 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
              }`}
            >
              <div className="flex items-start gap-2">
                {controlledDetails ? (
                  <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
                ) : (
                  <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
                )}
                <div>
                  <div className="font-semibold">
                    {controlledDetails
                      ? 'Controlled Register Verified'
                      : 'Controlled Drug Register Required'}
                  </div>
                  <div className="text-[11px] opacity-90">
                    {controlledDetails
                      ? `${controlledDetails.patientName} · Rx ${controlledDetails.prescriberName} (${controlledDetails.prescriberRegNo})`
                      : 'Patient & prescriber identification required before billing.'}
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowControlledModal(true)}
                className="px-2 py-1 rounded border border-current text-[11px] font-medium shrink-0 cursor-pointer"
              >
                {controlledDetails ? 'Edit' : 'Enter'}
              </button>
            </div>
          )}

          {/* Customer & Discount Card */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg p-3.5 space-y-2.5">
            <div className="flex items-center justify-between gap-2">
              <div className="text-xs font-semibold uppercase tracking-wider text-[#334155] inline-flex items-center gap-1.5">
                <Users className="w-3.5 h-3.5 text-[#0F766E]" />
                <span>Customer &amp; Khata</span>
                <kbd className="font-mono-num text-[9px] px-1 rounded border border-[#CBD5E1] bg-[#F8FAFC]">F3</kbd>
              </div>
              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => setShowQuickCustomerModal(true)}
                  className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[10px] font-semibold text-[#0F766E] cursor-pointer"
                  title="Quick Register Customer (Alt+N)"
                >
                  <UserPlus className="w-3 h-3" />
                  <span>New (Alt+N)</span>
                </button>
                {selectedCustomer && (
                  <button
                    type="button"
                    onClick={() => void handleRefillCustomerRx(selectedCustomer.id)}
                    className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#F0FDFA] border border-[#99F6E4] text-[11px] font-semibold text-[#0F766E] hover:bg-[#CCFBF1] cursor-pointer"
                  >
                    <RefreshCw className="w-3 h-3" />
                    <span>Refill Last Rx</span>
                  </button>
                )}
              </div>
            </div>

            {customers.length > 0 && (
              <div>
                <select
                  ref={customerSelectRef}
                  aria-label="Select Registered Customer"
                  value={selectedCustomerId ?? ''}
                  onChange={(e) => {
                    const id = e.target.value ? Number(e.target.value) : null;
                    setSelectedCustomerId(id);
                    const cust = customers.find((c) => c.id === id);
                    if (cust) {
                      setCustomerName(cust.name);
                      setCustomerPhone(
                        cust.phone ? `${cust.phoneCountryCode ?? '+977'} ${cust.phone}` : ''
                      );
                    } else {
                      setCustomerName('Walk-in Customer');
                      setCustomerPhone('');
                      setPayments((prev) =>
                        prev.map((p) =>
                          p.paymentMode === 'CREDIT_ACCOUNT' ? { ...p, paymentMode: 'CASH' } : p
                        )
                      );
                    }
                  }}
                  className="w-full px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-[#F8FAFC] focus:outline-none focus:border-[#0F766E]"
                >
                  <option value="">Walk-in Customer (New / Anonymous)</option>
                  {customers.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name}{' '}
                      {c.phone ? `(${c.phoneCountryCode ?? '+977'} ${c.phone})` : ''} · Used{' '}
                      {formatMoney(c.creditBalance, currency)} / Avail{' '}
                      {formatMoney(Math.max(0, c.creditLimit - c.creditBalance), currency)}
                    </option>
                  ))}
                </select>
                {selectedCustomer && (() => {
                  const used = Math.max(0, selectedCustomer.creditBalance);
                  const limit = Math.max(0, selectedCustomer.creditLimit);
                  const available = Math.max(0, round2(limit - used));
                  const pct = limit > 0 ? Math.min(100, Math.round((used / limit) * 100)) : 0;
                  const barTone =
                    pct >= 80 ? 'bg-[#B91C1C]' : pct >= 50 ? 'bg-[#D97706]' : 'bg-[#0F766E]';
                  return (
                    <div className="mt-2 p-2 rounded border border-[#E2E8F0] bg-[#F8FAFC] space-y-1.5 text-[10px]">
                      <div className="grid grid-cols-3 gap-1.5 font-mono-num">
                        <div>
                          <div className="text-[#64748B] font-sans uppercase text-[9px]">Credit Used</div>
                          <div className={`font-bold ${used > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'}`}>
                            {formatMoney(used, currency)}
                          </div>
                        </div>
                        <div>
                          <div className="text-[#64748B] font-sans uppercase text-[9px]">Credit Limit</div>
                          <div className="font-semibold text-[#0F172A]">{formatMoney(limit, currency)}</div>
                        </div>
                        <div className="text-right">
                          <div className="text-[#64748B] font-sans uppercase text-[9px]">Available</div>
                          <div className="font-bold text-[#0F766E]">{formatMoney(available, currency)}</div>
                        </div>
                      </div>
                      <div className="h-1.5 rounded-full bg-[#E2E8F0] overflow-hidden">
                        <div className={`h-full transition-all ${barTone}`} style={{ width: `${pct}%` }} />
                      </div>
                      {selectedCustomer.chronicNotes && (
                        <div className="text-[#0F766E] truncate" title={selectedCustomer.chronicNotes}>
                          Clinical: {selectedCustomer.chronicNotes}
                        </div>
                      )}
                    </div>
                  );
                })()}
              </div>
            )}

            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="block text-[11px] text-[#64748B] mb-0.5">Customer / Patient</label>
                <input
                  type="text"
                  value={customerName}
                  onChange={(e) => setCustomerName(e.target.value)}
                  className="w-full px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block text-[11px] text-[#64748B] mb-0.5">Phone</label>
                <input
                  type="text"
                  value={customerPhone}
                  onChange={(e) => setCustomerPhone(e.target.value)}
                  placeholder="Optional"
                  className="w-full px-2.5 py-1.5 text-xs font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="block text-[11px] text-[#64748B] mb-0.5">
                  Bill Discount % <kbd className="font-mono-num text-[9px] px-1 rounded border border-[#CBD5E1] bg-[#F8FAFC]">F6</kbd>
                </label>
                <input
                  ref={billDiscountRef}
                  type="number"
                  min={0}
                  max={100}
                  step="0.5"
                  value={billDiscountPercent}
                  onChange={(e) =>
                    setBillDiscountPercent(Math.min(100, Math.max(0, Number.parseFloat(e.target.value) || 0)))
                  }
                  className="w-full px-2.5 py-1.5 text-xs font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block text-[11px] text-[#64748B] mb-0.5">Hold Label / Note</label>
                <input
                  type="text"
                  value={holdLabel}
                  onChange={(e) => setHoldLabel(e.target.value)}
                  placeholder="e.g. Waiting for Rx"
                  className="w-full px-2.5 py-1.5 text-xs border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                />
              </div>
            </div>
          </div>

          {/* Totals & Split Payments */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg p-3.5 space-y-3">
            <div className="space-y-1.5 text-xs font-mono-num">
              <div className="flex justify-between text-[#475569]">
                <span>Gross Subtotal</span>
                <span>{formatMoney(totals.subtotal, currency)}</span>
              </div>
              <div className="flex justify-between text-[#475569]">
                <span>Line + Bill Discounts</span>
                <span>-{formatMoney(totals.lineDiscTotal + totals.billDiscAmount, currency)}</span>
              </div>
              <div className="flex justify-between text-[#475569]">
                <span>Taxable Value</span>
                <span>{formatMoney(totals.taxableTotal, currency)}</span>
              </div>
              <div className="flex justify-between text-[#475569]">
                <span>Tax Total (0% / 13%)</span>
                <span>{formatMoney(totals.taxTotal, currency)}</span>
              </div>
              <div className="pt-2 border-t border-[#E2E8F0] flex justify-between items-baseline">
                <span className="font-sans text-xs font-semibold uppercase tracking-wider text-[#0F172A]">
                  Grand Total
                </span>
                <span className="text-2xl font-bold text-[#0F766E]">
                  {formatMoney(totals.grandTotal, currency)}
                </span>
              </div>
            </div>

            {/* Split Payment & Cross-Border INR Tender Builder */}
            <div className="pt-3 border-t border-[#E2E8F0] space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-1.5">
                <span className="inline-flex items-center gap-1 text-xs font-semibold text-[#334155]">
                  <CreditCard className="w-3.5 h-3.5 text-[#0F766E]" />
                  <span>Payment</span>
                  <kbd className="font-mono-num text-[9px] px-1 rounded border border-[#CBD5E1] bg-[#F8FAFC]">F8</kbd>
                </span>
                <div className="flex items-center gap-2">
                  {secondaryEnabled && (
                    <button
                      type="button"
                      onClick={() => togglePaymentRowCurrency()}
                      title="Toggle NPR <-> INR Tender (F7)"
                      className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded border text-[10px] font-semibold cursor-pointer ${
                        payments.some((p) => p.tenderCurrency === 'INR')
                          ? 'bg-[#EFF6FF] border-[#93C5FD] text-[#1D4ED8]'
                          : 'bg-[#F8FAFC] border-[#CBD5E1] text-[#334155]'
                      }`}
                    >
                      <span>{payments.some((p) => p.tenderCurrency === 'INR') ? 'INR' : 'NPR'}</span>
                      <kbd className="font-mono-num text-[9px] opacity-80">F7</kbd>
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={applyExactPayment}
                    title="Exact Grand Total (Alt+E)"
                    className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                  >
                    Exact (Alt+E)
                  </button>
                  <button
                    type="button"
                    onClick={addPaymentSplitRow}
                    title="Add Payment Split (Alt++)"
                    className="inline-flex items-center gap-0.5 text-[11px] font-medium text-[#334155] hover:text-[#0F172A] cursor-pointer"
                  >
                    <Plus className="w-3 h-3" />
                    Split
                  </button>
                </div>
              </div>

              {payments.map((pay, payIdx) => {
                const isInr = pay.tenderCurrency === 'INR';
                const rowRate = Math.max(0.01, Number.parseFloat(pay.exchangeRateApplied) || liveFxRate);
                const enteredNum = Math.max(0, Number.parseFloat(pay.amount) || 0);
                const equivNpr = isInr ? round2(enteredNum * rowRate) : enteredNum;
                return (
                  <div key={pay.id} className="space-y-1">
                    <div className="grid grid-cols-12 gap-1.5 items-center">
                      <select
                        value={pay.paymentMode}
                        onFocus={() => setFocusedPayRowId(pay.id)}
                        onChange={(e) => {
                          const mode = e.target.value as PaymentMode;
                          setPayments((prev) =>
                            prev.map((p) => (p.id === pay.id ? { ...p, paymentMode: mode } : p))
                          );
                        }}
                        className="col-span-4 px-1.5 py-1.5 text-xs border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                      >
                        <option value="CASH">Cash</option>
                        <option value="QR_DIGITAL">QR</option>
                        <option value="CARD">Card</option>
                        <option value="CREDIT_ACCOUNT" disabled={selectedCustomerId === null}>
                          {selectedCustomerId === null ? 'Credit (Select Cust)' : 'Khata Credit'}
                        </option>
                      </select>

                      {secondaryEnabled && pay.paymentMode !== 'CREDIT_ACCOUNT' && (
                        <button
                          type="button"
                          onClick={() => togglePaymentRowCurrency(pay.id)}
                          title="Switch tender currency NPR <-> INR"
                          className={`col-span-2 py-1.5 rounded border text-[11px] font-mono-num font-bold cursor-pointer ${
                            isInr
                              ? 'bg-[#EFF6FF] border-[#60A5FA] text-[#1D4ED8]'
                              : 'bg-[#F8FAFC] border-[#CBD5E1] text-[#334155]'
                          }`}
                        >
                          {pay.tenderCurrency}
                        </button>
                      )}

                      <input
                        ref={(el) => {
                          paymentAmountRefs.current[pay.id] = el;
                        }}
                        onFocus={() => setFocusedPayRowId(pay.id)}
                        type="number"
                        min={0}
                        step="0.01"
                        value={pay.amount}
                        onChange={(e) => {
                          const val = e.target.value;
                          setIsPaymentManuallyEdited(true);
                          setPayments((prev) =>
                            prev.map((p) => (p.id === pay.id ? { ...p, amount: val } : p))
                          );
                        }}
                        placeholder={isInr ? 'INR 0.00' : '0.00'}
                        className={`${
                          secondaryEnabled && pay.paymentMode !== 'CREDIT_ACCOUNT' ? 'col-span-3' : 'col-span-5'
                        } px-2 py-1.5 text-xs font-mono-num text-right border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]`}
                      />
                      <input
                        type="text"
                        value={pay.referenceNo}
                        onFocus={() => setFocusedPayRowId(pay.id)}
                        onChange={(e) => {
                          const ref = e.target.value;
                          setPayments((prev) =>
                            prev.map((p) => (p.id === pay.id ? { ...p, referenceNo: ref } : p))
                          );
                        }}
                        placeholder="Ref #"
                        className="col-span-2 px-1.5 py-1.5 text-xs font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                      />
                      <button
                        type="button"
                        disabled={payments.length <= 1}
                        onClick={() => setPayments((prev) => prev.filter((p) => p.id !== pay.id))}
                        className="col-span-1 flex justify-center text-[#94A3B8] hover:text-[#B91C1C] disabled:opacity-30 cursor-pointer"
                        title={payIdx > 0 ? 'Remove split' : ''}
                      >
                        <X className="w-3.5 h-3.5" />
                      </button>
                    </div>

                    {isInr && pay.paymentMode !== 'CREDIT_ACCOUNT' && (
                      <div className="px-2 py-1.5 rounded bg-[#EFF6FF] border border-[#BFDBFE] text-[10px] font-mono-num flex flex-wrap items-center justify-between gap-1.5 text-[#1E3A8A]">
                        <div className="flex items-center gap-1">
                          <span>1 INR =</span>
                          <input
                            type="number"
                            min={0.01}
                            step="0.0001"
                            disabled={!allowCashierFxOverride}
                            value={pay.exchangeRateApplied}
                            onChange={(e) => {
                              const rateVal = e.target.value;
                              setPayments((prev) =>
                                prev.map((p) =>
                                  p.id === pay.id ? { ...p, exchangeRateApplied: rateVal } : p
                                )
                              );
                            }}
                            className="w-16 px-1 py-0.5 rounded border border-[#93C5FD] bg-white text-center font-bold disabled:bg-[#E2E8F0]"
                          />
                          <span>NPR</span>
                        </div>
                        <span>
                          Req INR {(totals.grandTotal / rowRate).toFixed(2)} · Eq{' '}
                          <strong>NPR {equivNpr.toFixed(2)}</strong>
                        </span>
                      </div>
                    )}
                  </div>
                );
              })}

              <div className="space-y-1 pt-1 border-t border-[#F1F5F9]">
                <div className="flex justify-between items-center text-xs font-mono-num">
                  <span className="text-[#475569]">
                    {totals.balanceDue > 0
                      ? selectedCustomerId !== null
                        ? 'Balance Due (Debits Khata)'
                        : 'Balance Due'
                      : 'Change Due'}
                  </span>
                  <span
                    className={`font-semibold ${
                      totals.balanceDue > 0 ? 'text-[#B91C1C]' : 'text-[#047857]'
                    }`}
                  >
                    {totals.balanceDue > 0
                      ? formatMoney(totals.balanceDue, currency)
                      : changeCurrency === 'INR'
                        ? `INR ${round2(totals.changeAmount / liveFxRate).toFixed(2)} (eq. ${formatMoney(totals.changeAmount, currency)})`
                        : formatMoney(totals.changeAmount, currency)}
                  </span>
                </div>

                {secondaryEnabled && totals.changeAmount > 0 && (
                  <div className="flex items-center justify-between text-[10px] text-[#475569]">
                    <span>Return Change In Currency:</span>
                    <div className="inline-flex rounded border border-[#CBD5E1] overflow-hidden font-mono-num font-semibold">
                      <button
                        type="button"
                        onClick={() => setChangeCurrency('NPR')}
                        className={`px-2 py-0.5 cursor-pointer ${
                          changeCurrency === 'NPR'
                            ? 'bg-[#0F766E] text-white'
                            : 'bg-white text-[#475569]'
                        }`}
                      >
                        NPR
                      </button>
                      <button
                        type="button"
                        onClick={() => setChangeCurrency('INR')}
                        className={`px-2 py-0.5 cursor-pointer ${
                          changeCurrency === 'INR'
                            ? 'bg-[#1D4ED8] text-white'
                            : 'bg-white text-[#475569]'
                        }`}
                      >
                        INR
                      </button>
                    </div>
                  </div>
                )}
              </div>
              {cart.length > 0 &&
                selectedCustomerId === null &&
                (totals.balanceDue > 0 || payments.some((p) => p.paymentMode === 'CREDIT_ACCOUNT')) && (
                  <div className="p-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[11px] font-medium text-[#B91C1C]">
                    Walk-in customers cannot purchase on credit. Collect full payment or select/register a customer.
                  </div>
                )}
            </div>

            {/* Action Buttons */}
            <div className="grid grid-cols-2 gap-2 pt-2">
              <button
                type="button"
                disabled={submitting || cart.length === 0}
                onClick={() => void handleHoldBill()}
                className="inline-flex items-center justify-center gap-1.5 px-3 py-2.5 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] disabled:opacity-50 text-xs font-semibold text-[#334155] cursor-pointer"
              >
                <PauseCircle className="w-4 h-4 text-[#B45309]" />
                <span>Hold (F4)</span>
              </button>

              <button
                type="button"
                disabled={
                  submitting ||
                  cart.length === 0 ||
                  (selectedCustomerId === null &&
                    (totals.balanceDue > 0 || payments.some((p) => p.paymentMode === 'CREDIT_ACCOUNT')))
                }
                onClick={() => void handleFinalizeBill()}
                className="inline-flex items-center justify-center gap-1.5 px-3 py-2.5 rounded-md bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-xs font-semibold text-white cursor-pointer"
              >
                <Printer className="w-4 h-4" />
                <span>{submitting ? 'Processing...' : 'Save & Print (F12)'}</span>
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* Held Bills Drawer */}
      {showHeldDrawer && (
        <div className="fixed inset-0 z-40 bg-[#0F172A]/40 flex justify-end">
          <div className="w-full max-w-md bg-white border-l border-[#E2E8F0] h-full flex flex-col">
            <div className="px-4 py-3 border-b border-[#E2E8F0] flex items-center justify-between bg-[#F8FAFC]">
              <div className="flex items-center gap-2">
                <PauseCircle className="w-4 h-4 text-[#B45309]" />
                <h3 className="text-sm font-semibold text-[#0F172A]">
                  Parked / Held Bills ({heldBills.length})
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setShowHeldDrawer(false)}
                className="text-[#64748B] hover:text-[#0F172A] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto divide-y divide-[#E2E8F0]">
              {heldBills.length === 0 ? (
                <div className="p-8 text-center text-xs text-[#64748B]">
                  No held bills right now. Press <kbd className="font-mono-num px-1 border rounded">F4</kbd> during billing to park a customer cart.
                </div>
              ) : (
                heldBills.map((hb, hbIdx) => {
                  const dt = formatDualDate(hb.updatedAt, storeSettings.calendarMode);
                  const isSelected = hbIdx === heldSelectedIdx;
                  return (
                    <div
                      key={hb.id}
                      onMouseEnter={() => setHeldSelectedIdx(hbIdx)}
                      className={`p-3.5 space-y-2 ${isSelected ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'}`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div>
                          <div className="text-sm font-semibold text-[#0F172A]">{hb.holdLabel}</div>
                          <div className="text-xs text-[#475569]">
                            {hb.customerName} {hb.customerPhone ? `· ${hb.customerPhone}` : ''}
                          </div>
                          <div className="text-[11px] font-mono-num text-[#64748B] mt-0.5">
                            {hb.terminalCode} · {hb.cashierUsername} · {dt.primary}
                          </div>
                        </div>
                        <div className="text-right font-mono-num">
                          <div className="text-sm font-bold text-[#0F766E]">
                            {formatMoney(hb.estimatedTotal, currency)}
                          </div>
                          <div className="text-[11px] text-[#64748B]">{hb.lineCount} lines</div>
                        </div>
                      </div>
                      <div className="flex items-center justify-end gap-2">
                        <button
                          type="button"
                          onClick={() => void handleDiscardHeld(hb.id)}
                          className="px-2.5 py-1 rounded border border-[#FECACA] text-[#B91C1C] text-xs font-medium hover:bg-[#FEF2F2] cursor-pointer"
                        >
                          Discard
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleResumeHeldBill(hb.id)}
                          className="px-3 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
                        >
                          Resume to Cart
                        </button>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </div>
      )}

      {/* Controlled Drug Compliance Modal */}
      {showControlledModal && (
        <ControlledDrugModal
          initialDetails={controlledDetails}
          controlledMedicineNames={controlledLines.map((l) => l.posItem.item.brandName)}
          onSave={(details) => {
            setControlledDetails(details);
            setShowControlledModal(false);
          }}
          onCancel={() => setShowControlledModal(false)}
        />
      )}

      {/* Generic Salt Substitutes Modal */}
      {subModalSource && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-xl overflow-hidden">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div>
                <h3 className="text-sm font-semibold text-[#0F172A]">
                  Generic Salt Substitutes · {subModalSource.item.brandName}
                </h3>
                <p className="text-[11px] text-[#0F766E] font-medium">
                  Salt: {subModalSource.item.genericSalt}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSubModalSource(null)}
                className="p-1 text-[#64748B] hover:text-[#0F172A] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="divide-y divide-[#E2E8F0] max-h-[360px] overflow-y-auto text-xs">
              {loadingSubs ? (
                <div className="p-6 text-center text-[#64748B]">Searching in-stock alternatives...</div>
              ) : substitutes.length === 0 ? (
                <div className="p-6 text-center text-[#64748B]">
                  No other in-stock medicines share exact generic salt "{subModalSource.item.genericSalt}".
                </div>
              ) : (
                substitutes.map((alt, altIdx) => {
                  const earliest = alt.validBatches[0];
                  const altMargin = alt.estimatedMarginPercent;
                  const srcMargin = subModalSource.sourceMarginPercent;
                  const isHigherMargin =
                    altMargin != null && srcMargin != null && altMargin > srcMargin + 1;
                  const isSubHighlighted = altIdx === subSelectedIdx;
                  return (
                    <div
                      key={alt.item.id}
                      onMouseEnter={() => setSubSelectedIdx(altIdx)}
                      className={`p-3 flex items-center justify-between gap-3 ${
                        isSubHighlighted ? 'bg-[#F0FDFA]' : 'hover:bg-[#F8FAFC]'
                      }`}
                    >
                      <div>
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-semibold text-[#0F172A]">
                            {alt.item.brandName}{' '}
                            <span className="font-normal text-[#64748B]">by {alt.item.manufacturer}</span>
                          </span>
                          {altMargin != null && (
                            <span
                              className={`font-mono-num text-[10px] font-semibold px-1.5 py-0.5 rounded border ${
                                isHigherMargin
                                  ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                  : 'bg-[#F8FAFC] text-[#475569] border-[#E2E8F0]'
                              }`}
                            >
                              {altMargin.toFixed(1)}% Margin{isHigherMargin ? ' · Higher Profit' : ''}
                            </span>
                          )}
                        </div>
                        <div className="font-mono-num text-[11px] text-[#475569] mt-0.5">
                          Stock: <span className="text-[#047857] font-semibold">{alt.formattedAvailable}</span> · Nearest Exp:{' '}
                          {earliest?.expiryDate ?? '—'} · MRP {earliest ? formatMoney(earliest.mrpPerPack, currency) : '—'}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => {
                          if (subModalSource.replaceLineId) {
                            setCart((prev) =>
                              prev.map((c) =>
                                c.lineId === subModalSource.replaceLineId
                                  ? { ...c, posItem: alt, requestedBatchId: null }
                                  : c
                              )
                            );
                          } else {
                            addItemToCart(alt);
                          }
                          setSubModalSource(null);
                        }}
                        className="px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium shrink-0 cursor-pointer"
                      >
                        {subModalSource.replaceLineId ? 'Swap Brand' : 'Add to Cart'}
                      </button>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </div>
      )}

      {/* Quick Register Customer Modal (Alt+N) */}
      {showQuickCustomerModal && (
        <div className="fixed inset-0 z-50 bg-[#0F172A]/45 flex items-center justify-center p-4">
          <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-sm overflow-hidden shadow-xl">
            <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Quick Register Khata Customer
              </h3>
              <button
                type="button"
                onClick={() => setShowQuickCustomerModal(false)}
                className="cursor-pointer"
              >
                <X className="w-4 h-4 text-[#64748B]" />
              </button>
            </div>
            <form onSubmit={(e) => void handleQuickRegisterCustomer(e)} className="p-4 space-y-3 text-xs">
              <div>
                <label className="block text-[11px] font-medium text-[#334155] mb-1">Full Name *</label>
                <input
                  type="text"
                  required
                  autoFocus
                  value={quickCustName}
                  onChange={(e) => setQuickCustName(e.target.value)}
                  placeholder="Patient / Customer Name"
                  className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">Mobile (+977)</label>
                  <input
                    type="text"
                    value={quickCustPhone}
                    onChange={(e) => setQuickCustPhone(e.target.value)}
                    placeholder="98..."
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-[#334155] mb-1">Credit Limit ({currency})</label>
                  <input
                    type="number"
                    min={0}
                    step="100"
                    value={quickCustLimit}
                    onChange={(e) => setQuickCustLimit(e.target.value)}
                    className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowQuickCustomerModal(false)}
                  className="px-3 py-1.5 border border-[#CBD5E1] rounded cursor-pointer"
                >
                  Cancel (Esc)
                </button>
                <button
                  type="submit"
                  disabled={quickCustSaving}
                  className="px-4 py-1.5 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white rounded font-semibold cursor-pointer"
                >
                  {quickCustSaving ? 'Saving...' : 'Save & Select (Enter)'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Zero-Mouse Keyboard Shortcuts Cheat Sheet Modal (F1) */}
      <PosKeyboardCheatSheetModal
        isOpen={showCheatSheet}
        onClose={() => {
          setShowCheatSheet(false);
          requestAnimationFrame(() => searchInputRef.current?.focus());
        }}
      />

      {/* Printable 80MM / 58MM / A4 Receipt Modal */}
      {previewBill && (
        <ReceiptPreviewModal
          bill={previewBill}
          onClose={() => {
            setPreviewBill(null);
            requestAnimationFrame(() => searchInputRef.current?.focus());
          }}
        />
      )}
    </div>
  );
};
