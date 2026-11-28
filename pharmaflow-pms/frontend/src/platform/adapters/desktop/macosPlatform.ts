import { PlatformRuntime } from '../../contracts';
import { createDesktopPlatformRuntime } from './desktopFactory';

/**
 * macOS Desktop Runtime (Tauri v2 WKWebView + CUPS/USB ESC-POS + Application Support store).
 */
export function createMacosPlatformRuntime(): PlatformRuntime {
  return createDesktopPlatformRuntime({
    target: 'macos',
    storageNamespace: 'pharmaflow.macos.',
    printCommand: 'macos_print_receipt',
    saveFileCommand: 'macos_save_export_file',
    defaultServerUrl: 'http://127.0.0.1:18080',
  });
}
