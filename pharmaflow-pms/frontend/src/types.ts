export type UserRole = 'SUPER_ADMIN' | 'ADMIN' | 'PHARMACIST' | 'CASHIER';
export type SubscriptionTier = 'TRIAL' | 'STANDARD' | 'PRO' | 'ENTERPRISE';
export type TenantStatus = 'ACTIVE' | 'SUSPENDED';
export type TerminalType = 'POS_COUNTER' | 'DATA_ENTRY' | 'SUPERVISOR' | 'HYBRID';
export type PaperSize = '80MM' | '58MM' | 'A4';
export type CalendarMode = 'AD_ONLY' | 'BS_AND_AD';
export type DosageForm = 'TABLET' | 'CAPSULE' | 'SYRUP' | 'INJECTION' | 'SURGICAL' | 'OTC';
export type UnitType = 'STRIP' | 'BOTTLE' | 'BOX' | 'PIECE';
export type DrugSchedule = 'GENERAL' | 'CONTROLLED_PSYCHOTROPIC' | 'CONTROLLED_NARCOTIC';
export type ExpiryStatus = 'OK' | 'NEAR_EXPIRY' | 'EXPIRED';
export type StockFilter = 'ALL' | 'LOW_STOCK' | 'NEAR_EXPIRY' | 'EXPIRED';
export type SellUnitMode = 'PACK' | 'BASE_UNIT';
export type PaymentMode = 'CASH' | 'QR_DIGITAL' | 'CARD' | 'CREDIT_ACCOUNT';
export type BillStatus = 'HELD' | 'FINALIZED' | 'VOIDED';
export type AdjustmentType = 'DAMAGED' | 'EXPIRED_WRITE_OFF' | 'STOCK_COUNT_CORRECTION' | 'RETURN_TO_SUPPLIER';
export type AuditActionType =
  | 'BILL_FINALIZED'
  | 'BILL_VOIDED'
  | 'STOCK_ADJUSTED'
  | 'PURCHASE_ADDED'
  | 'PURCHASE_UPDATED'
  | 'SUPPLIER_UPDATED'
  | 'BATCH_UPDATED'
  | 'MEDICINE_CREATED'
  | 'MEDICINE_UPDATED'
  | 'SETTINGS_UPDATED'
  | 'STORE_PROFILE_UPDATED'
  | 'EXCHANGE_RATE_UPDATED'
  | 'BACKUP_CREATED'
  | 'BACKUP_RESTORED'
  | 'TERMINAL_UPDATED'
  | 'SALES_RETURN'
  | 'QUARANTINE_LOGGED'
  | 'SUPPLIER_RETURN'
  | 'SUPPLIER_PAYMENT_RECORDED'
  | 'CUSTOMER_CREDIT_REPAYMENT'
  | 'CUSTOMER_UPDATED'
  | 'CUSTOMER_SOFT_DELETED'
  | 'CUSTOMER_RESTORED'
  | 'REFILL_REMINDER_LOGGED'
  | 'SHIFT_OPENED'
  | 'SHIFT_CLOSED'
  | 'AI_INVOICE_COMMITTED'
  | 'STAFF_CREATED'
  | 'STAFF_UPDATED'
  | 'STAFF_PASSWORD_RESET_BY_ADMIN'
  | 'PASSWORD_CHANGED'
  | 'ADMIN_CREDENTIAL_RECOVERY'
  | 'TENANT_SUSPENDED'
  | 'TENANT_ACTIVATED'
  | 'TIER_CHANGED'
  | 'QUOTA_UPDATED'
  | 'PLATFORM_OTP_DISPATCHED';

export type ReturnReason =
  | 'WRONG_MEDICINE'
  | 'DOCTOR_CHANGED_RX'
  | 'EXCESS_QUANTITY'
  | 'ADVERSE_REACTION'
  | 'DAMAGED_DEFECTIVE'
  | 'NEAR_EXPIRY_COMPLAINT'
  | 'OTHER';

export type RefundMode = 'CASH' | 'QR_DIGITAL' | 'CUSTOMER_CREDIT_NOTE';
export type StockDisposition = 'RESELLABLE_TO_BATCH' | 'QUARANTINE_DAMAGED' | 'QUARANTINE_EXPIRED';

export interface UserAccountDto {
  id: number;
  tenantId: string;
  tenantSlug: string;
  username: string;
  email: string | null;
  fullName: string;
  role: UserRole;
  active: boolean;
  hasPin: boolean;
  createdAt: string;
}

export interface TerminalDto {
  id: number;
  code: string;
  terminalCode: string;
  name: string;
  displayName: string;
  terminalType: TerminalType;
  receiptPaperSize: PaperSize | null;
  active: boolean;
  lastSeenAt: string;
}

export interface PublicStoreProfileDto {
  tenantId: string;
  tenantSlug: string;
  storeName: string;
  tagline: string;
  logoUrl: string;
  calendarMode: CalendarMode;
  currencySymbol: string;
}

