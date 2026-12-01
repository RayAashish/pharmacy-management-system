import React, { useEffect, useState } from 'react';
import { AlertTriangle, X } from 'lucide-react';
import { ControlledPatientDetails } from '../types';

interface ControlledDrugModalProps {
  initialDetails: ControlledPatientDetails | null;
  controlledMedicineNames: string[];
  onSave: (details: ControlledPatientDetails) => void;
  onCancel: () => void;
}

export const ControlledDrugModal: React.FC<ControlledDrugModalProps> = ({
  initialDetails,
  controlledMedicineNames,
  onSave,
  onCancel,
}) => {
  const [patientName, setPatientName] = useState(initialDetails?.patientName ?? '');
  const [patientAge, setPatientAge] = useState(
    initialDetails?.patientAge ? String(initialDetails.patientAge) : ''
  );
  const [patientGender, setPatientGender] = useState(initialDetails?.patientGender ?? 'Male');
  const [patientPhone, setPatientPhone] = useState(initialDetails?.patientPhone ?? '');
  const [patientAddress, setPatientAddress] = useState(initialDetails?.patientAddress ?? '');
  const [prescriberName, setPrescriberName] = useState(initialDetails?.prescriberName ?? '');
  const [prescriberRegNo, setPrescriberRegNo] = useState(initialDetails?.prescriberRegNo ?? '');
  const [error, setError] = useState<string | null>(null);

  const trySave = () => {
    const ageNum = Number.parseInt(patientAge, 10);
    if (
      !patientName.trim() ||
      Number.isNaN(ageNum) ||
      ageNum < 1 ||
      ageNum > 150 ||
      !patientGender.trim() ||
      !patientPhone.trim() ||
      !patientAddress.trim() ||
      !prescriberName.trim() ||
      !prescriberRegNo.trim()
    ) {
      setError('All patient and prescriber registration fields are legally required.');
      return;
    }
    onSave({
      patientName: patientName.trim(),
      patientAge: ageNum,
      patientGender: patientGender.trim(),
      patientPhone: patientPhone.trim(),
      patientAddress: patientAddress.trim(),
      prescriberName: prescriberName.trim(),
      prescriberRegNo: prescriberRegNo.trim(),
    });
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onCancel();
      } else if ((e.metaKey || e.ctrlKey) && e.key === 'Enter') {
        e.preventDefault();
        trySave();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    trySave();
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/40 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-lg overflow-hidden">
        <div className="px-5 py-3.5 border-b border-[#E2E8F0] bg-[#FEF2F2] flex items-center justify-between">
          <div className="flex items-center gap-2 text-[#B91C1C]">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <div>
              <h2 className="text-sm font-semibold">Controlled Substance Compliance Register</h2>
              <p className="text-[11px] text-[#991B1B]">
                Required for: {controlledMedicineNames.join(', ')}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onCancel}
            className="text-[#64748B] hover:text-[#0F172A] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-5 space-y-3.5">
          {error && (
            <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-xs text-[#B91C1C]">
              {error}
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="sm:col-span-2">
              <label className="block text-xs font-medium text-[#334155] mb-1">Patient Full Name *</label>
              <input
                type="text"
                autoFocus
                required
                value={patientName}
                onChange={(e) => setPatientName(e.target.value)}
                className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                placeholder="Full legal name"
              />
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Age *</label>
                <input
                  type="number"
                  min={1}
                  max={150}
                  required
                  value={patientAge}
                  onChange={(e) => setPatientAge(e.target.value)}
                  className="w-full px-2.5 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                  placeholder="Age"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">Gender *</label>
                <select
                  value={patientGender}
                  onChange={(e) => setPatientGender(e.target.value)}
                  className="w-full px-2 py-1.5 text-sm border border-[#CBD5E1] rounded bg-white focus:outline-none focus:border-[#0F766E]"
                >
                  <option value="Male">Male</option>
                  <option value="Female">Female</option>
                  <option value="Other">Other</option>
                </select>
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-[#334155] mb-1">Patient Phone *</label>
              <input
                type="text"
                required
                value={patientPhone}
                onChange={(e) => setPatientPhone(e.target.value)}
                className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                placeholder="+1-555-..."
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-[#334155] mb-1">Patient Address *</label>
              <input
                type="text"
                required
                value={patientAddress}
                onChange={(e) => setPatientAddress(e.target.value)}
                className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                placeholder="Street, City"
              />
            </div>
          </div>

          <div className="pt-2 border-t border-[#E2E8F0] grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-[#334155] mb-1">Prescriber Name *</label>
              <input
                type="text"
                required
                value={prescriberName}
                onChange={(e) => setPrescriberName(e.target.value)}
                className="w-full px-3 py-1.5 text-sm border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                placeholder="Dr. ..."
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-[#334155] mb-1">Prescriber Reg. No. *</label>
              <input
                type="text"
                required
                value={prescriberRegNo}
                onChange={(e) => setPrescriberRegNo(e.target.value)}
                className="w-full px-3 py-1.5 text-sm font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
                placeholder="MED-REG-..."
              />
            </div>
          </div>

          <div className="pt-3 flex items-center justify-end gap-2">
            <button
              type="button"
              onClick={onCancel}
              className="px-3 py-1.5 text-xs font-medium border border-[#CBD5E1] rounded text-[#475569] hover:bg-[#F8FAFC] cursor-pointer"
            >
              Close (Esc)
            </button>
            <button
              type="submit"
              className="px-4 py-1.5 text-xs font-medium bg-[#0F766E] hover:bg-[#115E59] text-white rounded cursor-pointer"
            >
              Verify &amp; Save Register Entry (Ctrl+Enter)
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
