import { apiClient } from '../platform/apiClient';

export type RealtimeTopic =
  | 'POS'
  | 'INVENTORY'
  | 'PURCHASES'
  | 'SALES'
  | 'CUSTOMERS'
  | 'SETTINGS'
  | 'BACKUPS'
  | 'SHIFTS'
  | 'TERMINALS'
  | 'PLATFORM'
  | 'RECONNECTED';

export type RealtimeEventType =
  | 'STOCK_UPDATED'
  | 'INVOICE_FINALIZED'
  | 'SALES_RETURN_CREATED'
  | 'PURCHASE_RECEIVED'
  | 'KHATA_UPDATED'
  | 'TERMINAL_UPDATED'
  | 'SHIFT_UPDATED'
  | 'BACKUP_COMPLETED'
  | 'TENANT_DATA_UPDATED'
  | 'CONNECTED';

export interface RealtimeSyncEvent {
  tenantId?: string;
  eventType?: RealtimeEventType;
  topics: RealtimeTopic[];
  reason: string;
  data?: Record<string, unknown>;
  timestamp?: string;
}

interface SyncPayload {
  tenantId?: string;
  eventType?: RealtimeEventType;
  topics?: string[];
  reason?: string;
  data?: Record<string, unknown>;
  timestamp?: string;
}

type SubscriberEntry = {
  topics: Set<RealtimeTopic>;
  handler: (reason: string, event?: RealtimeSyncEvent) => void;
  timer: number | null;
};

const subscribers = new Set<SubscriberEntry>();

export function emitRealtimeTopics(
  topics: RealtimeTopic[],
  reason = 'SYNC',
  event?: RealtimeSyncEvent
): void {
  if (topics.length === 0) return;
  for (const sub of subscribers) {
    const matched = topics.some((t) => sub.topics.has(t));
    if (!matched) continue;
    if (sub.timer !== null) {
      window.clearTimeout(sub.timer);
    }
    sub.timer = window.setTimeout(() => {
      sub.timer = null;
      sub.handler(reason, event);
    }, 150);
  }
}

export function subscribeRealtime(
  topics: RealtimeTopic[],
  handler: (reason: string, event?: RealtimeSyncEvent) => void
): () => void {
  const entry: SubscriberEntry = {
    topics: new Set(topics),
    handler,
    timer: null,
  };
  subscribers.add(entry);
  return () => {
    if (entry.timer !== null) {
      window.clearTimeout(entry.timer);
    }
    subscribers.delete(entry);
  };
}

function topicsForEventType(eventType?: string): RealtimeTopic[] {
  switch (eventType) {
    case 'STOCK_UPDATED':
      return ['INVENTORY', 'POS', 'PURCHASES'];
    case 'INVOICE_FINALIZED':
      return ['POS', 'SALES', 'INVENTORY', 'SHIFTS', 'CUSTOMERS'];
    case 'SALES_RETURN_CREATED':
      return ['SALES', 'INVENTORY', 'POS', 'CUSTOMERS', 'SHIFTS'];
    case 'PURCHASE_RECEIVED':
      return ['PURCHASES', 'INVENTORY', 'POS'];
    case 'KHATA_UPDATED':
      return ['CUSTOMERS', 'POS', 'SHIFTS'];
    case 'TERMINAL_UPDATED':
      return ['TERMINALS', 'SETTINGS'];
    case 'SHIFT_UPDATED':
      return ['SHIFTS', 'POS', 'SALES'];
    case 'BACKUP_COMPLETED':
      return ['BACKUPS', 'SETTINGS'];
    default:
      return ['POS', 'INVENTORY', 'SALES', 'CUSTOMERS', 'SETTINGS'];
  }
}