export interface PublicTerminalOptionDto {
  id: number;
  code: string;
  name: string;
  displayName: string;
  terminalType: TerminalType;
  receiptPaperSize: PaperSize | null;
  active: boolean;
}

export interface WorkspaceBrandingDto {
  tenantId: string;
  tenantSlug: string;
  pharmacyDisplayName: string;
  storeName: string;
  tagline: string;
  logoUrl: string;
  calendarMode: CalendarMode;
  currencySymbol: string;
  defaultTerminalCode: string;
  activeTerminals: PublicTerminalOptionDto[];
}

export interface PlatformLoginStep1Response {
  challengeId: string;
  maskedEmail: string;
  expiresInSeconds: number;
  cooldownSeconds: number;
  message: string;
}

export interface StoreSettingsDto {
  tenantId: string;
  tenantSlug: string;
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
  updatedAt: string;
  autoRefillRemindersEnabled?: boolean;
  baseCurrency?: string;
  secondaryCurrencyEnabled?: boolean;
  secondaryCurrencyCode?: string;
  fxRateMode?: 'PEGGED_OFFICIAL' | 'LIVE_AUTO' | 'CUSTOM' | string;
  officialPeggedRate?: number;
  customFxRate?: number;
  allowCashierFxOverride?: boolean;
}

export interface SendOtpResponse {
  email: string;
  cooldownSeconds: number;
  expiresInSeconds: number;
  message: string;
}

export interface VerifyOtpResponse {
  verified: boolean;
  email: string;
  emailVerificationToken: string;
  expiresAt: string;
}

export interface UsernameBloomSnapshotDto {
  bitSize: number;
  hashCount: number;
  bitsetBase64: string;
  seededCount: number;
}

export interface UsernameCheckResponse {
  available: boolean;
  normalized: string;
  validFormat: boolean;
  reason: string;
  suggestions: string[];
}

export interface RegisterPharmacyRequest {
  pharmacyName: string;
  ownerName: string;
  username: string;
  email: string;
  emailVerificationToken: string;
  password: string;
  confirmPassword: string;
  quickPin: string;
  confirmQuickPin: string;
  drugLicenseNo: string;
  confirmDrugLicenseNo: string;
  taxId: string;
  confirmTaxId: string;
  address: string;
  phone: string;
  initialCounterName?: string;
  currencySymbol: string;
  calendarMode: CalendarMode;
  receiptPaperSize: PaperSize;
}

export interface PlatformTenantSummaryDto {
  id: string;
  tenantSlug: string;
  pharmacyName: string;
  legalEntityName: string;
  email: string;
  phone: string;
  subscriptionTier: SubscriptionTier | string;
  status: TenantStatus | string;
  terminalCount: number;
  userCount: number;
  invoiceCount: number;
  lastBackupAt: string | null;
  lastBackupStatus: string | null;
  createdAt: string;
  maxTerminals: number;
  maxStaffSeats: number;
  trialEndsAt: string | null;
  aiScannerEnabled: boolean;
  multiCloudBackupEnabled: boolean;
  suspensionReason: string | null;
  catalogCount: number;
  salesReturnCount: number;
  lastActiveAt: string | null;
}

export interface PlatformControlOverviewDto {
  totalPharmacies: number;
  activePharmacies: number;
  suspendedPharmacies: number;
  trialPharmacies: number;
  paidPharmacies: number;
  totalActiveTerminals: number;
  invoicesLast24h: number;
  backupCompliancePercent: number;
  tenants: PlatformTenantSummaryDto[];
}

export interface PlatformTenantDetailDto {
  summary: PlatformTenantSummaryDto;
  terminals: TerminalDto[];
  activeStaffCount: number;
  totalStaffCount: number;
  catalogCount: number;
  totalInvoices: number;
  totalSalesReturns: number;
  lastActiveAt: string | null;
  backups: BackupHistoryDto[];
  platformAuditEvents: AuditLogDto[];
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: UserAccountDto;
  terminalCode: string;
  storeSettings: StoreSettingsDto;
}

export interface SaltComponentDto {
  saltName: string;
  strength: string;
}

export interface MedicineItemDto {
  id: number;
  sku: string;
  barcode: string | null;
  brandName: string;
  genericSalt: string;
  manufacturer: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  unitsPerPack: number;
  hsnOrCategoryCode: string;
  taxRatePercent: number;
  drugSchedule: DrugSchedule;
  reorderLevelBaseUnits: number;
  active: boolean;
  updatedAt: string;
  saltComponents?: SaltComponentDto[];
  isSaltNotApplicable?: boolean;
  defaultCourseDays?: number | null;
}

