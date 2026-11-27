export type UserRole = 'ADMIN' | 'PHARMACIST' | 'CASHIER';
export type TerminalType = 'POS_COUNTER' | 'DATA_ENTRY' | 'SUPERVISOR';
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
export type AuditActionType = 'BILL_FINALIZED' | 'BILL_VOIDED' | 'STOCK_ADJUSTED' | 'PURCHASE_ADDED' | 'SETTINGS_UPDATED';

export interface UserAccountDto {
  id: number;
  username: string;
  fullName: string;
  role: UserRole;
  active: boolean;
  hasPin: boolean;
  createdAt: string;
}

export interface TerminalDto {
  id: number;
  code: string;
  name: string;
  terminalType: TerminalType;
  active: boolean;
  lastSeenAt: string;
}

export interface PublicStoreProfileDto {
  storeName: string;
  tagline: string;
  logoUrl: string;
  calendarMode: CalendarMode;
  currencySymbol: string;
}

export interface StoreSettingsDto {
  id: number;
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
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: UserAccountDto;
  terminalCode: string;
  storeSettings: StoreSettingsDto;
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
  unitMrpPerPack: number;
  lineGrossAmount: number;
  discountPercent: number;
  discountAmount: number;
  taxableAmount: number;
  taxRatePercent: number;
  taxAmount: number;
  lineTotal: number;
}

export interface BillPaymentDto {
  id: number;
  paymentMode: PaymentMode;
  amount: number;
  referenceNo: string;
}

export interface SalesBillDto {
  id: number;
  invoiceNumber: string | null;
  status: BillStatus;
  terminalCode: string;
  cashierUsername: string;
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
  billId: number;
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
  status: 'DISPENSED' | 'VOIDED';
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

export interface BackupHistoryDto {
  id: number;
  filename: string;
  storagePath: string;
  adapterType: string;
  fileSizeBytes: number;
  sha256Checksum: string;
  status: 'COMPLETED' | 'FAILED';
  triggeredBy: string;
  notes: string;
  createdAt: string;
}

export interface BackupOverviewDto {
  activeAdapterType: string;
  s3Ready: boolean;
  latestBackup: BackupHistoryDto | null;
  history: BackupHistoryDto[];
}

export interface HealthResponse {
  status: 'UP' | 'DEGRADED' | 'DOWN';
  database: 'UP' | 'DOWN';
  virtualThread?: boolean;
  timestamp: string;
}
