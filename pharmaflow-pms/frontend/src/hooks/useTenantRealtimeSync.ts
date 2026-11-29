import { useEffect, useRef } from 'react';
import {
  RealtimeSyncEvent,
  RealtimeTopic,
  startRealtimeStream,
  subscribeRealtime,
} from '../services/realtimeSync';

interface UseTenantRealtimeSyncOptions {
  enabled: boolean;
  onConnectionChange?: (connected: boolean) => void;
  onUnauthorized?: () => void;
}

/**
 * Establishes and auto-recovers the tenant-scoped Server-Sent Events (SSE) stream
 * for live cross-counter stock, invoice, Khata, terminal, shift, and backup sync.
 */
export function useTenantRealtimeSync({
  enabled,
  onConnectionChange,
  onUnauthorized,
}: UseTenantRealtimeSyncOptions): void {
  const onConnectionRef = useRef(onConnectionChange);
  const onUnauthorizedRef = useRef(onUnauthorized);

  onConnectionRef.current = onConnectionChange;
  onUnauthorizedRef.current = onUnauthorized;

  useEffect(() => {
    if (!enabled) {
      onConnectionRef.current?.(false);
      return;
    }

    return startRealtimeStream(
      (connected) => onConnectionRef.current?.(connected),
      () => onUnauthorizedRef.current?.()
    );
  }, [enabled]);
}

export function useRealtimeTopicSubscription(
  topics: RealtimeTopic[],
  handler: (reason: string, event?: RealtimeSyncEvent) => void
): void {
  const handlerRef = useRef(handler);
  handlerRef.current = handler;

  const topicsKey = topics.join('|');
  useEffect(() => {
    return subscribeRealtime(topics, (reason, event) => handlerRef.current(reason, event));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [topicsKey]);
}