export interface UpsertMedicineRequest {
  sku: string;
  barcode: string | null;
  brandName: string;
  genericSalt: string;
  manufacturer: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  unitsPerPack: number;
  hsnOrCategoryCode: string;
  taxRatePercent: number;
  drugSchedule: DrugSchedule;
  reorderLevelBaseUnits: number;
  active: boolean;
  saltComponents?: SaltComponentDto[];
  isSaltNotApplicable?: boolean;
  defaultCourseDays?: number | null;
}

export interface StockBatchDto {
  id: number;
  itemId: number;
  batchNumber: string;
  expiryDate: string;
  expiryStatus: ExpiryStatus;
  daysToExpiry: number;
  mrpPerPack: number;
  purchaseRatePerPack: number;
  baseUnitsAvailable: number;
  initialBaseUnits: number;
  unitsPerPackSnapshot: number;
  formattedRemaining: string;
  version: number;
}

export interface PosSearchItemDto {
  item: MedicineItemDto;
  totalAvailableBaseUnits: number;
  formattedAvailable: string;
  nearExpiryWarning: boolean;
  validBatches: StockBatchDto[];
  estimatedMarginPercent?: number | null;
}

export interface InventoryItemSummaryDto {
  item: MedicineItemDto;
  totalAvailableBaseUnits: number;
  totalExpiredBaseUnits: number;
  lowStock: boolean;
  nearExpiryBatchCount: number;
  expiredBatchCount: number;
  formattedAvailable: string;
  earliestValidExpiry: string | null;
  earliestValidMrpPerPack: number | null;
  batches: StockBatchDto[];
}

export interface SupplierDto {
  id: number;
  name: string;
  contactPerson: string;
  phone: string;
  taxId: string;
  address: string;
  active: boolean;
  createdAt: string;
  payableBalance?: number;
  defaultCreditDays?: number;
  gstVatNumber?: string | null;
  bankOrUpiDetails?: string | null;
  overdueAmount?: number;
  invoiceCount?: number;
}

export interface PurchaseItemDto {
  id: number;
  itemId: number;
  itemBrandName: string;
  genericSalt: string;
  batchId: number;
  batchNumber: string;
  expiryDate: string;
  packsQuantity: number;
  freePacksQuantity: number;
  unitsPerPack: number;
  baseUnitsAdded: number;
  purchaseRatePerPack: number;
  mrpPerPack: number;
  taxRatePercent: number;
  lineTotal: number;
}

export type PurchaseSplitPaymentMode =
  | 'CASH'
  | 'BANK_TRANSFER'
  | 'CHEQUE'
  | 'UPI_ONLINE'
  | 'FONEPAY_QR'
  | 'CARD';

export interface PurchasePaymentSplitInput {
  paymentMode: PurchaseSplitPaymentMode | string;
  amount: number;
  referenceNumber?: string | null;
  chequeDate?: string | null;
  notes?: string | null;
}

export interface PurchasePaymentSplitDto {
  id: string;
  paymentMode: string;
  amount: number;
  referenceNumber: string | null;
  chequeDate: string | null;
  notes: string | null;
  paidAt: string;
  recordedByUsername: string;
}

export interface UpdateSupplierRequest {
  name: string;
  contactPerson: string;
  phone: string;
  taxId: string;
  address: string;
  defaultCreditDays: number;
  gstVatNumber?: string | null;
  bankOrUpiDetails?: string | null;
  active: boolean;
  reason?: string | null;
}

export interface UpdateBatchRequest {
  batchNumber: string;
  expiryDate: string;
  mrpPerPack: number;
  purchaseRatePerPack: number;
  reason?: string | null;
}

export interface UpdatePurchaseMetadataRequest {
  invoiceNumber: string;
  invoiceDate: string;
  creditDays: number;
  dueDate?: string | null;
  notes: string;
  reason?: string | null;
}

export interface PurchaseInvoiceDto {
  id: number;
  supplierId: number;
  supplierName: string;
  invoiceNumber: string;
  invoiceDate: string;
  terminalCode: string;
  enteredByUsername: string;
  notes: string;
  subtotal: number;
  taxAmount: number;
  totalAmount: number;
  createdAt: string;
  items: PurchaseItemDto[];
  paymentStatus?: 'PAID' | 'PARTIAL_CREDIT' | 'UNPAID_CREDIT' | string;
  paymentMode?: string | null;
  amountPaid?: number;
  balancePayable?: number;
  creditDays?: number;
  dueDate?: string | null;
  paymentReference?: string | null;
  paymentSplits?: PurchasePaymentSplitDto[];
}

export interface SupplierLedgerEntryDto {
  id: string;
  supplierId: number;
  purchaseInvoiceId: number | null;
  supplierReturnId: number | null;
  entryType: 'PURCHASE_CREDIT_DEBIT' | 'SUPPLIER_PAYMENT' | 'PRN_RETURN_CREDIT' | 'ADJUSTMENT' | string;
  referenceNumber: string;
  paymentMode: string | null;
  amount: number;
  runningPayableBalance: number;
  notes: string | null;
  recordedByUsername: string;
  createdAt: string;
}

