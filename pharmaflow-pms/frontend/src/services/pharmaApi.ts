import { apiClient } from '../platform/apiClient';
import {
  AdjustmentType,
  AuditActionType,
  AuditLogDto,
  BackupHistoryDto,
  BackupOverviewDto,
  BillStatus,
  CalendarMode,
  ControlledDrugEntryDto,
  ControlledPatientDetails,
  DosageForm,
  DrugSchedule,
  HealthResponse,
  HeldBillSummaryDto,
  InventoryItemSummaryDto,
  LoginResponse,
  MedicineItemDto,
  PaperSize,
  PaymentMode,
  PlatformTenantSummaryDto,
  PosSearchItemDto,
  PublicStoreProfileDto,
  PurchaseInvoiceDto,
  RegisterPharmacyRequest,
  RestoreResultDto,
  SalesBillDto,
  SellUnitMode,
  StockAdjustmentDto,
  StockFilter,
  StoreSettingsDto,
  SupplierDto,
  TerminalDto,
  TerminalType,
  UpsertMedicineRequest,
  UserAccountDto,
  UserRole,
} from '../types';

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

  login: (payload: {
    username: string;
    password?: string;
    pin?: string;
    terminalCode?: string;
    tenantSlug?: string;
  }) => apiClient.post<LoginResponse>('/api/v1/auth/login', payload),

  registerPharmacy: (payload: RegisterPharmacyRequest) =>
    apiClient.post<LoginResponse>('/api/v1/auth/register-pharmacy', payload),

  me: () => apiClient.get<UserAccountDto>('/api/v1/auth/me'),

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

  // Inventory & Purchases
  searchPosItems: (q?: string) =>
    apiClient.get<PosSearchItemDto[]>(
      `/api/v1/inventory/pos-search${q ? `?q=${encodeURIComponent(q)}` : ''}`
    ),

  listInventory: (q?: string, filter: StockFilter = 'ALL', dosageForm?: DosageForm | '') => {
    const params = new URLSearchParams();
    if (q) params.set('q', q);
    params.set('filter', filter);
    if (dosageForm) params.set('dosageForm', dosageForm);
    return apiClient.get<InventoryItemSummaryDto[]>(`/api/v1/inventory?${params.toString()}`);
  },

  adjustStock: (payload: {
    batchId: number;
    deltaBaseUnits: number;
    adjustmentType: AdjustmentType;
    reason: string;
  }) => apiClient.post<StockAdjustmentDto>('/api/v1/inventory/adjustments', payload),

  listAdjustments: () => apiClient.get<StockAdjustmentDto[]>('/api/v1/inventory/adjustments'),

  listSuppliers: () => apiClient.get<SupplierDto[]>('/api/v1/suppliers'),
  createSupplier: (payload: {
    name: string;
    contactPerson: string;
    phone: string;
    taxId: string;
    address: string;
  }) => apiClient.post<SupplierDto>('/api/v1/suppliers', payload),

  listPurchases: () => apiClient.get<PurchaseInvoiceDto[]>('/api/v1/purchases'),
  recordPurchase: (payload: {
    supplierId: number;
    invoiceNumber: string;
    invoiceDate: string;
    notes: string;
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

  // Billing
  finalizeBill: (payload: {
    heldBillId: number | null;
    customerName: string;
    customerPhone: string;
    billDiscountPercent: number;
    notes: string;
    controlledPatientDetails: ControlledPatientDetails | null;
    items: Array<{
      itemId: number;
      requestedBatchId: number | null;
      sellUnitMode: SellUnitMode;
      quantity: number;
      discountPercent: number;
    }>;
    payments: Array<{
      paymentMode: PaymentMode;
      amount: number;
      referenceNo: string;
    }>;
  }) => apiClient.post<SalesBillDto>('/api/v1/bills/finalize', payload),

  holdBill: (payload: {
    heldBillId: number | null;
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
    }>;
  }) => apiClient.post<SalesBillDto>('/api/v1/bills/hold', payload),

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

  // Settings, Users, Terminals, Backups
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
  }) => apiClient.put<StoreSettingsDto>('/api/v1/settings', payload),

  listTerminals: () => apiClient.get<TerminalDto[]>('/api/v1/terminals'),
  createTerminal: (payload: { code: string; name: string; terminalType: TerminalType }) =>
    apiClient.post<TerminalDto>('/api/v1/terminals', payload),
  toggleTerminal: (id: number) => apiClient.patch<TerminalDto>(`/api/v1/terminals/${id}/toggle`),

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
      role: UserRole;
      active: boolean;
      password: string | null;
      pin: string | null;
    }
  ) => apiClient.put<UserAccountDto>(`/api/v1/users/${id}`, payload),

  getBackups: () => apiClient.get<BackupOverviewDto>('/api/v1/backups'),
  triggerBackup: (notes?: string) =>
    apiClient.post<BackupHistoryDto>('/api/v1/backups/trigger', { notes: notes ?? '' }),
  downloadBackup: (id: number, filename: string) =>
    apiClient.downloadBlob(`/api/v1/backups/${id}/download`, filename),
  downloadDecryptedBackup: (id: number, filename: string) =>
    apiClient.downloadBlob(`/api/v1/backups/${id}/download-decrypted`, filename),
  restoreBackup: (id: number) => apiClient.post<RestoreResultDto>(`/api/v1/backups/${id}/restore`),

  // Platform Super Admin
  listPlatformTenants: () => apiClient.get<PlatformTenantSummaryDto[]>('/api/v1/platform/tenants'),
  updateTenantStatus: (id: string, status: string) =>
    apiClient.patch<PlatformTenantSummaryDto>(`/api/v1/platform/tenants/${id}/status`, { status }),
  updateTenantTier: (id: string, subscriptionTier: string) =>
    apiClient.patch<PlatformTenantSummaryDto>(`/api/v1/platform/tenants/${id}/tier`, {
      subscriptionTier,
    }),
};
