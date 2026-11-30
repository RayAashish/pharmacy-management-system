import React from 'react';
import {
  COUNTRY_CODE_PRESETS,
  ID_DOC_TYPE_OPTIONS,
  getIdDocumentPlaceholder,
  sanitizeCustomDialCodeInput,
} from '../utils/customerKyc';

export interface CustomerKycFormState {
  name: string;
  countryCodePreset: string;
  customCountryCode: string;
  phone: string;
  idDocTypePreset: string;
  customIdDocName: string;
  idDocumentNumber: string;
  address: string;
  creditLimit: string;
  chronicNotes: string;
}

interface CustomerKycFormFieldsProps {
  value: CustomerKycFormState;
  onChange: (next: CustomerKycFormState) => void;
  currency: string;
  phonePlaceholder?: string;
}

export const CustomerKycFormFields: React.FC<CustomerKycFormFieldsProps> = ({
  value,
  onChange,
  currency,
  phonePlaceholder = '9827653498',
}) => {
  const docPlaceholder = getIdDocumentPlaceholder(value.idDocTypePreset);

  return (
    <>
      <div>
        <label className="block font-medium text-[#334155] mb-1">Full Name *</label>
        <input
          type="text"
          required
          value={value.name}
          onChange={(e) => onChange({ ...value, name: e.target.value })}
          className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
        />
      </div>

      <div className="grid grid-cols-12 gap-2">
        <div className="col-span-5 space-y-1.5">
          <label className="block font-medium text-[#334155]">Country Code</label>
          <select
            value={value.countryCodePreset}
            onChange={(e) => onChange({ ...value, countryCodePreset: e.target.value })}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            {COUNTRY_CODE_PRESETS.map((preset) => (
              <option key={preset.value} value={preset.value}>
                {preset.label}
              </option>
            ))}
            <option value="CUSTOM">Custom (+...)</option>
          </select>
          {value.countryCodePreset === 'CUSTOM' && (
            <input
              type="text"
              required
              maxLength={5}
              value={value.customCountryCode}
              onChange={(e) =>
                onChange({
                  ...value,
                  customCountryCode: sanitizeCustomDialCodeInput(e.target.value),
                })
              }
              placeholder="e.g. +81"
              className="w-full px-2.5 py-1 border border-[#0F766E] rounded font-mono-num text-xs bg-[#F0FDFA]"
            />
          )}
        </div>
        <div className="col-span-7">
          <label className="block font-medium text-[#334155] mb-1.5">Mobile / Phone</label>
          <input
            type="tel"
            value={value.phone}
            onChange={(e) => onChange({ ...value, phone: e.target.value })}
            placeholder={phonePlaceholder}
            className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
      </div>

      <div className="grid grid-cols-2 gap-2">
        <div>
          <label className="block font-medium text-[#334155] mb-1">Credit Limit ({currency})</label>
          <input
            type="number"
            min={0}
            step="0.01"
            value={value.creditLimit}
            onChange={(e) => onChange({ ...value, creditLimit: e.target.value })}
            className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1">Address</label>
          <input
            type="text"
            value={value.address}
            onChange={(e) => onChange({ ...value, address: e.target.value })}
            className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
          />
        </div>
      </div>

      <div className="grid grid-cols-2 gap-2">
        <div className="space-y-1.5">
          <label className="block font-medium text-[#334155]">ID Document Type (KYC)</label>
          <select
            value={value.idDocTypePreset}
            onChange={(e) => {
              const nextPreset = e.target.value;
              onChange({
                ...value,
                idDocTypePreset: nextPreset,
                customIdDocName: nextPreset === 'CUSTOM' ? value.customIdDocName : '',
              });
            }}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            {ID_DOC_TYPE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
          {value.idDocTypePreset === 'CUSTOM' && (
            <input
              type="text"
              required
              maxLength={80}
              value={value.customIdDocName}
              onChange={(e) => onChange({ ...value, customIdDocName: e.target.value })}
              placeholder='Custom Document Name * (e.g. "OCI Card")'
              className="w-full px-2.5 py-1 border border-[#0F766E] rounded text-xs bg-[#F0FDFA]"
            />
          )}
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1.5">ID Document Number</label>
          <input
            type="text"
            disabled={value.idDocTypePreset === 'NONE'}
            value={value.idDocumentNumber}
            onChange={(e) => onChange({ ...value, idDocumentNumber: e.target.value })}
            placeholder={docPlaceholder}
            className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded disabled:bg-[#F8FAFC]"
          />
        </div>
      </div>

      <div>
        <label className="block font-medium text-[#334155] mb-1">
          Chronic Care / Allergy Notes
        </label>
        <textarea
          rows={2}
          value={value.chronicNotes}
          onChange={(e) => onChange({ ...value, chronicNotes: e.target.value })}
          placeholder="Diabetes / Hypertension / Allergies..."
          className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
        />
      </div>
    </>
  );
};
