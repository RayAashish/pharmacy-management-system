import React, { useCallback, useEffect, useState } from 'react';
import { ArrowRight, Code2, History, Loader2, RefreshCw, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { AuditEntityType, EntityRevisionDto } from '../types';

interface EntityHistoryDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  entityType: AuditEntityType | string;
  entityId: string | number;
  title: string;
  subtitle?: string;
}

export const EntityHistoryDrawer: React.FC<EntityHistoryDrawerProps> = ({
  isOpen,
  onClose,
  entityType,
  entityId,
  title,
  subtitle,
}) => {
  const [revisions, setRevisions] = useState<EntityRevisionDto[]>([]);
  const [page, setPage] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [totalElements, setTotalElements] = useState(0);
  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [expandedJsonIds, setExpandedJsonIds] = useState<Record<string, boolean>>({});

  const loadRevisions = useCallback(
    async (targetPage: number, append: boolean) => {
      if (!isOpen) return;
      if (append) {
        setLoadingMore(true);
      } else {
        setLoading(true);
      }
      setError(null);
      try {
        const res = await pharmaApi.getEntityRevisions(entityType, entityId, targetPage, 25);
        setRevisions((prev) => (append ? [...prev, ...res.content] : res.content));
        setPage(res.page);
        setHasNext(res.hasNext);
        setTotalElements(res.totalElements);
      } catch (err) {
        setError(err instanceof ApiError ? err.message : 'Failed to load audit revision history.');
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [isOpen, entityType, entityId]
  );

  useEffect(() => {
    if (isOpen) {
      setExpandedJsonIds({});
      void loadRevisions(0, false);
    }
  }, [isOpen, loadRevisions]);

  useEffect(() => {
    if (!isOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/45 flex justify-end">
      <div className="bg-white w-full max-w-xl h-full flex flex-col border-l border-[#CBD5E1] shadow-2xl">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <History className="w-4 h-4 text-[#0F766E] shrink-0" />
              <h3 className="text-sm font-semibold text-[#0F172A] truncate">{title}</h3>
              <span className="px-1.5 py-0.5 rounded bg-[#F1F5F9] border border-[#E2E8F0] text-[10px] font-mono-num text-[#475569]">
                {totalElements} rev
              </span>
            </div>
            {subtitle && <p className="text-[11px] text-[#64748B] mt-0.5 truncate">{subtitle}</p>}
          </div>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => void loadRevisions(0, false)}
              disabled={loading}
              className="p-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[#475569] cursor-pointer"
              title="Refresh history"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            </button>
            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[#475569] cursor-pointer"
              title="Close (Esc)"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-4 space-y-3 text-xs">
          {loading ? (
            <div className="py-12 text-center text-[#64748B] flex flex-col items-center gap-2">
              <Loader2 className="w-5 h-5 animate-spin text-[#0F766E]" />
              <span>Loading field-level edit audit trail...</span>
            </div>
          ) : error ? (
            <div className="p-3 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C]">
              {error}
            </div>
          ) : revisions.length === 0 ? (
            <div className="py-12 text-center text-[#64748B] border border-dashed border-[#CBD5E1] rounded-lg">
              No edit revisions recorded yet for this record.
            </div>
          ) : (
            <>
              {revisions.map((rev) => {
                const showRaw = Boolean(expandedJsonIds[rev.id]);
                const actionColor =
                  rev.actionType.includes('DELETE') || rev.actionType.includes('QUARANTINE')
                    ? 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                    : rev.actionType.includes('CREATE') || rev.actionType.includes('RESTORE')
                      ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                      : 'bg-[#F0FDFA] text-[#0F766E] border-[#99F6E4]';

                return (
                  <div
                    key={rev.id}
                    className="rounded-lg border border-[#E2E8F0] bg-white p-3 space-y-2"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <span
                          className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold uppercase ${actionColor}`}
                        >
                          {rev.actionType.replace(/_/g, ' ')}
                        </span>
                        <span className="font-semibold text-[#0F172A]">@{rev.changedByUsername}</span>
                        {rev.terminalName && (
                          <span className="text-[10px] text-[#64748B] font-mono-num">
                            · {rev.terminalName}
                          </span>
                        )}
                      </div>
                      <span className="text-[10px] font-mono-num text-[#64748B]">
                        {new Date(rev.changedAt).toLocaleString()}
                      </span>
                    </div>

                    {rev.changeReason && (
                      <div className="px-2 py-1 rounded bg-[#FFFBEB] border border-[#FDE68A] text-[11px] text-[#92400E]">
                        Reason: {rev.changeReason}
                      </div>
                    )}

                    {rev.fieldDiffs && rev.fieldDiffs.length > 0 ? (
                      <div className="border border-[#E2E8F0] rounded overflow-hidden">
                        <table className="w-full text-[11px]">
                          <thead className="bg-[#F8FAFC] text-[#64748B] border-b border-[#E2E8F0]">
                            <tr>
                              <th className="text-left px-2 py-1 font-medium">Field</th>
                              <th className="text-left px-2 py-1 font-medium">Old → New</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-[#F1F5F9]">
                            {rev.fieldDiffs.map((diff, idx) => (
                              <tr key={`${rev.id}-${diff.field}-${idx}`}>
                                <td className="px-2 py-1 font-medium text-[#334155] whitespace-nowrap align-top">
                                  {diff.label || diff.field}
                                </td>
                                <td className="px-2 py-1 font-mono-num">
                                  <div className="flex flex-wrap items-center gap-1.5">
                                    <span className="px-1 py-0.5 rounded bg-[#FEF2F2] text-[#B91C1C] line-through">
                                      {diff.oldValue || '—'}
                                    </span>
                                    <ArrowRight className="w-3 h-3 text-[#64748B] shrink-0" />
                                    <span className="px-1 py-0.5 rounded bg-[#ECFDF5] text-[#047857] font-semibold">
                                      {diff.newValue || '—'}
                                    </span>
                                  </div>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    ) : (
                      <div className="text-[11px] text-[#64748B] italic">
                        Snapshot checkpoint captured ({rev.entityLabel}).
                      </div>
                    )}

                    {(rev.previousSnapshot || rev.newSnapshot) && (
                      <div>
                        <button
                          type="button"
                          onClick={() =>
                            setExpandedJsonIds((prev) => ({ ...prev, [rev.id]: !showRaw }))
                          }
                          className="inline-flex items-center gap-1 text-[10px] text-[#64748B] hover:text-[#0F766E] cursor-pointer"
                        >
                          <Code2 className="w-3 h-3" />
                          <span>{showRaw ? 'Hide Raw Snapshot JSON' : 'Inspect Raw Snapshot JSON'}</span>
                        </button>
                        {showRaw && (
                          <pre className="mt-1.5 p-2 rounded bg-[#0F172A] text-slate-200 text-[10px] font-mono-num overflow-x-auto max-h-48">
                            {JSON.stringify(
                              {
                                previous: rev.previousSnapshot,
                                current: rev.newSnapshot,
                              },
                              null,
                              2
                            )}
                          </pre>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}

              {hasNext && (
                <button
                  type="button"
                  disabled={loadingMore}
                  onClick={() => void loadRevisions(page + 1, true)}
                  className="w-full py-2 rounded border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] font-medium text-[#334155] cursor-pointer"
                >
                  {loadingMore ? 'Loading older revisions...' : 'Load Older Revisions'}
                </button>
              )}
            </>
          )}
        </div>
      </div>
    </div>
  );
};
