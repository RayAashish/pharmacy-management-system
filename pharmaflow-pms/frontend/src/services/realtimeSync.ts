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

interface SyncPayload {
  topics?: string[];
  reason?: string;
}

type SubscriberEntry = {
  topics: Set<RealtimeTopic>;
  handler: (reason: string) => void;
  timer: number | null;
};

const subscribers = new Set<SubscriberEntry>();

export function emitRealtimeTopics(topics: RealtimeTopic[], reason = 'SYNC'): void {
  if (topics.length === 0) return;
  for (const sub of subscribers) {
    const matched = topics.some((t) => sub.topics.has(t));
    if (!matched) continue;
    if (sub.timer !== null) {
      window.clearTimeout(sub.timer);
    }
    sub.timer = window.setTimeout(() => {
      sub.timer = null;
      sub.handler(reason);
    }, 150);
  }
}

export function subscribeRealtime(
  topics: RealtimeTopic[],
  handler: (reason: string) => void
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

export function startRealtimeStream(
  onConnectionChange?: (connected: boolean) => void,
  onUnauthorized?: () => void
): () => void {
  let stopped = false;
  let hasConnectedOnce = false;
  let wasDisconnected = false;
  let activeController: AbortController | null = null;
  let retryTimer: number | null = null;

  const scheduleReconnect = (delayMs: number) => {
    if (stopped) return;
    if (retryTimer !== null) {
      window.clearTimeout(retryTimer);
    }
    retryTimer = window.setTimeout(() => {
      void connect();
    }, delayMs);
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
    if (dataLines.length === 0) return;
    const rawData = dataLines.join('\n');
    try {
      const parsed = JSON.parse(rawData) as SyncPayload;
      if (eventName === 'sync' && Array.isArray(parsed.topics) && parsed.topics.length > 0) {
        emitRealtimeTopics(parsed.topics as RealtimeTopic[], parsed.reason ?? 'SSE_SYNC');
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
        '/api/v1/events/stream',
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
        scheduleReconnect(1500);
      }
    } catch {
      if (stopped) return;
      wasDisconnected = true;
      onConnectionChange?.(false);
      scheduleReconnect(2000);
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