export function startRealtimeStream(
  onConnectionChange?: (connected: boolean) => void,
  onUnauthorized?: () => void
): () => void {
  let stopped = false;
  let hasConnectedOnce = false;
  let wasDisconnected = false;
  let reconnectAttempt = 0;
  let activeController: AbortController | null = null;
  let retryTimer: number | null = null;

  const nextBackoffMs = () => {
    const base = Math.min(15000, 1000 * Math.pow(2, reconnectAttempt));
    reconnectAttempt = Math.min(reconnectAttempt + 1, 5);
    return base;
  };

  const scheduleReconnect = () => {
    if (stopped) return;
    if (retryTimer !== null) {
      window.clearTimeout(retryTimer);
    }
    retryTimer = window.setTimeout(() => {
      void connect();
    }, nextBackoffMs());
  };

  const handleEventFrame = (rawEvent: string) => {
    let eventName = 'message';
    const dataLines: string[] = [];
    for (const rawLine of rawEvent.split('\n')) {
      const line = rawLine.replace(/\r$/, '');
      if (line.startsWith(':')) continue;
      if (line.startsWith('event:')) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith('data:')) {
        dataLines.push(line.slice(5).trim());
      }
    }
    if (dataLines.length === 0 || eventName === 'ping' || eventName === 'connected') return;
    const rawData = dataLines.join('\n');
    try {
      const parsed = JSON.parse(rawData) as SyncPayload;
      const inferredType =
        parsed.eventType ?? (eventName !== 'sync' && eventName !== 'message' ? (eventName as RealtimeEventType) : undefined);
      const topics =
        Array.isArray(parsed.topics) && parsed.topics.length > 0
          ? (parsed.topics as RealtimeTopic[])
          : topicsForEventType(inferredType);
      if (topics.length > 0) {
        const reason = parsed.reason ?? inferredType ?? 'SSE_SYNC';
        emitRealtimeTopics(topics, reason, {
          tenantId: parsed.tenantId,
          eventType: inferredType,
          topics,
          reason,
          data: parsed.data,
          timestamp: parsed.timestamp,
        });
      }
    } catch {
      // Ignore malformed / keepalive frames
    }
  };

  const connect = async () => {
    if (stopped) return;
    activeController = new AbortController();
    try {
      const response = await apiClient.openAuthenticatedStream(
        '/api/v1/realtime/stream',
        activeController.signal
      );
      if (response.status === 401 || response.status === 403) {
        onConnectionChange?.(false);
        onUnauthorized?.();
        return;
      }
      if (!response.ok || !response.body) {
        throw new Error(`SSE status ${response.status}`);
      }

      reconnectAttempt = 0;
      onConnectionChange?.(true);
      if (hasConnectedOnce && wasDisconnected) {
        wasDisconnected = false;
        emitRealtimeTopics(
          [
            'RECONNECTED',
            'POS',
            'INVENTORY',
            'PURCHASES',
            'SALES',
            'CUSTOMERS',
            'SETTINGS',
            'BACKUPS',
            'SHIFTS',
            'TERMINALS',
            'PLATFORM',
          ],
          'SSE_RECONNECTED'
        );
      }
      hasConnectedOnce = true;

      const reader = response.body.getReader();
      const decoder = new TextDecoder('utf-8');
      let buffer = '';

      while (!stopped) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        buffer = buffer.replace(/\r\n/g, '\n');
        let sepIdx = buffer.indexOf('\n\n');
        while (sepIdx !== -1) {
          const frame = buffer.slice(0, sepIdx);
          buffer = buffer.slice(sepIdx + 2);
          if (frame.trim()) {
            handleEventFrame(frame);
          }
          sepIdx = buffer.indexOf('\n\n');
        }
      }

      if (!stopped) {
        wasDisconnected = true;
        onConnectionChange?.(false);
        scheduleReconnect();
      }
    } catch {
      if (stopped) return;
      wasDisconnected = true;
      onConnectionChange?.(false);
      scheduleReconnect();
    }
  };

  void connect();

  return () => {
    stopped = true;
    if (retryTimer !== null) {
      window.clearTimeout(retryTimer);
    }
    activeController?.abort();
  };
}
