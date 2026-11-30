import { listen } from '@tauri-apps/api/event';

export interface TauriInvokeBridge {
  invoke<T = unknown>(command: string, args?: Record<string, unknown>): Promise<T>;
}

export type DesktopConnectionMode = 'STANDALONE' | 'CLIENT';

export interface DesktopRuntimeStatus {
  mode: DesktopConnectionMode;
  serverUrl: string;
  localLanUrl: string | null;
  backendPort: number | null;
  postgresPort: number | null;
  state: 'STARTING' | 'READY' | 'ERROR' | string;
  message: string;
  javaBinary: string | null;
  postgresBinary: string | null;
  defaultPrinter: string | null;
  appDataDir: string;
  pgDataDir: string;
  logFile: string;
}

export interface SystemPrinterInfo {
  name: string;
  isDefault: boolean;
  status: string;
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

export async function listenNativeEvent<T = unknown>(
  eventName: string,
  handler: (payload: T) => void
): Promise<() => void> {
  if (!isTauriRuntime()) {
    return () => undefined;
  }
  try {
    const unlisten = await listen<T>(eventName, (event) => handler(event.payload));
    return unlisten;
  } catch {
    return () => undefined;
  }
}

export async function fetchDesktopRuntimeStatus(): Promise<DesktopRuntimeStatus | null> {
  return invokeNativeCommand<DesktopRuntimeStatus>('get_desktop_runtime_status');
}

export async function switchDesktopConnectionMode(
  mode: DesktopConnectionMode,
  clientServerUrl?: string
): Promise<DesktopRuntimeStatus | null> {
  return invokeNativeCommand<DesktopRuntimeStatus>('set_connection_mode', {
    mode,
    clientServerUrl: clientServerUrl ?? null,
  });
}

export async function probeServerHealth(serverUrl: string): Promise<string> {
  const res = await invokeNativeCommand<string>('test_server_health', { serverUrl });
  if (res == null) {
    throw new Error('Not running inside native desktop runtime');
  }
  return res;
}

export async function fetchSystemPrinters(): Promise<SystemPrinterInfo[]> {
  return (await invokeNativeCommand<SystemPrinterInfo[]>('list_system_printers')) ?? [];
}

export async function saveDefaultDesktopPrinter(
  printerName: string | null
): Promise<DesktopRuntimeStatus | null> {
  return invokeNativeCommand<DesktopRuntimeStatus>('set_default_printer', {
    printerName,
  });
}

export async function printRawEscPos(
  printerName: string | null,
  content: string,
  paperSize: string = '80MM'
): Promise<boolean> {
  const ok = await invokeNativeCommand<boolean>('print_raw_escpos', {
    printerName,
    content,
    paperSize,
  });
  return ok === true;
}

export async function openNativeExternalUrl(url: string): Promise<boolean> {
  const bridge = getTauriBridge();
  if (!bridge) return false;
  await bridge.invoke<void>('open_external_url', { url });
  return true;
}