export interface SupplierLedgerPageDto {
  supplier: SupplierDto;
  purchases: PurchaseInvoiceDto[];
  purchasesPage: number;
  purchasesTotalPages: number;
  purchasesTotalElements: number;
  entries: SupplierLedgerEntryDto[];
  entriesPage: number;
  entriesTotalPages: number;
  entriesTotalElements: number;
}

export interface RecordSupplierPaymentResponse {
  supplier: SupplierDto;
  ledgerEntry: SupplierLedgerEntryDto;
  settledPurchaseIds: number[];
  paymentSplits?: PurchasePaymentSplitDto[];
  ledgerEntries?: SupplierLedgerEntryDto[];
}

export interface StockAdjustmentDto {
  id: number;
  batchId: number;
  itemId: number;
  itemBrandName: string;
  batchNumber: string;
  deltaBaseUnits: number;
  previousBaseUnits: number;
  newBaseUnits: number;
  adjustmentType: AdjustmentType;
  reason: string;
  adjustedBy: string;
  terminalCode: string;
  createdAt: string;
}

export interface ControlledPatientDetails {
  patientName: string;
  patientAge: number;
  patientGender: string;
  patientPhone: string;
  patientAddress: string;
  prescriberName: string;
  prescriberRegNo: string;
}

export interface SalesBillItemDto {
  id: number;
  itemId: number;
  batchId: number | null;
  requestedBatchId: number | null;
  itemBrandName: string;
  itemGenericSalt: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  drugSchedule: DrugSchedule;
  batchNumber: string | null;
  expiryDate: string | null;
  sellUnitMode: SellUnitMode;
  quantity: number;
  unitsPerPack: number;
  baseUnitsDeducted: number;
  returnedBaseUnits: number;
  remainingReturnableBaseUnits: number;
  unitMrpPerPack: number;
  lineGrossAmount: number;
  discountPercent: number;
  discountAmount: number;
  taxableAmount: number;
  taxRatePercent: number;
  taxAmount: number;
  lineTotal: number;
  courseDays?: number | null;
  expectedRefillDate?: string | null;
}

export interface BillPaymentDto {
  id: number;
  paymentMode: PaymentMode;
  amount: number;
  referenceNo: string;
  tenderCurrency?: 'NPR' | 'INR' | string;
  tenderAmount?: number;
  exchangeRateApplied?: number;
  changeGivenAmount?: number;
  changeGivenCurrency?: 'NPR' | 'INR' | string;
}

export interface SalesBillDto {
  offlineQueued?: boolean;
  id: number;
  invoiceNumber: string | null;
  status: BillStatus;
  terminalId: number | null;
  terminalCode: string;
  terminalDisplayName: string;
  cashierUsername: string;
  customerId: number | null;
  customerName: string;
  customerPhone: string;
  subtotalAmount: number;
  lineDiscountTotal: number;
  billDiscountPercent: number;
  billDiscountAmount: number;
  taxableAmount: number;
  taxAmount: number;
  grandTotal: number;
  paidAmount: number;
  changeAmount: number;
  changeGivenCurrency?: 'NPR' | 'INR' | string;
  changeGivenAmount?: number;
  holdLabel: string | null;
  notes: string;
  controlledPatientDetails: ControlledPatientDetails | null;
  voidReason: string | null;
  voidedBy: string | null;
  voidedAt: string | null;
  finalizedAt: string | null;
  createdAt: string;
  items: SalesBillItemDto[];
  payments: BillPaymentDto[];
  storeSettings: StoreSettingsDto;
}

export interface HeldBillSummaryDto {
  id: number;
  holdLabel: string;
  customerName: string;
  customerPhone: string;
  terminalCode: string;
  cashierUsername: string;
  lineCount: number;
  estimatedTotal: number;
  updatedAt: string;
}

export interface ControlledDrugEntryDto {
  id: number;
  billId: number | null;
  returnId: number | null;
  invoiceNumber: string;
  itemId: number;
  brandName: string;
  genericSalt: string;
  drugSchedule: DrugSchedule;
  batchNumber: string;
  expiryDate: string;
  quantityDispensedBaseUnits: number;
  unitsDisplay: string;
  patientName: string;
  patientAge: number;
  patientGender: string;
  patientPhone: string;
  patientAddress: string;
  prescriberName: string;
  prescriberRegNo: string;
  dispensedBy: string;
  terminalCode: string;
  status: 'DISPENSED' | 'VOIDED' | 'RETURNED';
  dispensedAt: string;
}

export interface AuditLogDto {
  id: number;
  actionType: AuditActionType;
  entityType: string;
  entityId: string;
  actorUsername: string;
  terminalCode: string;
  summary: string;
  beforeState: unknown;
  afterState: unknown;
  createdAt: string;
}

