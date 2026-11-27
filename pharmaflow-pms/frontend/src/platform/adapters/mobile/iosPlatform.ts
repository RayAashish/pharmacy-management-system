import { PlatformRuntime } from '../../contracts';
import { createMobilePlatformRuntime } from './mobileFactory';

/**
 * iOS / iPadOS Runtime (Tauri v2 iOS + BLE ESC-POS / AirPrint + iOS Share Sheet).
 */
export function createIosPlatformRuntime(): PlatformRuntime {
  return createMobilePlatformRuntime({
    target: 'ios',
    storageNamespace: 'pharmaflow.ios.',
    printCommand: 'ios_print_receipt',
    shareFileCommand: 'ios_share_export_file',
    defaultLanUrl: 'http://localhost:8080',
  });
}
