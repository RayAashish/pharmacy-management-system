import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowUpRight,
  BarChart3,
  Clock,
  CreditCard,
  Flame,
  Landmark,
  MessageCircle,
  PackageX,
  RefreshCw,
  ShieldAlert,
  TrendingUp,
  Wallet,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { subscribeRealtime } from '../services/realtimeSync';
import {
  InsightsExpiryRiskBatch,
  InsightsOverviewDto,
  RefillAlertDto,
  RefillChannelDto,
  StoreSettingsDto,
} from '../types';
import { DistributorWhatsappModal, WhatsappOrderLine } from './DistributorWhatsappModal';
import { formatMoney } from '../utils/formatters';
import { openExternalUrl } from '../utils/openExternalUrl';

interface InsightsViewProps {
  storeSettings: StoreSettingsDto;
  onJumpToSupplierReturn?: (batch: InsightsExpiryRiskBatch) => void;
  onJumpToCustomersRefills?: () => void;
}

export const InsightsView: React.FC<InsightsViewProps> = ({
  storeSettings,
  onJumpToSupplierReturn,
  onJumpToCustomersRefills,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';
  const [preset, setPreset] = useState<'TODAY' | '7D' | '30D' | 'CUSTOM'>('30D');
  const [customFrom, setCustomFrom] = useState(() =>
    new Date(Date.now() - 29 * 86400000).toISOString().slice(0, 10)
  );
  const [customTo, setCustomTo] = useState(() => new Date().toISOString().slice(0, 10));

  const [overview, setOverview] = useState<InsightsOverviewDto | null>(null);
  const [refillAlerts, setRefillAlerts] = useState<RefillAlertDto[]>([]);
  const [refillChannels, setRefillChannels] = useState<RefillChannelDto[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [remindingId, setRemindingId] = useState<number | null>(null);
  const [customMessageByItem, setCustomMessageByItem] = useState<Record<number, string>>({});
  const [waPoLines, setWaPoLines] = useState<WhatsappOrderLine[] | null>(null);

  const openInsightsWhatsappPo = () => {
    if (!overview) return;
    const byItem = new Map<number, WhatsappOrderLine>();
    for (const sr of overview.smartReorderItems) {
      byItem.set(sr.itemId, {
        itemId: sr.itemId,
        brandName: sr.brandName,
        currentStockLabel: `${sr.currentAvailableUnits} u / Min ${sr.reorderLevelUnits} u`,
        reasonTag: 'REORDER',
        suggestedPacks: Math.max(1, Math.ceil(sr.recommendedOrderUnits / 10)),
        unitsPerPack: 10,
        included: true,
      });
    }
    for (const exp of overview.topExpiringBatches) {
      if (exp.daysToExpiry <= 90) {
        const existing = byItem.get(exp.itemId);
        if (existing) {
          existing.reasonTag = 'LOW_AND_EXPIRING';
        } else {
          byItem.set(exp.itemId, {
            itemId: exp.itemId,
            brandName: exp.brandName,
            currentStockLabel: `${exp.baseUnitsAvailable} u expiring in ${exp.daysToExpiry}d (${exp.expiryDate})`,
            reasonTag: 'NEAR_EXPIRY',
            suggestedPacks: 2,
            unitsPerPack: 10,
            included: true,
          });
        }
      }
    }
    setWaPoLines(Array.from(byItem.values()));
  };

  const loadInsights = useCallback(
    async (opts?: { silent?: boolean }) => {
      if (!opts?.silent) setLoading(true);
      setError(null);
      try {
        const [ov, refills, channels] = await Promise.all([
          pharmaApi.getInsightsOverview(
            preset,
            preset === 'CUSTOM' ? customFrom : undefined,
            preset === 'CUSTOM' ? customTo : undefined
          ),
          pharmaApi.listRefillAlerts(3, 7).catch(() => []),
          pharmaApi.listRefillChannels().catch(() => []),
        ]);
        setOverview(ov);
        setRefillAlerts(refills);
        setRefillChannels(channels);
      } catch (err) {
        setError(err instanceof ApiError ? err.message : 'Failed to load business insights');
      } finally {
        if (!opts?.silent) setLoading(false);
      }
    },
    [preset, customFrom, customTo]
  );

  useEffect(() => {
    void loadInsights();
    return subscribeRealtime(['SALES', 'INVENTORY', 'PURCHASES', 'CUSTOMERS', 'RECONNECTED'], () => {
      void loadInsights({ silent: true });
    });
  }, [loadInsights]);

  const maxDailyRev = useMemo(() => {
    if (!overview || overview.dailyTrend.length === 0) return 1;
    return Math.max(1, ...overview.dailyTrend.map((d) => Math.max(d.revenue, d.netProfit, 1)));
  }, [overview]);

  const maxHourRev = useMemo(() => {
    if (!overview || overview.peakHours.length === 0) return 1;
    return Math.max(1, ...overview.peakHours.map((h) => h.revenue));
  }, [overview]);

  const handleSendWhatsappReminder = async (alert: RefillAlertDto) => {
    setRemindingId(alert.billItemId);
    try {
      const msg = customMessageByItem[alert.billItemId] ?? alert.defaultWhatsappMessage;
      const result = await pharmaApi.recordRefillReminder(alert.billItemId, {
        channel: 'MANUAL_WHATSAPP_DEEPLINK',
        messageText: msg,
      });
      if (result.whatsappUrl) {
        void openExternalUrl(result.whatsappUrl, 'Opening WhatsApp...');
      }
      await loadInsights({ silent: true });
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to prepare WhatsApp reminder');
    } finally {
      setRemindingId(null);
    }
  };

  return (
    <div className="max-w-[1920px] mx-auto p-3 sm:p-4 space-y-4 text-xs">
      {/* Header + Date Range Filter */}
      <div className="bg-white border border-[#E2E8F0] rounded-lg p-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 font-bold text-sm text-[#0F172A]">
            <BarChart3 className="w-4 h-4 text-[#0F766E]" />
            <span>Business & Finance Insights Command Center</span>
          </div>
          <p className="text-[11px] text-[#64748B]">
            Real-time payment reconciliation, COGS profit margins, expiry capital protection, rate-hike radar & chronic refill alerts.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          {(
            [
              { id: 'TODAY', label: 'Today' },
              { id: '7D', label: '7 Days' },
              { id: '30D', label: '30 Days' },
              { id: 'CUSTOM', label: 'Custom' },
            ] as const
          ).map((p) => (
            <button
              key={p.id}
              type="button"
              onClick={() => setPreset(p.id)}
              className={`px-2.5 py-1.5 rounded border text-xs font-semibold cursor-pointer ${
                preset === p.id
                  ? 'bg-[#0F766E] text-white border-[#0F766E]'
                  : 'bg-[#F8FAFC] text-[#475569] border-[#E2E8F0] hover:border-[#CBD5E1]'
              }`}
            >
              {p.label}
            </button>
          ))}

          {preset === 'CUSTOM' && (
            <div className="flex items-center gap-1.5 pl-1">
              <input
                type="date"
                value={customFrom}
                onChange={(e) => setCustomFrom(e.target.value)}
                className="px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num text-[11px]"
              />
              <span className="text-[#64748B]">to</span>
              <input
                type="date"
                value={customTo}
                onChange={(e) => setCustomTo(e.target.value)}
                className="px-2 py-1 border border-[#CBD5E1] rounded bg-white font-mono-num text-[11px]"
              />
            </div>
          )}

          <button
            type="button"
            onClick={() => void loadInsights()}
            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium cursor-pointer"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin text-[#0F766E]' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {error && (
        <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
          {error}
        </div>
      )}

      {!overview ? (
        <div className="bg-white border border-[#E2E8F0] rounded-lg p-12 text-center text-[#64748B]">
          Loading financial & operational analytics...
        </div>
      ) : (
        <>
          {/* KPI Strip */}
          <div className="grid grid-cols-2 lg:grid-cols-6 gap-3">
            <div className="bg-white border border-[#E2E8F0] rounded-lg p-3">
              <div className="text-[11px] text-[#64748B]">Gross Revenue</div>
              <div className="text-lg font-bold font-mono-num text-[#0F172A] mt-0.5">
                {formatMoney(overview.grossRevenue, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                {overview.fromDate} → {overview.toDate}
              </div>
            </div>

            <div className="bg-white border border-[#E2E8F0] rounded-lg p-3">
              <div className="text-[11px] text-[#64748B]">Net Revenue (Ex-Tax)</div>
              <div className="text-lg font-bold font-mono-num text-[#0F172A] mt-0.5">
                {formatMoney(overview.netRevenueExTax, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                COGS: {formatMoney(overview.totalCogs, currency)}
              </div>
            </div>

            <div className="bg-[#F0FDFA] border border-[#99F6E4] rounded-lg p-3">
              <div className="text-[11px] text-[#0F766E] font-semibold">Net Gross Profit</div>
              <div className="text-lg font-bold font-mono-num text-[#047857] mt-0.5">
                {formatMoney(overview.grossProfit, currency)}
              </div>
              <div className="text-[10px] font-mono-num font-semibold text-[#0F766E]">
                Margin: {overview.overallMarginPercent.toFixed(1)}%
              </div>
            </div>

            <div className="bg-white border border-[#E2E8F0] rounded-lg p-3">
              <div className="text-[11px] text-[#64748B] flex items-center gap-1">
                <Wallet className="w-3 h-3 text-[#047857]" /> Net Cash-in-Hand
              </div>
              <div className="text-lg font-bold font-mono-num text-[#047857] mt-0.5">
                {formatMoney(overview.netCashInHand, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                Khata Cash: +{formatMoney(overview.khataCashCollected, currency)}
              </div>
            </div>

            <div className="bg-white border border-[#E2E8F0] rounded-lg p-3">
              <div className="text-[11px] text-[#64748B] flex items-center gap-1">
                <Landmark className="w-3 h-3 text-[#0F766E]" /> Bank / Digital Settlement
              </div>
              <div className="text-lg font-bold font-mono-num text-[#0F766E] mt-0.5">
                {formatMoney(overview.bankDigitalSettlement, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                Refunds: -{formatMoney(overview.totalRefunds, currency)}
              </div>
            </div>

            <div className="bg-white border border-[#FDE68A] rounded-lg p-3">
              <div className="text-[11px] text-[#B45309] font-semibold">Capital at Expiry Risk</div>
              <div className="text-lg font-bold font-mono-num text-[#B91C1C] mt-0.5">
                {formatMoney(overview.totalCapitalAtExpiryRisk, currency)}
              </div>
              <div className="text-[10px] text-[#B45309] font-mono-num">
                Refills Due (3d): {overview.refillsDueCount}
              </div>
            </div>
          </div>

          {/* Accounts Payable & Customer Receivables Working Capital Strip */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="bg-white border border-[#FECACA] rounded-lg p-3 flex items-center justify-between gap-2">
              <div>
                <div className="text-[11px] font-semibold text-[#B91C1C]">
                  Accounts Payable (Distributors)
                </div>
                <div className="text-lg font-bold font-mono-num text-[#B91C1C] mt-0.5">
                  {formatMoney(overview.totalDistributorPayables ?? 0, currency)}
                </div>
                <div className="text-[10px] text-[#64748B] font-mono-num">
                  Due in 7d (incl. overdue): {formatMoney(overview.payablesDueNext7Days ?? 0, currency)}
                </div>
              </div>
            </div>

            <div className="bg-white border border-[#BFDBFE] rounded-lg p-3 flex items-center justify-between gap-2">
              <div>
                <div className="text-[11px] font-semibold text-[#1D4ED8]">
                  Customer Receivables (Khata)
                </div>
                <div className="text-lg font-bold font-mono-num text-[#1D4ED8] mt-0.5">
                  {formatMoney(overview.totalCustomerReceivables ?? 0, currency)}
                </div>
                <div className="text-[10px] text-[#64748B] font-mono-num">
                  Credit Collected: {formatMoney(overview.khataCashCollected + overview.khataDigitalCollected, currency)}
                </div>
              </div>
            </div>

            <div className="bg-white border border-[#99F6E4] rounded-lg p-3 flex items-center justify-between gap-2">
              <div>
                <div className="text-[11px] font-semibold text-[#0F766E]">
                  Net Cash + Receivables vs Payables
                </div>
                <div className="text-lg font-bold font-mono-num text-[#0F172A] mt-0.5">
                  {formatMoney(
                    overview.netCashInHand +
                      overview.bankDigitalSettlement +
                      (overview.totalCustomerReceivables ?? 0) -
                      (overview.totalDistributorPayables ?? 0),
                    currency
                  )}
                </div>
                <div className="text-[10px] text-[#64748B] font-mono-num">
                  Cash + Bank + Khata minus Distributor Dues
                </div>
              </div>
            </div>
          </div>

          {/* Supplier Purchase Outflows & Dual-Currency Cash Drawers */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="bg-white border border-[#FDE68A] rounded-lg p-3">
              <div className="text-[11px] font-semibold text-[#B45309]">
                Supplier Cash &amp; Bank Outflows ({overview.fromDate} → {overview.toDate})
              </div>
              <div className="text-lg font-bold font-mono-num text-[#B91C1C] mt-0.5">
                -{formatMoney(overview.purchaseTotalPaidOutflow ?? 0, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                Drawer Cash: {formatMoney(overview.purchaseCashOutflow ?? 0, currency)} · Bank/Cheque/QR:{' '}
                {formatMoney(overview.purchaseBankOutflow ?? 0, currency)}
              </div>
            </div>

            <div className="bg-white border border-[#A7F3D0] rounded-lg p-3">
              <div className="text-[11px] font-semibold text-[#047857]">
                Net Operating Cash-in-Hand (After Supplier Cash Paid)
              </div>
              <div className="text-lg font-bold font-mono-num text-[#047857] mt-0.5">
                {formatMoney(overview.netOperatingCashInHand ?? overview.netCashInHand, currency)}
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                Gross Cash In {formatMoney(overview.netCashInHand, currency)} minus Supplier Cash Outflow{' '}
                {formatMoney(overview.purchaseCashOutflow ?? 0, currency)}
              </div>
            </div>

            <div className="bg-white border border-[#CBD5E1] rounded-lg p-3">
              <div className="text-[11px] font-semibold text-[#0F172A]">
                Physical Drawer Cash Split (NPR vs INR)
              </div>
              <div className="flex flex-wrap items-baseline gap-3 mt-0.5 font-mono-num">
                <span className="text-lg font-bold text-[#0F766E]">
                  NPR {(overview.nprCashInDrawer ?? overview.netCashInHand).toFixed(2)}
                </span>
                <span className="text-sm font-bold text-[#1D4ED8]">
                  INR {(overview.inrCashInDrawer ?? 0).toFixed(2)}
                </span>
              </div>
              <div className="text-[10px] text-[#64748B] font-mono-num">
                Sum across open/closed shifts in range (separate physical note drawers)
              </div>
            </div>
          </div>

          {/* Payment Split + Daily Profit & Peak Hours */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            {/* Payment Breakdown */}
            <div className="lg:col-span-5 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
                <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                  <CreditCard className="w-4 h-4 text-[#0F766E]" />
                  <span>Payment Mode & Settlement Breakdown</span>
                </div>
                <span className="font-mono-num text-[11px] text-[#64748B]">
                  Credit Issued: {formatMoney(overview.creditIssued, currency)}
                </span>
              </div>
              <div className="p-3 space-y-3">
                {overview.paymentBreakdown.map((row) => (
                  <div key={row.paymentMode} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <div>
                        <span className="font-semibold text-[#0F172A]">{row.label}</span>
                        <span className="ml-2 text-[10px] font-mono-num text-[#64748B]">
                          ({row.transactionCount} txns · {row.sharePercent.toFixed(1)}%)
                        </span>
                      </div>
                      <div className="font-mono-num font-bold text-[#0F172A]">
                        {formatMoney(row.netAmount, currency)}
                      </div>
                    </div>
                    <div className="w-full h-2 rounded-full bg-[#F1F5F9] overflow-hidden">
                      <div
                        className="h-full bg-[#0F766E] rounded-full"
                        style={{ width: `${Math.min(100, Math.max(0, row.sharePercent))}%` }}
                      />
                    </div>
                    {row.refundAmount > 0 && (
                      <div className="text-[10px] font-mono-num text-[#B91C1C]">
                        Gross {formatMoney(row.grossSalesAmount, currency)} − Refunds {formatMoney(row.refundAmount, currency)}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>

            {/* Daily Profit Trend & Peak Hours */}
            <div className="lg:col-span-7 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
                <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                  <TrendingUp className="w-4 h-4 text-[#0F766E]" />
                  <span>Daily Revenue vs Gross Profit & Peak-Hour Activity</span>
                </div>
              </div>
              <div className="p-3 space-y-4">
                <div>
                  <div className="text-[11px] font-medium text-[#475569] mb-1.5">
                    Daily Net Revenue (teal) vs Net Profit (emerald)
                  </div>
                  <div className="h-28 flex items-end gap-1 border-b border-[#E2E8F0] pb-1">
                    {overview.dailyTrend.slice(-30).map((pt) => {
                      const revPct = Math.round((Math.max(0, pt.revenue) / maxDailyRev) * 100);
                      const profPct = Math.round((Math.max(0, pt.netProfit) / maxDailyRev) * 100);
                      return (
                        <div
                          key={pt.date}
                          title={`${pt.date}: Rev ${formatMoney(pt.revenue, currency)} · Profit ${formatMoney(pt.netProfit, currency)} (${pt.invoiceCount} bills)`}
                          className="flex-1 min-w-[4px] h-full flex items-end justify-center gap-[1px]"
                        >
                          <div
                            className="w-1/2 bg-[#99F6E4] rounded-t"
                            style={{ height: `${Math.max(2, revPct)}%` }}
                          />
                          <div
                            className="w-1/2 bg-[#0F766E] rounded-t"
                            style={{ height: `${Math.max(2, profPct)}%` }}
                          />
                        </div>
                      );
                    })}
                  </div>
                </div>

                <div>
                  <div className="text-[11px] font-medium text-[#475569] mb-1.5">
                    Peak-Hour Billing Heatmap (00:00 – 23:00)
                  </div>
                  <div className="grid grid-cols-12 sm:grid-cols-24 gap-1">
                    {overview.peakHours.map((hb) => {
                      const intensity = hb.revenue / maxHourRev;
                      const bg =
                        hb.invoiceCount === 0
                          ? 'bg-[#F8FAFC] text-[#94A3B8] border-[#E2E8F0]'
                          : intensity > 0.65
                            ? 'bg-[#0F766E] text-white border-[#0F766E]'
                            : intensity > 0.25
                              ? 'bg-[#CCFBF1] text-[#0F766E] border-[#99F6E4]'
                              : 'bg-[#F0FDFA] text-[#115E59] border-[#CCFBF1]';
                      return (
                        <div
                          key={hb.hour}
                          title={`${String(hb.hour).padStart(2, '0')}:00 · ${hb.invoiceCount} bills · ${formatMoney(hb.revenue, currency)}`}
                          className={`rounded border py-1 text-center font-mono-num text-[9px] font-semibold ${bg}`}
                        >
                          {String(hb.hour).padStart(2, '0')}
                        </div>
                      );
                    })}
                  </div>
                </div>
              </div>
            </div>
          </div>

          {/* Chronic Refill Radar + High-Margin Substitute Opportunities */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-7 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                  <MessageCircle className="w-4 h-4 text-[#047857]" />
                  <span>Refills Due (Next 3 Days & Recent Overdue · {refillAlerts.length})</span>
                </div>
                <div className="flex items-center gap-2">
                  {refillChannels.map((ch) => (
                    <span
                      key={ch.channelCode}
                      title={ch.description}
                      className={`px-1.5 py-0.5 rounded text-[9px] font-semibold border ${
                        ch.activeNow
                          ? 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                          : 'bg-[#F8FAFC] border-[#E2E8F0] text-[#64748B]'
                      }`}
                    >
                      {ch.displayName.split(' ')[0]}: {ch.statusLabel}
                    </span>
                  ))}
                  {onJumpToCustomersRefills && (
                    <button
                      type="button"
                      onClick={onJumpToCustomersRefills}
                      className="text-[11px] font-semibold text-[#0F766E] hover:underline cursor-pointer"
                    >
                      Open Khata →
                    </button>
                  )}
                </div>
              </div>
              <div className="divide-y divide-[#E2E8F0] max-h-[300px] overflow-y-auto">
                {refillAlerts.length === 0 ? (
                  <div className="p-6 text-center text-[#64748B]">
                    No chronic refills due in the next 3 days (add course days at POS billing to populate).
                  </div>
                ) : (
                  refillAlerts.map((al) => (
                    <div key={al.billItemId} className="p-3 space-y-2 hover:bg-[#F8FAFC]">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div>
                          <span className="font-semibold text-[#0F172A]">{al.customerName}</span>
                          <span className="ml-2 font-mono-num text-[#64748B]">{al.customerPhone}</span>
                          <div className="text-[11px] text-[#475569]">
                            <strong>{al.medicineName}</strong> ({al.quantityDisplay}, {al.courseDays}d course) · Due{' '}
                            <span
                              className={`font-mono-num font-semibold ${
                                al.daysUntilDue < 0 ? 'text-[#B91C1C]' : 'text-[#0F766E]'
                              }`}
                            >
                              {al.expectedRefillDate} (
                              {al.daysUntilDue < 0
                                ? `${Math.abs(al.daysUntilDue)}d overdue`
                                : al.daysUntilDue === 0
                                  ? 'today'
                                  : `in ${al.daysUntilDue}d`}
                              )
                            </span>
                          </div>
                        </div>
                        <button
                          type="button"
                          disabled={remindingId === al.billItemId || !al.whatsappUrl}
                          onClick={() => void handleSendWhatsappReminder(al)}
                          className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded text-[11px] font-semibold cursor-pointer ${
                            al.remindedToday
                              ? 'bg-[#F0FDFA] text-[#0F766E] border border-[#99F6E4]'
                              : 'bg-[#047857] hover:bg-[#065F46] text-white'
                          } disabled:opacity-50`}
                        >
                          <MessageCircle className="w-3.5 h-3.5" />
                          <span>{al.remindedToday ? 'Reminded Today · Resend' : 'Send on WhatsApp'}</span>
                        </button>
                      </div>
                      <input
                        type="text"
                        value={customMessageByItem[al.billItemId] ?? al.defaultWhatsappMessage}
                        onChange={(e) =>
                          setCustomMessageByItem((prev) => ({
                            ...prev,
                            [al.billItemId]: e.target.value,
                          }))
                        }
                        className="w-full px-2 py-1 text-[11px] text-[#334155] border border-[#E2E8F0] rounded bg-[#F8FAFC]"
                      />
                    </div>
                  ))
                )}
              </div>
            </div>

            {/* High-Margin Salt Opportunities */}
            <div className="lg:col-span-5 bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <ArrowUpRight className="w-4 h-4 text-[#0F766E]" />
                <span>High-Margin Generic Equivalent Opportunities</span>
              </div>
              <div className="divide-y divide-[#E2E8F0] max-h-[300px] overflow-y-auto">
                {overview.highMarginOpportunities.length === 0 ? (
                  <div className="p-6 text-center text-[#64748B]">
                    No margin spread gaps across active identical-salt items.
                  </div>
                ) : (
                  overview.highMarginOpportunities.map((op) => (
                    <div key={`${op.lowMarginItemId}-${op.highMarginItemId}`} className="p-3 space-y-1">
                      <div className="flex items-center justify-between gap-2">
                        <div className="font-semibold text-[#0F172A]">{op.sharedGenericSalt}</div>
                        <span className="px-1.5 py-0.5 rounded bg-[#ECFDF5] border border-[#A7F3D0] text-[#047857] font-mono-num text-[10px] font-bold">
                          +{op.marginGainPercent.toFixed(1)}% Margin Gain
                        </span>
                      </div>
                      <div className="text-[11px] text-[#475569]">
                        Offer <strong>{op.highMarginBrand}</strong> ({op.highMarginPercent.toFixed(1)}%) instead of{' '}
                        {op.lowMarginBrand} ({op.lowMarginPercent.toFixed(1)}%)
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          </div>

          {/* Expiry Risk Buckets + Expiring Capital Table */}
          <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
            <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <Clock className="w-4 h-4 text-[#B45309]" />
                <span>Capital at Risk (Expired / 30 / 60 / 90-Day Expiry Buckets)</span>
              </div>
              <div className="flex flex-wrap gap-2">
                {overview.expiryBuckets.map((b) => (
                  <div
                    key={b.bucketCode}
                    className={`px-2.5 py-1 rounded border font-mono-num text-[11px] ${
                      b.bucketCode === 'EXPIRED'
                        ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                        : b.bucketCode === 'D30'
                          ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                          : 'bg-[#F8FAFC] border-[#E2E8F0] text-[#334155]'
                    }`}
                  >
                    <span className="font-semibold">{b.label}:</span> {formatMoney(b.capitalLocked, currency)} ({b.batchCount} batches)
                  </div>
                ))}
              </div>
            </div>

            <div className="overflow-x-auto max-h-[260px]">
              <table className="w-full text-left border-collapse">
                <thead className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[10px] uppercase text-[#64748B]">
                  <tr>
                    <th className="py-2 px-3">Medicine / Batch</th>
                    <th className="py-2 px-3">Expiry</th>
                    <th className="py-2 px-3 text-right">Stock Units</th>
                    <th className="py-2 px-3 text-right">Capital Locked</th>
                    <th className="py-2 px-3">Supplier</th>
                    <th className="py-2 px-3 text-right">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E2E8F0]">
                  {overview.topExpiringBatches.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="p-5 text-center text-[#64748B]">
                        No active inventory expiring within 90 days.
                      </td>
                    </tr>
                  ) : (
                    overview.topExpiringBatches.map((eb) => (
                      <tr key={eb.batchId} className="hover:bg-[#F8FAFC]">
                        <td className="py-2 px-3">
                          <div className="font-semibold text-[#0F172A]">{eb.brandName}</div>
                          <div className="font-mono-num text-[10px] text-[#64748B]">{eb.batchNumber}</div>
                        </td>
                        <td className="py-2 px-3 font-mono-num">
                          <span className={eb.daysToExpiry <= 0 ? 'text-[#B91C1C] font-bold' : 'text-[#B45309] font-semibold'}>
                            {eb.expiryDate} ({eb.daysToExpiry}d)
                          </span>
                        </td>
                        <td className="py-2 px-3 text-right font-mono-num">{eb.baseUnitsAvailable}</td>
                        <td className="py-2 px-3 text-right font-mono-num font-bold text-[#B91C1C]">
                          {formatMoney(eb.capitalLocked, currency)}
                        </td>
                        <td className="py-2 px-3 text-[#475569]">{eb.lastSupplierName || '—'}</td>
                        <td className="py-2 px-3 text-right">
                          {onJumpToSupplierReturn && (
                            <button
                              type="button"
                              onClick={() => onJumpToSupplierReturn(eb)}
                              className="px-2 py-1 rounded border border-[#99F6E4] bg-[#F0FDFA] hover:bg-[#CCFBF1] text-[#0F766E] text-[10px] font-semibold cursor-pointer"
                            >
                              Create PRN Return
                            </button>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          {/* Dead Stock + Smart Reorder */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <PackageX className="w-4 h-4 text-[#64748B]" />
                <span>Dead-Stock ("Sleeping Cash" · 60+ Days Zero Sales)</span>
              </div>
              <div className="divide-y divide-[#E2E8F0] max-h-[240px] overflow-y-auto">
                {overview.deadStockItems.length === 0 ? (
                  <div className="p-5 text-center text-[#64748B]">All in-stock medicines moved within 60 days.</div>
                ) : (
                  overview.deadStockItems.map((ds) => (
                    <div key={ds.itemId} className="p-2.5 px-3 flex items-center justify-between">
                      <div>
                        <div className="font-semibold text-[#0F172A]">{ds.brandName}</div>
                        <div className="text-[10px] text-[#64748B]">
                          {ds.baseUnitsAvailable} units · Last sold: {ds.lastSoldDate ?? 'Never'}
                        </div>
                      </div>
                      <div className="font-mono-num font-bold text-[#B45309]">
                        {formatMoney(ds.capitalLocked, currency)}
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>

            <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
                <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                  <AlertTriangle className="w-4 h-4 text-[#B45309]" />
                  <span>Smart Reorder & Daily Stockout Risk</span>
                </div>
                {(overview.smartReorderItems.length > 0 || overview.topExpiringBatches.some((b) => b.daysToExpiry <= 90)) && (
                  <button
                    type="button"
                    onClick={openInsightsWhatsappPo}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#BBF7D0] bg-[#F0FDF4] hover:bg-[#DCFCE7] text-[#15803D] text-[11px] font-semibold cursor-pointer"
                  >
                    <MessageCircle className="w-3 h-3" />
                    <span>WhatsApp Order List</span>
                  </button>
                )}
              </div>
              <div className="divide-y divide-[#E2E8F0] max-h-[240px] overflow-y-auto">
                {overview.smartReorderItems.length === 0 ? (
                  <div className="p-5 text-center text-[#64748B]">All active items are above reorder thresholds.</div>
                ) : (
                  overview.smartReorderItems.map((sr) => (
                    <div key={sr.itemId} className="p-2.5 px-3 flex items-center justify-between gap-2">
                      <div>
                        <div className="font-semibold text-[#0F172A]">{sr.brandName}</div>
                        <div className="text-[10px] font-mono-num text-[#64748B]">
                          Stock: {sr.currentAvailableUnits} / Min {sr.reorderLevelUnits} · Velocity: {sr.avgDailyUnitsSold30d}/day
                        </div>
                      </div>
                      <div className="text-right font-mono-num">
                        <div className="font-bold text-[#0F766E]">Order +{sr.recommendedOrderUnits} units</div>
                        <div className="text-[10px] text-[#B91C1C]">
                          Risk {formatMoney(sr.estimatedDailyRevenueAtRisk, currency)}/day
                        </div>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          </div>

          {/* Supplier Rate-Hike Alerts + Staff Leakage Radar */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <Flame className="w-4 h-4 text-[#B91C1C]" />
                <span>Supplier Purchase Rate-Hike Alerts</span>
              </div>
              <div className="divide-y divide-[#E2E8F0] max-h-[220px] overflow-y-auto">
                {overview.rateHikeAlerts.length === 0 ? (
                  <div className="p-5 text-center text-[#64748B]">No supplier purchase rate increases detected.</div>
                ) : (
                  overview.rateHikeAlerts.map((rh) => (
                    <div key={rh.purchaseItemId} className="p-2.5 px-3 flex items-center justify-between">
                      <div>
                        <div className="font-semibold text-[#0F172A]">{rh.brandName}</div>
                        <div className="text-[10px] text-[#64748B]">
                          {rh.supplierName} · #{rh.invoiceNumber} ({rh.invoiceDate})
                        </div>
                      </div>
                      <div className="text-right font-mono-num">
                        <span className="px-1.5 py-0.5 rounded bg-[#FEF2F2] border border-[#FECACA] text-[#B91C1C] font-bold">
                          +{rh.hikePercent.toFixed(1)}%
                        </span>
                        <div className="text-[10px] text-[#64748B] mt-0.5">
                          {formatMoney(rh.previousRatePerPack, currency)} → {formatMoney(rh.newRatePerPack, currency)}
                        </div>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>

            <div className="bg-white border border-[#E2E8F0] rounded-lg overflow-hidden">
              <div className="p-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <ShieldAlert className="w-4 h-4 text-[#B45309]" />
                <span>Staff Leakage Radar (Discounts, Voids & Cash Refunds)</span>
              </div>
              <div className="overflow-x-auto max-h-[220px]">
                <table className="w-full text-left border-collapse">
                  <thead className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[10px] uppercase text-[#64748B]">
                    <tr>
                      <th className="py-2 px-3">Operator</th>
                      <th className="py-2 px-3 text-right">Bills</th>
                      <th className="py-2 px-3 text-right">Discounts</th>
                      <th className="py-2 px-3 text-right">Voids</th>
                      <th className="py-2 px-3 text-right">Cash Refunds</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#E2E8F0] font-mono-num">
                    {overview.staffLeakage.length === 0 ? (
                      <tr>
                        <td colSpan={5} className="p-5 text-center text-[#64748B] font-sans">
                          No operator billing activity in selected range.
                        </td>
                      </tr>
                    ) : (
                      overview.staffLeakage.map((st) => (
                        <tr key={st.username}>
                          <td className="py-2 px-3 font-sans font-semibold text-[#0F172A]">@{st.username}</td>
                          <td className="py-2 px-3 text-right">{st.finalizedCount}</td>
                          <td className="py-2 px-3 text-right text-[#B45309]">
                            {formatMoney(st.manualDiscountTotal, currency)}
                          </td>
                          <td className="py-2 px-3 text-right text-[#B91C1C]">
                            {st.voidedCount} ({formatMoney(st.voidedAmountTotal, currency)})
                          </td>
                          <td className="py-2 px-3 text-right text-[#B91C1C]">
                            {st.cashReturnCount} ({formatMoney(st.cashRefundTotal, currency)})
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </>
      )}

      <DistributorWhatsappModal
        open={waPoLines !== null}
        onClose={() => setWaPoLines(null)}
        pharmacyName={storeSettings.storeName}
        initialLines={waPoLines ?? []}
        subtitle="Generated from Smart Reorder velocity forecasts & <=90-day expiring capital batches."
      />
    </div>
  );
};