export interface CloudTargetStatusDto {
  providerCode: string;
  displayName: string;
  status: 'ACTIVE' | 'READY_AWAITING_KEYS' | string;
  bucket: string;
  configured: boolean;
}

export interface BackupHistoryDto {
  id: number;
  filename: string;
  storagePath: string;
  adapterType: string;
  fileSizeBytes: number;
  sha256Checksum: string;
  status: 'COMPLETED' | 'FAILED' | string;
  triggeredBy: string;
  notes: string;
  encryptionAlgorithm: string;
  snapshotFormat: string;
  localStatus: string;
  r2Status: string;
  r2ObjectKey: string | null;
  b2Status: string;
  b2ObjectKey: string | null;
  s3Status: string;
  s3ObjectKey: string | null;
  createdAt: string;
}

export interface BackupOverviewDto {
  activeAdapterType: string;
  encryptionAlgorithm: string;
  targets: CloudTargetStatusDto[];
  latestBackup: BackupHistoryDto | null;
  history: BackupHistoryDto[];
}

export interface RestoreResultDto {
  backupId: number;
  filename: string;
  restoredTables: number;
  restoredRows: number;
  restoredAt: string;
}

export interface HealthResponse {
  status: 'UP' | 'DEGRADED' | 'DOWN';
  database: 'UP' | 'DOWN';
  virtualThread?: boolean;
  timestamp: string;
}

export interface CustomerDto {
  offlineQueued?: boolean;
  id: number;
  name: string;
  phone: string;
  phoneCountryCode?: string;
  idDocumentType?: string | null;
  idDocumentNumber?: string | null;
  address: string;
  creditBalance: number;
  creditLimit: number;
  chronicNotes: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  lastTransactionAt?: string | null;
  deletedAt?: string | null;
  purgeAfter?: string | null;
  deletedByUsername?: string | null;
  deletionReason?: string | null;
  daysUntilPurge?: number | null;
}

export interface CustomerInvoiceSummaryDto {
  invoiceId: number;
  invoiceNumber: string | null;
  billedAt: string | null;
  itemSummary: string;
  grandTotal: number;
  amountPaid: number;
  balanceDue: number;
  paymentStatus: 'PAID' | 'PARTIAL_DUE' | 'KHATA_CREDIT' | string;
  terminalDisplayName: string;
}

