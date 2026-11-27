import { PlatformRuntime } from '../../contracts';
import { createDesktopPlatformRuntime } from './desktopFactory';

/**
 * Linux Desktop Runtime (Tauri v2 WebKitGTK + CUPS /dev/usb/lp* ESC-POS + XDG store).
 */
export function createLinuxPlatformRuntime(): PlatformRuntime {
  return createDesktopPlatformRuntime({
    target: 'linux',
    storageNamespace: 'pharmaflow.linux.',
    printCommand: 'linux_print_receipt',
    saveFileCommand: 'linux_save_export_file',
    defaultServerUrl: 'http://localhost:8080',
  });
}
