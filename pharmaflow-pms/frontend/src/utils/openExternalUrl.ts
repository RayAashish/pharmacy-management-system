import { isTauriRuntime, openNativeExternalUrl } from '../platform/tauriBridge';

export type AppToastKind = 'info' | 'success' | 'warning' | 'error';

export interface AppToastMessage {
  id: string;
  text: string;
  kind: AppToastKind;
}

const TOAST_EVENT_NAME = 'pharmaflow:toast';

export function emitAppToast(text: string, kind: AppToastKind = 'info'): void {
  if (typeof window === 'undefined') return;
  const detail: AppToastMessage = {
    id: `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    text,
    kind,
  };
  window.dispatchEvent(new CustomEvent<AppToastMessage>(TOAST_EVENT_NAME, { detail }));
}

export function subscribeAppToast(handler: (toast: AppToastMessage) => void): () => void {
  if (typeof window === 'undefined') return () => undefined;
  const listener = (event: Event) => {
    const custom = event as CustomEvent<AppToastMessage>;
    if (custom.detail?.text) {
      handler(custom.detail);
    }
  };
  window.addEventListener(TOAST_EVENT_NAME, listener);
  return () => window.removeEventListener(TOAST_EVENT_NAME, listener);
}

/**
 * Opens an external URL cleanly across both Tauri v2 Desktop (WKWebView)
 * and standard web browsers.
 */
export async function openExternalUrl(url: string, toastMessage = 'Opening WhatsApp...'): Promise<void> {
  const trimmed = (url ?? '').trim();
  if (!trimmed) return;

  if (isTauriRuntime()) {
    emitAppToast(toastMessage, 'info');
    try {
      const opened = await openNativeExternalUrl(trimmed);
      if (opened) {
        return;
      }
    } catch {
      // Fallback below if native command isn't supported in an older host shell
    }
  }

  window.open(trimmed, '_blank', 'noopener,noreferrer');
}