export interface CustomerInvoicePageDto {
  content: CustomerInvoiceSummaryDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface CustomerFieldDiffDto {
  field: string;
  label: string;
  oldValue: string;
  newValue: string;
}

export interface CustomerRevisionDto {
  id: number;
  customerId: number;
  actionType: 'CREATED' | 'UPDATED' | 'SOFT_DELETED' | 'RESTORED' | string;
  changedByUserId: number | null;
  changedByUsername: string;
  previousSnapshot: Record<string, unknown>;
  newSnapshot: Record<string, unknown> | null;
  fieldDiffs: CustomerFieldDiffDto[];
  changeSummary: string;
  changedAt: string;
}

export interface RefillAlertDto {
  billItemId: number;
  billId: number;
  invoiceNumber: string;
  saleDate: string;
  customerId: number | null;
  customerName: string;
  customerPhone: string;
  itemId: number;
  medicineName: string;
  quantityDisplay: string;
  courseDays: number;
  expectedRefillDate: string;
  daysUntilDue: number;
  lastRemindedAt: string | null;
  remindedToday: boolean;
  defaultWhatsappMessage: string;
  whatsappUrl: string | null;
}

export interface RefillReminderResultDto {
  billItemId: number;
  channel: string;
  status: string;
  remindedAt: string;
  whatsappUrl: string | null;
  message: string;
}

export interface RefillChannelDto {
  channelCode: string;
  displayName: string;
  activeNow: boolean;
  automated: boolean;
  statusLabel: string;
  description: string;
}

export interface CustomerPaymentSplitItem {
  paymentMode: string;
  amount: number;
  referenceNo?: string | null;
  chequeDate?: string | null;
  notes?: string | null;
}

export interface CustomerCreditPaymentDto {
  offlineQueued?: boolean;
  id: number;
  customerId: number;
  customerName: string;
  amount: number;
  paymentMode: string;
  referenceNo: string;
  notes: string;
  receivedBy: string;
  terminalId: number | null;
  terminalCode: string;
  terminalDisplayName: string;
  createdAt: string;
  transactionType?: 'REPAYMENT' | 'KHATA_DEBIT' | string;
  settlementGroupId?: string | null;
  chequeDate?: string | null;
  splitEntries?: CustomerCreditPaymentDto[];
}

export interface SalesReturnItemDto {
  id: number;
  originalBillItemId: number | null;
  itemId: number;
  batchId: number;
  brandName: string;
  genericSalt: string;
  batchNumber: string;
  expiryDate: string | null;
  unitsPerPack: number;
  returnedBaseUnits: number;
  unitsDisplay: string;
  unitPriceAtSale: number;
  discountReversed: number;
  taxRatePercent: number;
  taxRefund: number;
  lineRefundAmount: number;
  stockDisposition: StockDisposition;
}

export interface SalesReturnDto {
  id: number;
  returnNumber: string;
  originalBillId: number | null;
  originalInvoiceNumber: string | null;
  terminalId: number;
  terminalCode: string;
  terminalDisplayName: string;
  processedByUserId: number;
  processedByUsername: string;
  customerId: number | null;
  customerName: string;
  customerPhone: string;
  returnReason: ReturnReason;
  refundMode: RefundMode;
  subtotalRefund: number;
  discountReversed: number;
  taxRefund: number;
  netRefundAmount: number;
  supervisorApprovedBy: string | null;
  notes: string;
  createdAt: string;
  items: SalesReturnItemDto[];
  storeSettings: StoreSettingsDto;
}

export interface CustomerLedgerDto {
  customer: CustomerDto;
  invoices: SalesBillDto[];
  repayments: CustomerCreditPaymentDto[];
  returns: SalesReturnDto[];
  totalInvoiceCount?: number;
}

export interface LastRxLineDto {
  itemId: number;
  brandName: string;
  genericSalt: string;
  sellUnitMode: SellUnitMode;
  quantity: number;
  requestedBaseUnits: number;
}

export interface LastCustomerRxDto {
  customerId: number;
  customerName: string;
  sourceInvoiceNumber: string | null;
  sourceFinalizedAt: string | null;
  controlledPatientDetails: ControlledPatientDetails | null;
  lines: LastRxLineDto[];
}

export interface QuarantineStockLogDto {
  id: number;
  itemId: number;
  brandName: string;
  genericSalt: string;
  batchId: number;
  batchNumber: string;
  expiryDate: string;
  purchaseRatePerPack: number;
  unitsPerPack: number;
  sourceType: 'SALES_RETURN' | 'SHELF_DAMAGE' | 'EXPIRED' | string;
  sourceRefId: number | null;
  baseUnits: number;
  unitsDisplay: string;
  reason: string;
  status: 'PENDING_SUPPLIER_RETURN' | 'RETURNED_TO_SUPPLIER' | 'DISPOSED' | string;
  createdAt: string;
}

export interface SupplierReturnItemDto {
  id: number;
  quarantineLogId: number | null;
  itemId: number;
  itemBrandName: string;
  genericSalt: string;
  batchId: number;
  batchNumber: string;
  expiryDate: string;
  baseUnitsReturned: number;
  unitsDisplay: string;
  unitsPerPack: number;
  purchaseRatePerPack: number;
  taxRatePercent: number;
  lineTotal: number;
  reason: string;
}

export interface SupplierReturnDto {
  id: number;
  debitNoteNumber: string;
  supplierId: number;
  supplierName: string;
  supplierTaxId: string;
  supplierPhone: string;
  terminalId: number | null;
  terminalCode: string;
  terminalDisplayName: string;
  createdBy: string;
  returnDate: string;
  subtotal: number;
  taxAmount: number;
  totalAmount: number;
  notes: string;
  createdAt: string;
  items: SupplierReturnItemDto[];
  storeSettings: StoreSettingsDto;
  adjustAgainstPayable?: boolean;
  creditOffsetApplied?: number;
}

export interface CounterShiftDto {
  id: number;
  shiftNumber: string;
  terminalId: number;
  terminalCode: string;
  terminalDisplayName: string;
  openedByUsername: string;
  closedByUsername: string | null;
  status: 'OPEN' | 'CLOSED' | string;
  openingCashFloat: number;
  expectedCash: number;
  countedCash: number | null;
  cashVariance: number | null;
  cashSalesTotal: number;
  qrSalesTotal: number;
  cardSalesTotal: number;
  creditSalesTotal: number;
  cashRefundsTotal: number;
  creditRepaymentsCashTotal: number;
  notes: string;
  openedAt: string;
  closedAt: string | null;
  storeSettings: StoreSettingsDto;
  openingInrFloat?: number;
  expectedInrCash?: number;
  countedInrCash?: number | null;
  inrCashVariance?: number | null;
  inrCashReceivedTotal?: number;
  inrChangeReturnedTotal?: number;
}

export interface ActiveShiftStatusDto {
  hasOpenShift: boolean;
  activeShift: CounterShiftDto | null;
  currentTerminal: TerminalDto;
  storeSettings: StoreSettingsDto;
}

export interface AiScannerSettingsDto {
  aiScannerEnabled: boolean;
  hasCustomKey: boolean;
  maskedKeyHint: string | null;
  usingEnvFallback: boolean;
  preferredVisionModel: string;
  monthlyScanCount: number;
  platformEnabled: boolean;
  updatedAt: string;
}

export interface AiScannerTestResponse {
  ok: boolean;
  source: string;
  model: string;
  message: string;
}

export interface ScannerStatusDto {
  available: boolean;
  aiScannerEnabled: boolean;
  platformEnabled: boolean;
  hasGeminiKey: boolean;
  preferredVisionModel: string;
  monthlyScanCount: number;
}

export type RowConfidenceStatus = 'READY_GREEN' | 'NEEDS_REVIEW_AMBER' | 'BLOCKED_RED';

export interface CatalogMatchSuggestion {
  id: number;
  sku: string;
  brandName: string;
  genericSalt: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  unitsPerPack: number;
  taxRatePercent: number;
  score: number;
}

export interface ScannedInvoiceLineDto {
  rowKey: string;
  rawMedicineName: string;
  genericSaltGuess: string;
  dosageFormGuess: DosageForm;
  unitTypeGuess: UnitType;
  batchNumber: string;
  expiryDate: string | null;
  packQuantity: number;
  freePackQuantity: number;
  unitsPerPack: number;
  mrpPerPack: number;
  purchaseRatePerPack: number;
  discountPercent: number;
  taxRatePercent: number;
  printedLineTotal: number | null;
  expectedLineTotal: number;
  confidenceStatus: RowConfidenceStatus;
  matchReason: string;
  matchedMedicineId: number | null;
  matchConfidence: number;
  createNewCatalogItem: boolean;
  suggestedMedicines: CatalogMatchSuggestion[];
  manufacturerGuess?: string | null;
}

export interface InvoiceScanResponse {
  scanId: string;
  fileName: string;
  extractionEngine: 'PDFBOX_DIGITAL' | 'GEMINI_2_5_FLASH';
  matchedSupplierId: number | null;
  supplierName: string | null;
  supplierInvoiceNumber: string | null;
  invoiceDate: string | null;
  printedGrandTotal: number | null;
  computedGrandTotal: number;
  discrepancy: number;
  itemsDetected: number;
  lineItems: ScannedInvoiceLineDto[];
}

export interface InvoiceScanLogDto {
  id: string;
  fileName: string;
  extractionEngine: 'PDFBOX_DIGITAL' | 'GEMINI_2_5_FLASH';
  itemsDetected: number;
  status: 'PARSED_PENDING_REVIEW' | 'COMMITTED_TO_PURCHASE' | 'FAILED';
  committedPurchaseId: number | null;
  uploadedByUsername: string;
  errorMessage: string | null;
  createdAt: string;
}

export interface VerifyCredentialsResponse {
  verified: boolean;
  username: string;
  role: UserRole;
}

export interface SendSecurityOtpResponse {
  maskedEmail: string;
  cooldownSeconds: number;
  expiresInSeconds: number;
  message: string;
}

export interface ForgotPasswordVerifyOtpResponse {
  verified: boolean;
  maskedEmail: string;
  recoveryToken: string;
  expiresAt: string;
}

export interface InsightsPaymentBreakdownRow {
  paymentMode: string;
  label: string;
  grossSalesAmount: number;
  refundAmount: number;
  netAmount: number;
  transactionCount: number;
  sharePercent: number;
}

export interface InsightsDailyTrendPoint {
  date: string;
  revenue: number;
  cogs: number;
  netProfit: number;
  invoiceCount: number;
}

export interface InsightsPeakHourBucket {
  hour: number;
  invoiceCount: number;
  revenue: number;
}

export interface InsightsMarginOpportunity {
  lowMarginItemId: number;
  lowMarginBrand: string;
  lowMarginPercent: number;
  highMarginItemId: number;
  highMarginBrand: string;
  highMarginPercent: number;
  marginGainPercent: number;
  sharedGenericSalt: string;
  highMarginAvailableUnits: number;
}

export interface InsightsExpiryRiskBucket {
  bucketCode: string;
  label: string;
  batchCount: number;
  unitsCount: number;
  capitalLocked: number;
}

export interface InsightsExpiryRiskBatch {
  batchId: number;
  itemId: number;
  brandName: string;
  batchNumber: string;
  expiryDate: string;
  daysToExpiry: number;
  baseUnitsAvailable: number;
  unitPurchaseRate: number;
  capitalLocked: number;
  lastSupplierId: number | null;
  lastSupplierName: string | null;
}

export interface InsightsDeadStockItem {
  itemId: number;
  brandName: string;
  genericSalt: string;
  baseUnitsAvailable: number;
  capitalLocked: number;
  lastSoldDate: string | null;
  daysSinceLastSale: number;
}

export interface InsightsSmartReorderItem {
  itemId: number;
  brandName: string;
  currentAvailableUnits: number;
  reorderLevelUnits: number;
  avgDailyUnitsSold30d: number;
  recommendedOrderUnits: number;
  estimatedDailyRevenueAtRisk: number;
}

export interface InsightsSupplierRateHike {
  purchaseItemId: number;
  invoiceId: number;
  invoiceNumber: string;
  invoiceDate: string;
  supplierId: number;
  supplierName: string;
  itemId: number;
  brandName: string;
  previousRatePerPack: number;
  newRatePerPack: number;
  hikePercent: number;
}

export interface InsightsStaffLeakageRow {
  username: string;
  finalizedCount: number;
  grossSalesTotal: number;
  manualDiscountTotal: number;
  voidedCount: number;
  voidedAmountTotal: number;
  cashReturnCount: number;
  cashRefundTotal: number;
}

export interface InsightsOverviewDto {
  fromDate: string;
  toDate: string;
  preset: string;
  grossRevenue: number;
  netRevenueExTax: number;
  totalCogs: number;
  grossProfit: number;
  overallMarginPercent: number;
  cashSalesNet: number;
  cardSalesNet: number;
  qrDigitalSalesNet: number;
  creditIssued: number;
  khataCashCollected: number;
  khataDigitalCollected: number;
  totalRefunds: number;
  cashRefunds: number;
  digitalRefunds: number;
  netCashInHand: number;
  bankDigitalSettlement: number;
  paymentBreakdown: InsightsPaymentBreakdownRow[];
  dailyTrend: InsightsDailyTrendPoint[];
  peakHours: InsightsPeakHourBucket[];
  highMarginOpportunities: InsightsMarginOpportunity[];
  expiryBuckets: InsightsExpiryRiskBucket[];
  totalCapitalAtExpiryRisk: number;
  topExpiringBatches: InsightsExpiryRiskBatch[];
  deadStockItems: InsightsDeadStockItem[];
  smartReorderItems: InsightsSmartReorderItem[];
  rateHikeAlerts: InsightsSupplierRateHike[];
  staffLeakage: InsightsStaffLeakageRow[];
  refillsDueCount: number;
  totalDistributorPayables?: number;
  payablesDueNext7Days?: number;
  totalCustomerReceivables?: number;
  purchaseCashOutflow?: number;
  purchaseBankOutflow?: number;
  purchaseTotalPaidOutflow?: number;
  netOperatingCashInHand?: number;
  nprCashInDrawer?: number;
  inrCashInDrawer?: number;
}

export type AuditEntityType =
  | 'MEDICINE'
  | 'BATCH'
  | 'SUPPLIER'
  | 'PURCHASE'
  | 'CUSTOMER'
  | 'STORE_SETTINGS'
  | 'STAFF_USER'
  | 'TERMINAL'
  | 'EXCHANGE_RATE';

export interface RevisionFieldDiffDto {
  field: string;
  label: string;
  oldValue: string;
  newValue: string;
}

export interface EntityRevisionDto {
  id: string;
  entityType: AuditEntityType | string;
  entityId: string;
  entityLabel: string;
  actionType: string;
  changedByUserId: number | null;
  changedByUsername: string;
  terminalName: string | null;
  fieldDiffs: RevisionFieldDiffDto[];
  previousSnapshot: Record<string, unknown> | null;
  newSnapshot: Record<string, unknown> | null;
  changeReason: string | null;
  changedAt: string;
}

export interface RevisionPageDto {
  content: EntityRevisionDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface LiveFxRateResponse {
  fromCurrency: string;
  toCurrency: string;
  rate: number;
  officialPeggedRate: number;
  customFxRate: number;
  activeMode: string;
  liveFetched: boolean;
  fetchedAt: string;
  note: string;
}

export interface UpdateExchangeRateRequest {
  baseCurrency: string;
  secondaryCurrencyEnabled: boolean;
  secondaryCurrencyCode: string;
  fxRateMode: 'PEGGED_OFFICIAL' | 'LIVE_AUTO' | 'CUSTOM' | string;
  officialPeggedRate: number;
  customFxRate: number;
  allowCashierFxOverride: boolean;
  reason?: string | null;
}

export interface ReplayItemResult {
  clientMutationId: string;
  operationType: string;
  status: 'SYNCED' | 'DUPLICATE_SKIPPED' | 'FAILED';
  entityId: string | null;
  message: string | null;
}

export interface ReplayBatchResponse {
  totalSubmitted: number;
  syncedCount: number;
  duplicateCount: number;
  failedCount: number;
  results: ReplayItemResult[];
}

export interface WorkspaceSnapshotDto {
  tenantId: string;
  tenantSlug: string;
  storeName: string;
  exportedAt: string;
  medicines: unknown[];
  customers: unknown[];
  repayments: unknown[];
  invoices: unknown[];
}

export interface PeerReconcileResponse {
  targetStoreName: string;
  customersAdded: number;
  customersMerged: number;
  medicinesAdded: number;
  invoicesImported: number;
  repaymentsImported: number;
  duplicatesSkipped: number;
  latestSnapshot: WorkspaceSnapshotDto;
}
