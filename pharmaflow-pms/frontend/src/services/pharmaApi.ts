import { apiClient } from '../platform/apiClient';
import { platformRuntime } from '../platform/runtime';
import { STORAGE_KEYS } from '../platform/contracts';
import { executeWithOfflineOutbox } from './offlineSyncEngine';
import {
  ActiveShiftStatusDto,
  AdjustmentType,
  AuditActionType,
  AuditEntityType,
  AuditLogDto,
  BackupHistoryDto,
  BackupOverviewDto,
  BillStatus,
  CalendarMode,
  ControlledDrugEntryDto,
  ControlledPatientDetails,
  CounterShiftDto,
  CustomerCreditPaymentDto,
  CustomerDto,
  CustomerInvoicePageDto,
  CustomerLedgerDto,
  CustomerPaymentSplitItem,
  CustomerRevisionDto,
  DosageForm,
  DrugSchedule,
  HealthResponse,
  HeldBillSummaryDto,
  InsightsOverviewDto,
  InventoryItemSummaryDto,
  LastCustomerRxDto,
  LiveFxRateResponse,
  LoginResponse,
  MedicineItemDto,
  PaperSize,
  PaymentMode,
  PlatformTenantSummaryDto,
  PosSearchItemDto,
  PublicStoreProfileDto,
  PurchaseInvoiceDto,
  PurchasePaymentSplitInput,
  QuarantineStockLogDto,
  RefillAlertDto,
  RefillChannelDto,
  RefillReminderResultDto,
  RefundMode,
  RegisterPharmacyRequest,
  RestoreResultDto,
  ReturnReason,
  RevisionPageDto,
  SalesBillDto,
  SalesReturnDto,
  SaltComponentDto,
  SellUnitMode,
  StockAdjustmentDto,
  StockBatchDto,
  StockDisposition,
  StockFilter,
  StoreSettingsDto,
  SupplierDto,
  SupplierLedgerPageDto,
  SupplierReturnDto,
  RecordSupplierPaymentResponse,
  TerminalDto,
  TerminalType,
  UnitType,
  UpdateBatchRequest,
  UpdateExchangeRateRequest,
  UpdatePurchaseMetadataRequest,
  UpdateSupplierRequest,
  UpsertMedicineRequest,
  UserAccountDto,
  UserRole,
  UsernameBloomSnapshotDto,
  UsernameCheckResponse,
  SendOtpResponse,
  VerifyOtpResponse,
  WorkspaceBrandingDto,
  PlatformLoginStep1Response,
  AiScannerSettingsDto,
  AiScannerTestResponse,
  ScannerStatusDto,
  InvoiceScanResponse,
  InvoiceScanLogDto,
  VerifyCredentialsResponse,
  SendSecurityOtpResponse,
  ForgotPasswordVerifyOtpResponse,
  PlatformControlOverviewDto,
  PlatformTenantDetailDto,
  PeerReconcileResponse,
  ReplayBatchResponse,
  WorkspaceSnapshotDto,
} from '../types';

function readCachedStoreSettings(): StoreSettingsDto {
  return (
    platformRuntime.storage.getJson<StoreSettingsDto>(STORAGE_KEYS.STORE_SETTINGS) ?? {
      tenantId: 'offline',
      tenantSlug: 'offline',
      storeName: 'NepalPharma',
      legalName: 'NepalPharma Pharmacy',
      tagline: '',
      logoUrl: '/logo.svg',
      licenseNumber: '',
      taxRegistrationNo: '',
      address: '',
      phone: '',
      email: '',
      receiptFooter: 'Queued offline — invoice number will be assigned automatically upon sync.',
      receiptPaperSize: '80MM',
      calendarMode: 'AD_ONLY',
      fiscalYearCode: 'OFFLINE',
      currencySymbol: 'Rs',
      updatedAt: new Date().toISOString(),
      baseCurrency: 'NPR',
      secondaryCurrencyEnabled: true,
      secondaryCurrencyCode: 'INR',
      fxRateMode: 'PEGGED_OFFICIAL',
      officialPeggedRate: 1.6,
      customFxRate: 1.6,
      allowCashierFxOverride: true,
    }
  );
}

function readCachedUsername(): string {
  return platformRuntime.storage.getJson<UserAccountDto>(STORAGE_KEYS.AUTH_USER)?.username ?? 'cashier';
}

function readCachedTerminalCode(): string {
  return (
    platformRuntime.storage.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ??
    platformRuntime.storage.getItem(STORAGE_KEYS.TERMINAL_CODE) ??
    'Counter-1'
  );
}

