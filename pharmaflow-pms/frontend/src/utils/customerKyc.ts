export interface CountryCodeOption {
  value: string;
  label: string;
}

export const COUNTRY_CODE_PRESETS: CountryCodeOption[] = [
  { value: '+977', label: '+977 Nepal' },
  { value: '+91', label: '+91 India' },
  { value: '+1', label: '+1 US / CA' },
  { value: '+44', label: '+44 UK' },
  { value: '+971', label: '+971 UAE' },
];

export interface IdDocTypeOption {
  value: string;
  label: string;
  placeholder: string;
}

export const ID_DOC_TYPE_OPTIONS: IdDocTypeOption[] = [
  { value: 'NONE', label: 'None', placeholder: 'Select ID type first' },
  { value: 'CITIZENSHIP', label: 'Citizenship', placeholder: 'e.g. 05-01-74-01234' },
  { value: 'NATIONAL_ID_CARD', label: 'National Identity Card (NID)', placeholder: 'e.g. NID-482-910-374' },
  { value: 'AADHAAR', label: 'Aadhaar Card', placeholder: 'e.g. 4829 1037 4920' },
  { value: 'PAN_CARD', label: 'PAN Card', placeholder: 'e.g. ABCDE1234F' },
  { value: 'VOTER_ID', label: 'Voter ID Card', placeholder: 'e.g. VTR8841209' },
  { value: 'DRIVING_LICENSE', label: 'Driving License', placeholder: 'e.g. DL-0420190012345' },
  { value: 'PASSPORT', label: 'Passport', placeholder: 'e.g. PA1167776' },
  { value: 'CUSTOM', label: 'Custom ID Type...', placeholder: 'Enter document number / reference' },
];

const BUILTIN_COUNTRY_CODES = new Set(COUNTRY_CODE_PRESETS.map((o) => o.value));
const BUILTIN_DOC_TYPES = new Set(
  ID_DOC_TYPE_OPTIONS.map((o) => o.value).filter((v) => v !== 'NONE' && v !== 'CUSTOM')
);

export function sanitizeCustomDialCodeInput(raw: string): string {
  const digits = raw.replace(/\D/g, '').slice(0, 4);
  if (!digits) return '+';
  return `+${digits}`;
}

export function isValidCountryDialCode(code: string): boolean {
  return /^\+[1-9][0-9]{0,3}$/.test(code.trim());
}

export function splitCountryCodeForForm(code?: string | null): {
  countryCodePreset: string;
  customCountryCode: string;
} {
  const trimmed = (code ?? '+977').trim() || '+977';
  if (BUILTIN_COUNTRY_CODES.has(trimmed)) {
    return { countryCodePreset: trimmed, customCountryCode: '+81' };
  }
  return {
    countryCodePreset: 'CUSTOM',
    customCountryCode: trimmed.startsWith('+') ? trimmed : `+${trimmed}`,
  };
}

export function splitIdDocTypeForForm(docType?: string | null): {
  idDocTypePreset: string;
  customIdDocName: string;
} {
  const trimmed = (docType ?? '').trim();
  if (!trimmed || trimmed.toUpperCase() === 'NONE') {
    return { idDocTypePreset: 'NONE', customIdDocName: '' };
  }
  const upper = trimmed.toUpperCase();
  if (BUILTIN_DOC_TYPES.has(upper)) {
    return { idDocTypePreset: upper, customIdDocName: '' };
  }
  if (upper === 'CUSTOM') {
    return { idDocTypePreset: 'CUSTOM', customIdDocName: '' };
  }
  return { idDocTypePreset: 'CUSTOM', customIdDocName: trimmed };
}

export function getIdDocumentPlaceholder(preset: string): string {
  const found = ID_DOC_TYPE_OPTIONS.find((opt) => opt.value === preset);
  return found?.placeholder ?? 'Enter document number / reference';
}

export function formatDocTypeLabel(docType?: string | null): string {
  const trimmed = (docType ?? '').trim();
  if (!trimmed || trimmed.toUpperCase() === 'NONE') return '';
  const match = ID_DOC_TYPE_OPTIONS.find((opt) => opt.value === trimmed.toUpperCase());
  if (match && match.value !== 'CUSTOM') return match.label;
  if (trimmed.toUpperCase() === 'CUSTOM') return 'Custom ID';
  return trimmed;
}
