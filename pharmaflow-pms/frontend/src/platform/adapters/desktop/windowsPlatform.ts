import { PlatformRuntime } from '../../contracts';
import { createDesktopPlatformRuntime } from './desktopFactory';

/**
 * Windows Desktop Runtime (Tauri v2 WebView2 + Win32 Spooler/RAW ESC-POS + AppData store).
 */
export function createWindowsPlatformRuntime(): PlatformRuntime {
  return createDesktopPlatformRuntime({
    target: 'windows',
    storageNamespace: 'pharmaflow.windows.',
    printCommand: 'windows_print_receipt',
    saveFileCommand: 'windows_save_export_file',
    defaultServerUrl: 'http://localhost:8080',
  });
}
