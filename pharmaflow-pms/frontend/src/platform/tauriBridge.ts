export interface TauriInvokeBridge {
  invoke<T = unknown>(command: string, args?: Record<string, unknown>): Promise<T>;
}

declare global {
  interface Window {
    __TAURI_INTERNALS__?: TauriInvokeBridge;
    __TAURI__?: {
      core?: TauriInvokeBridge;
    };
  }
}

export function getTauriBridge(): TauriInvokeBridge | null {
  if (typeof window === 'undefined') return null;
  return window.__TAURI__?.core ?? window.__TAURI_INTERNALS__ ?? null;
}

export function isTauriRuntime(): boolean {
  return getTauriBridge() !== null;
}

export async function invokeNativeCommand<T = unknown>(
  command: string,
  args?: Record<string, unknown>
): Promise<T | null> {
  const bridge = getTauriBridge();
  if (!bridge) return null;
  return bridge.invoke<T>(command, args);
}