export const pharmaApi = {
  health: () => apiClient.get<HealthResponse>('/api/v1/health'),

  getPublicProfile: (tenantSlug?: string) =>
    apiClient.get<PublicStoreProfileDto>(
      `/api/v1/settings/public${tenantSlug ? `?tenantSlug=${encodeURIComponent(tenantSlug)}` : ''}`
    ),

  getPublicTerminals: (tenantSlug?: string) =>
    apiClient.get<TerminalDto[]>(
      `/api/v1/terminals/public${tenantSlug ? `?tenantSlug=${encodeURIComponent(tenantSlug)}` : ''}`
    ),

  getWorkspaceBranding: (tenantSlug: string) =>
    apiClient.get<WorkspaceBrandingDto>(
      `/api/v1/public/workspace-branding/${encodeURIComponent(tenantSlug.trim().toLowerCase())}`
    ),

  probeServerWorkspace: async (rawServerUrl: string, preferredSlug?: string): Promise<{
    serverUrl: string;
    health: HealthResponse;
    branding: WorkspaceBrandingDto;
  }> => {
    const cleanUrl = rawServerUrl.trim().replace(/\/+$/, '');
    const normalized = /^https?:\/\//i.test(cleanUrl) ? cleanUrl : `http://${cleanUrl}`;
    const healthRes = await fetch(`${normalized}/api/v1/health`, { method: 'GET', cache: 'no-store' });
    if (!healthRes.ok) {
      throw new Error(`Host server health check returned HTTP ${healthRes.status}`);
    }
    const health = (await healthRes.json()) as HealthResponse;
    let resolvedSlug = (preferredSlug ?? '').trim().toLowerCase();
    if (!resolvedSlug) {
      const pubRes = await fetch(`${normalized}/api/v1/settings/public`, {
        method: 'GET',
        cache: 'no-store',
      });
      if (!pubRes.ok) {
        throw new Error(`Unable to read host store profile (HTTP ${pubRes.status})`);
      }
      const pubProfile = (await pubRes.json()) as PublicStoreProfileDto;
      resolvedSlug = pubProfile.tenantSlug;
    }
    const brandRes = await fetch(
      `${normalized}/api/v1/public/workspace-branding/${encodeURIComponent(resolvedSlug)}`,
      { method: 'GET', cache: 'no-store' }
    );
    if (!brandRes.ok) {
      throw new Error(`Workspace '${resolvedSlug}' branding lookup failed (HTTP ${brandRes.status})`);
    }
    const branding = (await brandRes.json()) as WorkspaceBrandingDto;
    return { serverUrl: normalized, health, branding };
  },

  platformLoginStep1: (identifier: string, password: string) =>
    apiClient.post<PlatformLoginStep1Response>('/api/v1/platform/auth/login-step1', {
      identifier,
      password,
    }),

  platformLoginStep2: (challengeId: string, otp: string) =>
    apiClient.post<LoginResponse>('/api/v1/platform/auth/login-step2', {
      challengeId,
      otp,
    }),

  login: (payload: {
    username: string;
    password?: string;
    pin?: string;
    terminalCode?: string;
    tenantSlug?: string;
  }) => apiClient.post<LoginResponse>('/api/v1/auth/login', payload),

  sendRegistrationOtp: (email: string) =>
    apiClient.post<SendOtpResponse>('/api/v1/auth/send-registration-otp', { email }),

  verifyRegistrationOtp: (email: string, otp: string) =>
    apiClient.post<VerifyOtpResponse>('/api/v1/auth/verify-registration-otp', { email, otp }),

  getUsernameBloomSnapshot: () =>
    apiClient.get<UsernameBloomSnapshotDto>('/api/v1/auth/username-bloom-snapshot'),

  checkUsernameAvailability: (username: string) =>
    apiClient.get<UsernameCheckResponse>(
      `/api/v1/auth/check-username?username=${encodeURIComponent(username)}`
    ),

  registerPharmacy: (payload: RegisterPharmacyRequest) =>
    apiClient.post<LoginResponse>('/api/v1/auth/register-pharmacy', payload),

  verifyCredentials: (payload: {
    username?: string;
    tenantSlug?: string;
    password?: string;
    pin?: string;
  }) => apiClient.post<VerifyCredentialsResponse>('/api/v1/auth/verify-credentials', payload),

  sendSecurityOtp: () => apiClient.post<SendSecurityOtpResponse>('/api/v1/auth/send-security-otp'),

  changeMyCredentials: (payload: {
    currentPassword: string;
    newPassword?: string | null;
    confirmNewPassword?: string | null;
    newPin?: string | null;
    confirmNewPin?: string | null;
    securityOtp?: string | null;
  }) => apiClient.post<LoginResponse>('/api/v1/auth/change-my-credentials', payload),

  sendForgotAdminOtp: (identifier: string, tenantSlug?: string) =>
    apiClient.post<SendSecurityOtpResponse>('/api/v1/auth/forgot-password/send-otp', {
      identifier,
      tenantSlug: tenantSlug || null,
    }),

  verifyForgotAdminOtp: (identifier: string, otp: string, tenantSlug?: string) =>
    apiClient.post<ForgotPasswordVerifyOtpResponse>('/api/v1/auth/forgot-password/verify-otp', {
      identifier,
      otp,
      tenantSlug: tenantSlug || null,
    }),

  resetForgotAdminCredentials: (payload: {
    identifier: string;
    tenantSlug?: string;
    recoveryToken: string;
    newPassword: string;
    confirmNewPassword: string;
    newPin?: string | null;
    confirmNewPin?: string | null;
  }) => apiClient.post<void>('/api/v1/auth/forgot-password/reset', payload),

  me: () => apiClient.get<UserAccountDto>('/api/v1/auth/me'),

  refreshSession: () => apiClient.post<LoginResponse>('/api/v1/auth/refresh'),

  heartbeat: (terminalCode: string) =>
    apiClient.post<void>(`/api/v1/terminals/${encodeURIComponent(terminalCode)}/heartbeat`),

  // Catalog
  searchCatalog: (q?: string, dosageForm?: DosageForm | '', includeInactive = false) => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    if (dosageForm) params.set('dosageForm', dosageForm);
    if (includeInactive) params.set('includeInactive', 'true');
    const qs = params.toString();
    return apiClient.get<MedicineItemDto[]>(`/api/v1/catalog${qs ? `?${qs}` : ''}`);
  },
  createMedicine: (payload: UpsertMedicineRequest) =>
    apiClient.post<MedicineItemDto>('/api/v1/catalog', payload),
  updateMedicine: (id: number, payload: UpsertMedicineRequest) =>
    apiClient.put<MedicineItemDto>(`/api/v1/catalog/${id}`, payload),
  listCatalogSalts: () => apiClient.get<SaltComponentDto[]>('/api/v1/catalog/salts'),
  suggestMedicineSku: (brandName?: string) =>
    apiClient.get<{ sku: string }>(
      `/api/v1/catalog/suggest-sku${brandName ? `?brandName=${encodeURIComponent(brandName)}` : ''}`
    ),

  // Inventory & Purchases
  searchPosItems: (q?: string) =>
    apiClient.get<PosSearchItemDto[]>(
      `/api/v1/inventory/pos-search${q ? `?q=${encodeURIComponent(q)}` : ''}`
    ),

  findGenericSubstitutes: (itemId: number) =>
    apiClient.get<PosSearchItemDto[]>(`/api/v1/inventory/substitutes?itemId=${itemId}`),

  listQuarantine: (status?: string) =>
    apiClient.get<QuarantineStockLogDto[]>(
      `/api/v1/inventory/quarantine${status ? `?status=${encodeURIComponent(status)}` : ''}`
    ),
  recordQuarantine: (payload: {
    batchId: number;
    sourceType: 'SHELF_DAMAGE' | 'EXPIRED';
    baseUnits: number;
    reason: string;
  }) => apiClient.post<QuarantineStockLogDto>('/api/v1/inventory/quarantine', payload),

  listInventory: (q?: string, filter: StockFilter = 'ALL', dosageForm?: DosageForm | '') => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    params.set('filter', filter);
    if (dosageForm) params.set('dosageForm', dosageForm);
    return apiClient.get<InventoryItemSummaryDto[]>(`/api/v1/inventory?${params.toString()}`);
  },
  getLatestPurchaseRates: () =>
    apiClient.get<Record<string, number>>('/api/v1/inventory/latest-purchase-rates'),

  adjustStock: (payload: {
    batchId: number;
    deltaBaseUnits: number;
    adjustmentType: AdjustmentType;
    reason: string;
  }) => apiClient.post<StockAdjustmentDto>('/api/v1/inventory/adjustments', payload),

  updateBatch: (batchId: number, payload: UpdateBatchRequest) =>
    apiClient.put<StockBatchDto>(`/api/v1/inventory/batches/${batchId}`, payload),

  listAdjustments: () => apiClient.get<StockAdjustmentDto[]>('/api/v1/inventory/adjustments'),

  listSuppliers: () => apiClient.get<SupplierDto[]>('/api/v1/suppliers'),
  createSupplier: (payload: {
    name: string;
    contactPerson: string;
    phone: string;
    taxId: string;
    address: string;
    defaultCreditDays?: number;
    gstVatNumber?: string;
    bankOrUpiDetails?: string;
  }) => apiClient.post<SupplierDto>('/api/v1/suppliers', payload),
  updateSupplier: (supplierId: number, payload: UpdateSupplierRequest) =>
    apiClient.put<SupplierDto>(`/api/v1/suppliers/${supplierId}`, payload),
  getSupplierLedger: (
    supplierId: number,
    purchasesPage = 0,
    purchasesSize = 20,
    entriesPage = 0,
    entriesSize = 30
  ) =>
    apiClient.get<SupplierLedgerPageDto>(
      `/api/v1/suppliers/${supplierId}/ledger?purchasesPage=${purchasesPage}&purchasesSize=${purchasesSize}&entriesPage=${entriesPage}&entriesSize=${entriesSize}`
    ),
  recordSupplierPayment: (
    supplierId: number,
    payload: {
      amount?: number;
      paymentMode?: 'CASH' | 'BANK_TRANSFER' | 'CHEQUE' | 'UPI_ONLINE' | 'FONEPAY_QR' | 'CARD' | string;
      referenceNumber?: string | null;
      notes?: string | null;
      targetPurchaseId?: number | null;
      paymentSplits?: PurchasePaymentSplitInput[];
    }
  ) => apiClient.post<RecordSupplierPaymentResponse>(`/api/v1/suppliers/${supplierId}/payments`, payload),

  listPurchases: () => apiClient.get<PurchaseInvoiceDto[]>('/api/v1/purchases'),
  updatePurchaseMetadata: (purchaseId: number, payload: UpdatePurchaseMetadataRequest) =>
    apiClient.put<PurchaseInvoiceDto>(`/api/v1/purchases/${purchaseId}`, payload),
  recordPurchase: (payload: {
    supplierId: number;
    invoiceNumber: string;
    invoiceDate: string;
    notes: string;
    paymentMode?: string;
    amountPaid?: number;
    creditDays?: number;
    dueDate?: string;
    paymentReference?: string;
    paymentSplits?: PurchasePaymentSplitInput[];
    items: Array<{
      itemId: number;
      batchNumber: string;
      expiryDate: string;
      packsQuantity: number;
      freePacksQuantity: number;
      purchaseRatePerPack: number;
      mrpPerPack: number;
    }>;
  }) => apiClient.post<PurchaseInvoiceDto>('/api/v1/purchases', payload),

  listSupplierReturns: () => apiClient.get<SupplierReturnDto[]>('/api/v1/purchases/returns'),
  createSupplierReturn: (payload: {
    supplierId: number;
    returnDate: string;
    notes?: string;
    adjustAgainstPayable?: boolean;
    items: Array<{
      batchId: number;
      quarantineLogId?: number | null;
      baseUnitsReturned: number;
      reason?: string;
    }>;
  }) => apiClient.post<SupplierReturnDto>('/api/v1/purchases/returns', payload),

  getScannerStatus: () => apiClient.get<ScannerStatusDto>('/api/v1/purchases/scanner-status'),
  listScanLogs: () => apiClient.get<InvoiceScanLogDto[]>('/api/v1/purchases/scan-logs'),
  scanPurchaseInvoice: (file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiClient.postMultipart<InvoiceScanResponse>('/api/v1/purchases/scan-invoice', fd);
  },
  commitScannedPurchase: (payload: {
    scanId?: string | null;
    supplierId?: number | null;
    createNewSupplierName?: string | null;
    invoiceNumber: string;
    invoiceDate: string;
    notes?: string | null;
    paymentMode?: string;
    amountPaid?: number;
    creditDays?: number;
    dueDate?: string;
    paymentReference?: string;
    paymentSplits?: PurchasePaymentSplitInput[];
    items: Array<{
      existingMedicineId?: number | null;
      createNewCatalogItem: boolean;
      sku?: string | null;
      brandName?: string | null;
      genericSalt?: string | null;
      manufacturer?: string | null;
      dosageForm?: DosageForm;
      unitType?: UnitType;
      unitsPerPack?: number;
      taxRatePercent?: number;
      drugSchedule?: DrugSchedule;
      batchNumber: string;
      expiryDate: string;
      packQuantity: number;
      freePackQuantity: number;
      purchaseRatePerPack: number;
      mrpPerPack: number;
    }>;
  }) => apiClient.post<PurchaseInvoiceDto>('/api/v1/purchases/commit-scanned', payload),

  // Billing
  finalizeBill: (payload: {
    heldBillId: number | null;
    customerId?: number | null;
    customerName: string;
    customerPhone: string;
    billDiscountPercent: number;
    notes: string;
    controlledPatientDetails: ControlledPatientDetails | null;
    changeCurrency?: 'NPR' | 'INR' | string;
    items: Array<{
      itemId: number;
      requestedBatchId: number | null;
      sellUnitMode: SellUnitMode;
      quantity: number;
      discountPercent: number;
      courseDays?: number | null;
    }>;
    payments: Array<{
      paymentMode: PaymentMode;
      amount: number;
      referenceNo: string;
      tenderCurrency?: 'NPR' | 'INR' | string;
      tenderAmount?: number;
      exchangeRateApplied?: number;
    }>;
  }) =>
    executeWithOfflineOutbox<SalesBillDto>({
      operationType: 'FINALIZE_SALE',
      summary: `Sale bill (${payload.customerName || 'Walk-in Customer'})`,
      payload,
      executeOnline: () => apiClient.post<SalesBillDto>('/api/v1/bills/finalize', payload),
      buildOfflineResult: (clientMutationId) => {
        const now = new Date().toISOString();
        const paidTotal = payload.payments
          .filter((p) => p.paymentMode !== 'CREDIT_ACCOUNT')
          .reduce((acc, p) => acc + p.amount, 0);
        const total = payload.payments.reduce((acc, p) => acc + p.amount, 0);
        const changeNpr = Math.max(0, paidTotal - total);
        return {
          offlineQueued: true,
          id: -Date.now(),
          invoiceNumber: `OFFLINE-${clientMutationId.slice(0, 8).toUpperCase()}`,
          status: 'FINALIZED',
          terminalId: null,
          terminalCode: readCachedTerminalCode(),
          terminalDisplayName: readCachedTerminalCode(),
          cashierUsername: readCachedUsername(),
          customerId: payload.customerId ?? null,
          customerName: payload.customerName || 'Walk-in Customer',
          customerPhone: payload.customerPhone || '',
          subtotalAmount: total,
          lineDiscountTotal: 0,
          billDiscountPercent: payload.billDiscountPercent,
          billDiscountAmount: 0,
          taxableAmount: total,
          taxAmount: 0,
          grandTotal: total,
          paidAmount: paidTotal,
          changeAmount: changeNpr,
          changeGivenCurrency: payload.changeCurrency ?? 'NPR',
          changeGivenAmount: changeNpr,
          holdLabel: null,
          notes: payload.notes ? `${payload.notes} [Offline Queued]` : '[Offline Queued]',
          controlledPatientDetails: payload.controlledPatientDetails,
          voidReason: null,
          voidedBy: null,
          voidedAt: null,
          finalizedAt: now,
          createdAt: now,
          items: [],
          payments: payload.payments.map((p, idx) => ({
            id: -(idx + 1),
            paymentMode: p.paymentMode,
            amount: p.amount,
            referenceNo: p.referenceNo,
            tenderCurrency: p.tenderCurrency ?? 'NPR',
            tenderAmount: p.tenderAmount ?? p.amount,
            exchangeRateApplied: p.exchangeRateApplied ?? 1,
          })),
          storeSettings: readCachedStoreSettings(),
        };
      },
    }),

  holdBill: (payload: {
    heldBillId: number | null;
    customerId?: number | null;
    customerName: string;
    customerPhone: string;
    billDiscountPercent: number;
    holdLabel: string;
    notes: string;
    controlledPatientDetails: ControlledPatientDetails | null;
    items: Array<{
      itemId: number;
      requestedBatchId: number | null;
      sellUnitMode: SellUnitMode;
      quantity: number;
      discountPercent: number;
      courseDays?: number | null;
    }>;
  }) =>
    executeWithOfflineOutbox<SalesBillDto>({
      operationType: 'HOLD_BILL',
      summary: `Held bill (${payload.holdLabel || payload.customerName || 'Walk-in'})`,
      payload,
      executeOnline: () => apiClient.post<SalesBillDto>('/api/v1/bills/hold', payload),
      buildOfflineResult: (clientMutationId) => {
        const now = new Date().toISOString();
        return {
          offlineQueued: true,
          id: -Date.now(),
          invoiceNumber: null,
          status: 'HELD',
          terminalId: null,
          terminalCode: readCachedTerminalCode(),
          terminalDisplayName: readCachedTerminalCode(),
          cashierUsername: readCachedUsername(),
          customerId: payload.customerId ?? null,
          customerName: payload.customerName || 'Walk-in Customer',
          customerPhone: payload.customerPhone || '',
          subtotalAmount: 0,
          lineDiscountTotal: 0,
          billDiscountPercent: payload.billDiscountPercent,
          billDiscountAmount: 0,
          taxableAmount: 0,
          taxAmount: 0,
          grandTotal: 0,
          paidAmount: 0,
          changeAmount: 0,
          holdLabel: payload.holdLabel || `OFFLINE-${clientMutationId.slice(0, 6).toUpperCase()}`,
          notes: payload.notes,
          controlledPatientDetails: payload.controlledPatientDetails,
          voidReason: null,
          voidedBy: null,
          voidedAt: null,
          finalizedAt: null,
          createdAt: now,
          items: [],
          payments: [],
          storeSettings: readCachedStoreSettings(),
        };
      },
    }),

  listHeldBills: () => apiClient.get<HeldBillSummaryDto[]>('/api/v1/bills/held'),
  discardHeldBill: (id: number) => apiClient.delete(`/api/v1/bills/held/${id}`),
  getBill: (id: number) => apiClient.get<SalesBillDto>(`/api/v1/bills/${id}`),
  searchBills: (status?: BillStatus | '', q?: string) => {
    const params = new URLSearchParams();
    if (status) params.set('status', status);
    if (q) params.set('q', q);
    const qs = params.toString();
    return apiClient.get<SalesBillDto[]>(`/api/v1/bills${qs ? `?${qs}` : ''}`);
  },
  voidBill: (id: number, voidReason: string) =>
    apiClient.post<SalesBillDto>(`/api/v1/bills/${id}/void`, { voidReason }),

  // Compliance
  searchControlledRegister: (q?: string, schedule?: DrugSchedule | '', status?: string) => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    if (schedule) params.set('schedule', schedule);
    if (status) params.set('status', status);
    const qs = params.toString();
    return apiClient.get<ControlledDrugEntryDto[]>(
      `/api/v1/compliance/controlled-register${qs ? `?${qs}` : ''}`
    );
  },

  exportControlledRegisterCsv: (q?: string, schedule?: DrugSchedule | '', status?: string) => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    if (schedule) params.set('schedule', schedule);
    if (status) params.set('status', status);
    const qs = params.toString();
    return apiClient.downloadBlob(
      `/api/v1/compliance/controlled-register/export${qs ? `?${qs}` : ''}`,
      'controlled-drug-register.csv'
    );
  },

  listAuditLogs: (actionType?: AuditActionType | '', q?: string) => {
    const params = new URLSearchParams();
    if (actionType) params.set('actionType', actionType);
    if (q) params.set('q', q);
    const qs = params.toString();
    return apiClient.get<AuditLogDto[]>(`/api/v1/compliance/audit-logs${qs ? `?${qs}` : ''}`);
  },

  getEntityRevisions: (entityType: AuditEntityType | string, entityId: string | number, page = 0, size = 25) =>
    apiClient.get<RevisionPageDto>(
      `/api/v1/revisions/${encodeURIComponent(entityType)}/${encodeURIComponent(String(entityId))}?page=${page}&size=${size}`
    ),
  getRecentRevisions: (page = 0, size = 30) =>
    apiClient.get<RevisionPageDto>(`/api/v1/revisions/recent?page=${page}&size=${size}`),

  // Settings, FX, Users, Terminals, Backups
  getLiveFxRate: (from = 'INR', to = 'NPR') =>
    apiClient.get<LiveFxRateResponse>(`/api/v1/fx/live-rate?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`),
  updateFxSettings: (payload: UpdateExchangeRateRequest) =>
    apiClient.put<StoreSettingsDto>('/api/v1/fx/settings', payload),
  getSettings: () => apiClient.get<StoreSettingsDto>('/api/v1/settings'),
  updateSettings: (payload: {
    storeName: string;
    legalName: string;
    tagline: string;
    logoUrl: string;
    licenseNumber: string;
    taxRegistrationNo: string;
    address: string;
    phone: string;
    email: string;
    receiptFooter: string;
    receiptPaperSize: PaperSize;
    calendarMode: CalendarMode;
    fiscalYearCode: string;
    currencySymbol: string;
    autoRefillRemindersEnabled?: boolean;
    currentPassword: string;
    baseCurrency?: string;
    secondaryCurrencyEnabled?: boolean;
    secondaryCurrencyCode?: string;
    fxRateMode?: string;
    officialPeggedRate?: number;
    customFxRate?: number;
    allowCashierFxOverride?: boolean;
  }) => apiClient.put<StoreSettingsDto>('/api/v1/tenant/settings', payload),

  uploadLogo: (file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiClient.postMultipart<StoreSettingsDto>('/api/v1/tenant/logo', fd);
  },
  resetLogo: async () => {
    await apiClient.delete('/api/v1/tenant/logo');
    return apiClient.get<StoreSettingsDto>('/api/v1/settings');
  },

  getAiSettings: () => apiClient.get<AiScannerSettingsDto>('/api/v1/settings/ai'),
  updateAiSettings: (payload: {
    aiScannerEnabled: boolean;
    geminiApiKey?: string | null;
    clearCustomKey?: boolean;
    preferredVisionModel: string;
  }) => apiClient.put<AiScannerSettingsDto>('/api/v1/settings/ai', payload),
  testAiSettings: (geminiApiKey?: string | null) =>
    apiClient.post<AiScannerTestResponse>(
      '/api/v1/settings/ai/test',
      geminiApiKey ? { geminiApiKey } : {}
    ),

  listTerminals: (activeOnly = false) =>
    apiClient.get<TerminalDto[]>(`/api/v1/terminals${activeOnly ? '?activeOnly=true' : ''}`),
  createTerminal: (payload: {
    code?: string | null;
    name?: string | null;
    displayName: string;
    terminalType: TerminalType;
    receiptPaperSize?: PaperSize | null;
  }) => apiClient.post<TerminalDto>('/api/v1/terminals', payload),
  updateTerminal: (
    id: number,
    payload: {
      displayName: string;
      terminalType: TerminalType;
      receiptPaperSize?: PaperSize | null;
    }
  ) => apiClient.put<TerminalDto>(`/api/v1/terminals/${id}`, payload),
  updateTerminalStatus: (id: number, active: boolean) =>
    apiClient.patch<TerminalDto>(`/api/v1/terminals/${id}/status`, { active }),
  toggleTerminal: (id: number) => apiClient.patch<TerminalDto>(`/api/v1/terminals/${id}/toggle`),

  // Sales Returns
  listSalesReturns: (q?: string) =>
    apiClient.get<SalesReturnDto[]>(
      `/api/v1/returns${q ? `?q=${encodeURIComponent(q)}` : ''}`
    ),
  listSalesReturnsForBill: (billId: number) =>
    apiClient.get<SalesReturnDto[]>(`/api/v1/returns/bill/${billId}`),
  getSalesReturn: (id: number) => apiClient.get<SalesReturnDto>(`/api/v1/returns/${id}`),
  createSalesReturn: (payload: {
    originalBillId?: number | null;
    customerId?: number | null;
    customerName?: string | null;
    customerPhone?: string | null;
    returnReason: ReturnReason;
    refundMode: RefundMode;
    supervisorPin?: string | null;
    notes?: string | null;
    items: Array<{
      originalBillItemId?: number | null;
      itemId: number;
      batchId: number;
      returnedBaseUnits: number;
      stockDisposition: StockDisposition;
    }>;
  }) => apiClient.post<SalesReturnDto>('/api/v1/returns', payload),

  // Customers & Khata
  listCustomers: (q?: string, sortBy?: string, sortDir?: 'ASC' | 'DESC', filter?: string) => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    if (sortBy) params.set('sortBy', sortBy);
    if (sortDir) params.set('sortDir', sortDir);
    if (filter && filter !== 'ALL') params.set('filter', filter);
    const qs = params.toString();
    return apiClient.get<CustomerDto[]>(`/api/v1/customers${qs ? `?${qs}` : ''}`);
  },
  getCustomer: (id: number) => apiClient.get<CustomerDto>(`/api/v1/customers/${id}`),
  createCustomer: (payload: {
    name: string;
    phone?: string;
    phoneCountryCode?: string;
    idDocumentType?: string | null;
    idDocumentNumber?: string | null;
    address?: string;
    creditLimit?: number;
    chronicNotes?: string;
  }) => {
    const tempCustomerId = -Math.abs(Date.now());
    return executeWithOfflineOutbox<CustomerDto>({
      operationType: 'CREATE_CUSTOMER',
      tempCustomerId,
      summary: `Customer "${payload.name}"`,
      payload,
      executeOnline: () => apiClient.post<CustomerDto>('/api/v1/customers', payload),
      buildOfflineResult: () => {
        const now = new Date().toISOString();
        return {
          offlineQueued: true,
          id: tempCustomerId,
          name: payload.name,
          phone: payload.phone ?? '',
          phoneCountryCode: payload.phoneCountryCode ?? '+977',
          idDocumentType: payload.idDocumentType ?? null,
          idDocumentNumber: payload.idDocumentNumber ?? null,
          address: payload.address ?? '',
          creditBalance: 0,
          creditLimit: payload.creditLimit ?? 5000,
          chronicNotes: payload.chronicNotes ?? '',
          active: true,
          createdAt: now,
          updatedAt: now,
        };
      },
    });
  },
  updateCustomer: (
    id: number,
    payload: {
      name: string;
      phone?: string;
      phoneCountryCode?: string;
      idDocumentType?: string | null;
      idDocumentNumber?: string | null;
      address?: string;
      creditLimit?: number;
      chronicNotes?: string;
    }
  ) =>
    executeWithOfflineOutbox<CustomerDto>({
      operationType: 'UPDATE_CUSTOMER',
      targetId: id,
      summary: `Update customer "${payload.name}"`,
      payload,
      executeOnline: () => apiClient.put<CustomerDto>(`/api/v1/customers/${id}`, payload),
      buildOfflineResult: () => {
        const now = new Date().toISOString();
        return {
          offlineQueued: true,
          id,
          name: payload.name,
          phone: payload.phone ?? '',
          phoneCountryCode: payload.phoneCountryCode ?? '+977',
          idDocumentType: payload.idDocumentType ?? null,
          idDocumentNumber: payload.idDocumentNumber ?? null,
          address: payload.address ?? '',
          creditBalance: 0,
          creditLimit: payload.creditLimit ?? 5000,
          chronicNotes: payload.chronicNotes ?? '',
          active: true,
          createdAt: now,
          updatedAt: now,
        };
      },
    }),
  listDeletedCustomers: (q?: string) =>
    apiClient.get<CustomerDto[]>(`/api/v1/customers/deleted${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  deleteCustomer: (
    id: number,
    payload?: { reason?: string; adminOverride?: boolean; currentPassword?: string }
  ) => apiClient.delete<CustomerDto>(`/api/v1/customers/${id}`, payload ?? {}),
  restoreCustomer: (id: number) =>
    apiClient.post<CustomerDto>(`/api/v1/customers/${id}/restore`),
  getCustomerHistory: (id: number) =>
    apiClient.get<CustomerRevisionDto[]>(`/api/v1/customers/${id}/history`),
  getCustomerInvoices: (id: number, page = 0, size = 10, q?: string) => {
    const params = new URLSearchParams();
    params.set('page', String(page));
    params.set('size', String(size));
    if (q && q.trim()) params.set('q', q.trim());
    return apiClient.get<CustomerInvoicePageDto>(`/api/v1/customers/${id}/invoices?${params.toString()}`);
  },
  listRefillAlerts: (windowDays = 3, overdueDays = 7) =>
    apiClient.get<RefillAlertDto[]>(`/api/v1/customers/refills/due?windowDays=${windowDays}&overdueDays=${overdueDays}`),
  recordRefillReminder: (billItemId: number, payload?: { channel?: string; messageText?: string }) =>
    apiClient.post<RefillReminderResultDto>(`/api/v1/customers/refills/${billItemId}/remind`, payload ?? {}),
  listRefillChannels: () =>
    apiClient.get<RefillChannelDto[]>('/api/v1/customers/refills/channels'),
  getInsightsOverview: (preset: 'TODAY' | '7D' | '30D' | 'CUSTOM' = '30D', from?: string, to?: string) => {
    const params = new URLSearchParams();
    params.set('preset', preset);
    if (from) params.set('from', from);
    if (to) params.set('to', to);
    return apiClient.get<InsightsOverviewDto>(`/api/v1/insights/overview?${params.toString()}`);
  },
  recordCustomerRepayment: (
    id: number,
    payload: {
      amount?: number;
      paymentMode?: string;
      referenceNo?: string;
      notes?: string;
      paymentSplits?: CustomerPaymentSplitItem[];
    }
  ) =>
    executeWithOfflineOutbox<CustomerCreditPaymentDto>({
      operationType: 'RECORD_REPAYMENT',
      targetId: id,
      summary: `Khata repayment (${payload.paymentSplits?.reduce((s, x) => s + x.amount, 0) ?? payload.amount ?? 0})`,
      payload,
      executeOnline: () => apiClient.post<CustomerCreditPaymentDto>(`/api/v1/customers/${id}/repayments`, payload),
      buildOfflineResult: () => {
        const total = payload.paymentSplits?.length
          ? payload.paymentSplits.reduce((s, x) => s + x.amount, 0)
          : (payload.amount ?? 0);
        const primaryMode = payload.paymentSplits?.length
          ? (payload.paymentSplits.length > 1 ? 'MIXED_SPLIT' : payload.paymentSplits[0].paymentMode)
          : (payload.paymentMode ?? 'CASH');
        return {
          offlineQueued: true,
          id: -Date.now(),
          customerId: id,
          customerName: 'Offline Queued',
          amount: total,
          paymentMode: primaryMode,
          referenceNo: payload.referenceNo ?? payload.paymentSplits?.find((x) => x.referenceNo)?.referenceNo ?? '',
          notes: payload.notes ?? '',
          receivedBy: readCachedUsername(),
          terminalId: null,
          terminalCode: readCachedTerminalCode(),
          terminalDisplayName: readCachedTerminalCode(),
          createdAt: new Date().toISOString(),
          transactionType: 'REPAYMENT',
        };
      },
    }),
  getCustomerLedger: (id: number) => apiClient.get<CustomerLedgerDto>(`/api/v1/customers/${id}/ledger`),
  getLastCustomerRx: (id: number) => apiClient.get<LastCustomerRxDto>(`/api/v1/customers/${id}/last-rx`),

  // Shifts & Z-Report
  getActiveShiftStatus: () => apiClient.get<ActiveShiftStatusDto>('/api/v1/shifts/active'),
  listShifts: () => apiClient.get<CounterShiftDto[]>('/api/v1/shifts'),
  getShift: (id: number) => apiClient.get<CounterShiftDto>(`/api/v1/shifts/${id}`),
  openShift: (openingCashFloat: number, notes?: string, openingInrFloat?: number) =>
    apiClient.post<CounterShiftDto>('/api/v1/shifts/open', { openingCashFloat, notes, openingInrFloat: openingInrFloat ?? 0 }),
  closeShift: (id: number, countedCash: number, notes?: string, countedInrCash?: number) =>
    apiClient.post<CounterShiftDto>(`/api/v1/shifts/${id}/close`, { countedCash, notes, countedInrCash: countedInrCash ?? 0 }),

  listUsers: () => apiClient.get<UserAccountDto[]>('/api/v1/users'),
  createUser: (payload: {
    username: string;
    email?: string | null;
    fullName: string;
    password: string;
    pin: string | null;
    role: UserRole;
  }) => apiClient.post<UserAccountDto>('/api/v1/users', payload),
  updateUser: (
    id: number,
    payload: {
      fullName: string;
      email?: string | null;
      role: UserRole;
      active: boolean;
      password?: string | null;
      pin?: string | null;
      confirmPin?: string | null;
    }
  ) => apiClient.put<UserAccountDto>(`/api/v1/users/${id}`, payload),

  resetStaffCredentials: (
    id: number,
    payload: {
      adminCurrentPassword: string;
      newPassword?: string | null;
      confirmNewPassword?: string | null;
      newPin?: string | null;
      confirmNewPin?: string | null;
    }
  ) => apiClient.post<UserAccountDto>(`/api/v1/users/${id}/reset-credentials`, payload),

  getBackups: () => apiClient.get<BackupOverviewDto>('/api/v1/backups'),
  triggerBackup: (notes?: string) =>
    apiClient.post<BackupHistoryDto>('/api/v1/backups/trigger', { notes: notes ?? '' }),
  downloadBackup: (id: number, filename: string) =>
    apiClient.downloadBlob(`/api/v1/backups/${id}/download`, filename),
  downloadDecryptedBackup: (id: number, filename: string) =>
    apiClient.downloadBlob(`/api/v1/backups/${id}/download-decrypted`, filename),
  restoreBackup: (id: number) => apiClient.post<RestoreResultDto>(`/api/v1/backups/${id}/restore`),

  // Platform Super Admin
  getPlatformOverview: () => apiClient.get<PlatformControlOverviewDto>('/api/v1/platform/overview'),
  listPlatformTenants: () => apiClient.get<PlatformTenantSummaryDto[]>('/api/v1/platform/tenants'),
  getPlatformTenantDetails: (id: string) =>
    apiClient.get<PlatformTenantDetailDto>(`/api/v1/platform/tenants/${id}/details`),
  updateTenantStatus: (id: string, status: string, reason?: string) =>
    apiClient.patch<PlatformTenantSummaryDto>(`/api/v1/platform/tenants/${id}/status`, {
      status,
      reason: reason ?? null,
    }),
  updateTenantTier: (id: string, subscriptionTier: string) =>
    apiClient.patch<PlatformTenantSummaryDto>(`/api/v1/platform/tenants/${id}/tier`, {
      subscriptionTier,
    }),
  updateTenantControls: (
    id: string,
    payload: {
      subscriptionTier: string;
      trialEndsAt?: string | null;
      maxTerminals: number;
      maxStaffSeats: number;
      aiScannerEnabled: boolean;
      multiCloudBackupEnabled: boolean;
    }
  ) => apiClient.patch<PlatformTenantSummaryDto>(`/api/v1/platform/tenants/${id}/controls`, payload),
  forceTenantBackup: (id: string) =>
    apiClient.post<BackupHistoryDto>(`/api/v1/platform/tenants/${id}/force-backup`),
  sendTenantAdminRecoveryOtp: (id: string) =>
    apiClient.post<SendSecurityOtpResponse>(`/api/v1/platform/tenants/${id}/send-admin-recovery-otp`),

  // Offline Outbox Replay & Bidirectional Host Reconciliation
  syncReplayBatch: (payload: {
    terminalCode?: string;
    items: Array<{
      clientMutationId: string;
      operationType: string;
      targetId?: number | null;
      tempCustomerId?: number | null;
      createdAt?: string;
      payload: unknown;
    }>;
  }) => apiClient.post<ReplayBatchResponse>('/api/v1/sync/replay-batch', payload),
  syncExportSnapshot: (since?: string) =>
    apiClient.get<WorkspaceSnapshotDto>(
      `/api/v1/sync/snapshot${since ? `?since=${encodeURIComponent(since)}` : ''}`
    ),
  syncPeerReconcile: (payload: { sourceLabel?: string; snapshot?: WorkspaceSnapshotDto }) =>
    apiClient.post<PeerReconcileResponse>('/api/v1/sync/peer-reconcile', payload),
};
