export type OfflineOperationType =
  | 'CREATE_CUSTOMER'
  | 'UPDATE_CUSTOMER'
  | 'RECORD_REPAYMENT'
  | 'HOLD_BILL'
  | 'FINALIZE_SALE';

export interface OfflineOutboxRecord {
  seq?: number;
  clientMutationId: string;
  operationType: OfflineOperationType;
  targetId?: number | null;
  tempCustomerId?: number | null;
  targetBaseUrl: string;
  createdAt: string;
  summary: string;
  payload: unknown;
}

const DB_NAME = 'pharmaflow_offline_outbox';
const STORE_NAME = 'mutations';
const FALLBACK_STORAGE_KEY = 'pharmaflow_offline_outbox_fallback_v1';

type CountListener = (count: number) => void;
const countListeners = new Set<CountListener>();

function openOutboxDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB unavailable'));
      return;
    }
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, {
          keyPath: 'seq',
          autoIncrement: true,
        });
        store.createIndex('clientMutationId', 'clientMutationId', { unique: true });
        store.createIndex('targetBaseUrl', 'targetBaseUrl', { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error ?? new Error('Failed opening IndexedDB outbox'));
  });
}

function readFallbackList(): OfflineOutboxRecord[] {
  try {
    const raw = localStorage.getItem(FALLBACK_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as OfflineOutboxRecord[]) : [];
  } catch {
    return [];
  }
}

function writeFallbackList(list: OfflineOutboxRecord[]): void {
  try {
    localStorage.setItem(FALLBACK_STORAGE_KEY, JSON.stringify(list));
  } catch {
    // Ignore storage quota errors
  }
}

async function notifyCountChanged(): Promise<void> {
  const count = await countOutboxMutations().catch(() => 0);
  countListeners.forEach((cb) => cb(count));
}

export function subscribeOutboxCount(listener: CountListener): () => void {
  countListeners.add(listener);
  void countOutboxMutations()
    .then((c) => listener(c))
    .catch(() => listener(0));
  return () => {
    countListeners.delete(listener);
  };
}

export async function enqueueOutboxMutation(record: OfflineOutboxRecord): Promise<OfflineOutboxRecord> {
  try {
    const db = await openOutboxDb();
    const stored = await new Promise<OfflineOutboxRecord>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      const addReq = store.add(record);
      addReq.onsuccess = () => {
        resolve({ ...record, seq: Number(addReq.result) });
      };
      addReq.onerror = () => reject(addReq.error ?? new Error('Outbox write failed'));
      tx.oncomplete = () => db.close();
      tx.onerror = () => {
        db.close();
        reject(tx.error ?? new Error('Outbox tx failed'));
      };
    });
    await notifyCountChanged();
    return stored;
  } catch {
    const list = readFallbackList();
    const nextSeq = list.length > 0 ? Math.max(...list.map((r) => r.seq ?? 0)) + 1 : 1;
    const saved = { ...record, seq: nextSeq };
    list.push(saved);
    writeFallbackList(list);
    await notifyCountChanged();
    return saved;
  }
}

export async function listOutboxMutations(targetBaseUrl?: string): Promise<OfflineOutboxRecord[]> {
  try {
    const db = await openOutboxDb();
    const rows = await new Promise<OfflineOutboxRecord[]>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const store = tx.objectStore(STORE_NAME);
      const req = store.getAll();
      req.onsuccess = () => resolve((req.result as OfflineOutboxRecord[]) ?? []);
      req.onerror = () => reject(req.error ?? new Error('Outbox read failed'));
      tx.oncomplete = () => db.close();
    });
    const sorted = rows.sort((a, b) => (a.seq ?? 0) - (b.seq ?? 0));
    if (!targetBaseUrl) return sorted;
    return sorted.filter((r) => !r.targetBaseUrl || r.targetBaseUrl === targetBaseUrl);
  } catch {
    const list = readFallbackList().sort((a, b) => (a.seq ?? 0) - (b.seq ?? 0));
    if (!targetBaseUrl) return list;
    return list.filter((r) => !r.targetBaseUrl || r.targetBaseUrl === targetBaseUrl);
  }
}

export async function countOutboxMutations(targetBaseUrl?: string): Promise<number> {
  const list = await listOutboxMutations(targetBaseUrl);
  return list.length;
}

export async function removeOutboxMutations(seqs: number[]): Promise<void> {
  if (seqs.length === 0) return;
  const seqSet = new Set(seqs);
  try {
    const db = await openOutboxDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      for (const s of seqSet) {
        store.delete(s);
      }
      tx.oncomplete = () => {
        db.close();
        resolve();
      };
      tx.onerror = () => {
        db.close();
        reject(tx.error ?? new Error('Outbox delete failed'));
      };
    });
  } catch {
    const remaining = readFallbackList().filter((r) => r.seq == null || !seqSet.has(r.seq));
    writeFallbackList(remaining);
  }
  await notifyCountChanged();
}
