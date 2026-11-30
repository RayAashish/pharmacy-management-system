import { ApiError } from '../platform/apiClient';
import { platformRuntime } from '../platform/runtime';
import { STORAGE_KEYS } from '../platform/contracts';
import {
  OfflineOperationType,
  OfflineOutboxRecord,
  countOutboxMutations,
  enqueueOutboxMutation,
  listOutboxMutations,
  removeOutboxMutations,
} from '../platform/offlineOutbox';
import { emitRealtimeTopics } from './realtimeSync';
import { PeerReconcileResponse, ReplayBatchResponse, WorkspaceSnapshotDto } from '../types';
import { emitAppToast } from '../utils/openExternalUrl';

export function isConnectivityError(err: unknown): boolean {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) {
    return true;
  }
  if (err instanceof ApiError) {
    return err.status === 0 || err.status === 502 || err.status === 503 || err.status === 504;
  }
  if (err instanceof TypeError) {
    return true;
  }
  if (err instanceof Error) {
    const msg = err.message.toLowerCase();
    return (
      msg.includes('failed to fetch') ||
      msg.includes('networkerror') ||
      msg.includes('network request failed') ||
      msg.includes('load failed') ||
      msg.includes('err_connection_refused')
    );
  }
  return false;
}

export function generateMutationUuid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `mut-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export async function executeWithOfflineOutbox<T>(opts: {
  operationType: OfflineOperationType;
  targetId?: number | null;
  tempCustomerId?: number | null;
  summary: string;
  payload: unknown;
  executeOnline: () => Promise<T>;
  buildOfflineResult: (clientMutationId: string, tempCustomerId?: number) => T;
}): Promise<T> {
  try {
    return await opts.executeOnline();
  } catch (err) {
    if (!isConnectivityError(err)) {
      throw err;
    }
    const clientMutationId = generateMutationUuid();
    const targetBaseUrl = platformRuntime.networkResolver.resolveBaseUrl();
    const record: OfflineOutboxRecord = {
      clientMutationId,
      operationType: opts.operationType,
      targetId: opts.targetId ?? null,
      tempCustomerId: opts.tempCustomerId ?? null,
      targetBaseUrl,
      createdAt: new Date().toISOString(),
      summary: opts.summary,
      payload: opts.payload,
    };
    await enqueueOutboxMutation(record);
    emitAppToast(
      `Host unreachable — saved "${opts.summary}" to offline outbox (will sync automatically when restored).`,
      'warning'
    );
    return opts.buildOfflineResult(clientMutationId, opts.tempCustomerId ?? undefined);
  }
}

let inflightDrain: Promise<ReplayBatchResponse | null> | null = null;

function buildAuthHeaders(includeJson = true): HeadersInit {
  const headers: Record<string, string> = {};
  if (includeJson) headers['Content-Type'] = 'application/json';
  const token = platformRuntime.storage.getItem(STORAGE_KEYS.AUTH_TOKEN);
  if (token) headers['Authorization'] = `Bearer ${token}`;
  const terminal =
    platformRuntime.storage.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ??
    platformRuntime.storage.getItem(STORAGE_KEYS.TERMINAL_CODE);
  if (terminal) headers['X-Terminal-Code'] = terminal;
  const termId = platformRuntime.storage.getSessionItem(STORAGE_KEYS.TERMINAL_ID);
  if (termId) headers['X-Terminal-Id'] = termId;
  return headers;
}

export async function drainOfflineOutbox(opts?: {
  targetBaseUrl?: string;
  includeAllTargets?: boolean;
  silent?: boolean;
}): Promise<ReplayBatchResponse | null> {
  const token = platformRuntime.storage.getItem(STORAGE_KEYS.AUTH_TOKEN);
  if (!token) return null;

  if (inflightDrain) {
    return inflightDrain;
  }

  inflightDrain = (async () => {
    try {
      const base = (opts?.targetBaseUrl ?? platformRuntime.networkResolver.resolveBaseUrl()).replace(/\/+$/, '');
      const pending = await listOutboxMutations(opts?.includeAllTargets ? undefined : base);
      if (pending.length === 0) {
        return null;
      }

      const terminalCode =
        platformRuntime.storage.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ??
        platformRuntime.storage.getItem(STORAGE_KEYS.TERMINAL_CODE) ??
        undefined;

      const resp = await fetch(`${base}/api/v1/sync/replay-batch`, {
        method: 'POST',
        headers: buildAuthHeaders(true),
        body: JSON.stringify({
          terminalCode,
          items: pending.map((m) => ({
            clientMutationId: m.clientMutationId,
            operationType: m.operationType,
            targetId: m.targetId ?? null,
            tempCustomerId: m.tempCustomerId ?? null,
            createdAt: m.createdAt,
            payload: m.payload,
          })),
        }),
      });

      if (!resp.ok) {
        return null;
      }

      const batchResult = (await resp.json()) as ReplayBatchResponse;
      const doneSeqs: number[] = [];
      const failedMessages: string[] = [];

      pending.forEach((rec, idx) => {
        const res =
          batchResult.results.find((r) => r.clientMutationId === rec.clientMutationId) ??
          batchResult.results[idx];
        if (!res) return;
        if (res.status === 'SYNCED' || res.status === 'DUPLICATE_SKIPPED') {
          if (rec.seq != null) doneSeqs.push(rec.seq);
        } else if (res.status === 'FAILED') {
          if (rec.seq != null) doneSeqs.push(rec.seq);
          failedMessages.push(`${rec.summary}: ${res.message ?? 'Validation error'}`);
        }
      });

      await removeOutboxMutations(doneSeqs);

      if (batchResult.syncedCount > 0) {
        emitAppToast(
          `Connection restored — synced ${batchResult.syncedCount} offline record${batchResult.syncedCount === 1 ? '' : 's'} automatically`,
          'success'
        );
        emitRealtimeTopics(
          ['RECONNECTED', 'CUSTOMERS', 'INVENTORY', 'SALES', 'POS', 'SHIFTS', 'SETTINGS', 'BACKUPS'],
          'OFFLINE_OUTBOX_DRAINED'
        );
      } else if (failedMessages.length > 0 && !opts?.silent) {
        emitAppToast(`Offline replay warning: ${failedMessages[0]}`, 'error');
      }
      return batchResult;
    } catch {
      return null;
    } finally {
      inflightDrain = null;
    }
  })();

  return inflightDrain;
}

async function fetchPeerJson<T>(url: string, init: RequestInit): Promise<T> {
  const response = await fetch(url, init);
  if (!response.ok) {
    const bodyText = await response.text().catch(() => '');
    let msg = `Peer sync failed (${response.status})`;
    try {
      const parsed = JSON.parse(bodyText) as { message?: string };
      if (parsed?.message) msg = parsed.message;
    } catch {
      if (bodyText) msg = bodyText;
    }
    throw new Error(msg);
  }
  return (await response.json()) as T;
}

export async function reconcileHostPeers(opts: {
  sourceBaseUrl: string;
  targetBaseUrl: string;
  sourceLabel?: string;
  bidirectional?: boolean;
}): Promise<{
  pushed: PeerReconcileResponse;
  pulled: PeerReconcileResponse | null;
  summaryText: string;
}> {
  const sourceBase = opts.sourceBaseUrl.replace(/\/+$/, '');
  const targetBase = opts.targetBaseUrl.replace(/\/+$/, '');
  if (!sourceBase || !targetBase || sourceBase === targetBase) {
    throw new Error('Select two distinct host URLs to reconcile.');
  }

  // Drain any queued outbox mutations for either peer before snapshot exchange
  await drainOfflineOutbox({ targetBaseUrl: sourceBase, silent: true });
  await drainOfflineOutbox({ targetBaseUrl: targetBase, silent: true });

  const sourceSnapshot = await fetchPeerJson<WorkspaceSnapshotDto>(
    `${sourceBase}/api/v1/sync/snapshot`,
    { method: 'GET', headers: buildAuthHeaders(false) }
  );

  const pushed = await fetchPeerJson<PeerReconcileResponse>(
    `${targetBase}/api/v1/sync/peer-reconcile`,
    {
      method: 'POST',
      headers: buildAuthHeaders(true),
      body: JSON.stringify({
        sourceLabel: opts.sourceLabel ?? sourceBase,
        snapshot: sourceSnapshot,
      }),
    }
  );

  let pulled: PeerReconcileResponse | null = null;
  if (opts.bidirectional !== false && pushed.latestSnapshot) {
    try {
      pulled = await fetchPeerJson<PeerReconcileResponse>(
        `${sourceBase}/api/v1/sync/peer-reconcile`,
        {
          method: 'POST',
          headers: buildAuthHeaders(true),
          body: JSON.stringify({
            sourceLabel: targetBase,
            snapshot: pushed.latestSnapshot,
          }),
        }
      );
    } catch {
      // Peer pull-back may fail if source was already shut down; primary target sync still succeeded
    }
  }

  const totalCustomers = pushed.customersAdded + (pulled?.customersAdded ?? 0);
  const totalMeds = pushed.medicinesAdded + (pulled?.medicinesAdded ?? 0);
  const totalInvoices = pushed.invoicesImported + (pulled?.invoicesImported ?? 0);
  const totalRepayments = pushed.repaymentsImported + (pulled?.repaymentsImported ?? 0);

  const summaryText =
    totalCustomers + totalMeds + totalInvoices + totalRepayments === 0
      ? `Synced seamlessly — both hosts are up to date (${pushed.duplicatesSkipped} duplicate records skipped safely).`
      : `Reconciled workspace cleanly: +${totalCustomers} customer(s), +${totalMeds} medicine(s), +${totalInvoices} invoice(s), +${totalRepayments} Khata entry(s).`;

  emitAppToast(summaryText, 'success');
  emitRealtimeTopics(
    ['RECONNECTED', 'CUSTOMERS', 'INVENTORY', 'SALES', 'POS', 'SHIFTS', 'SETTINGS'],
    'PEER_RECONCILED'
  );

  return { pushed, pulled, summaryText };
}

export async function hasPendingOutboxMutations(): Promise<boolean> {
  return (await countOutboxMutations()) > 0;
}

if (typeof window !== 'undefined') {
  window.addEventListener('online', () => {
    void drainOfflineOutbox({ includeAllTargets: true });
  });
}
