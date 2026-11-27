import { PlatformRuntime } from '../../contracts';
import { createMobilePlatformRuntime } from './mobileFactory';

/**
 * Android Handheld / Tablet Runtime (Tauri v2 Android / WebView + Bluetooth SPP ESC-POS + PrintManager).
 */
export function createAndroidPlatformRuntime(): PlatformRuntime {
  return createMobilePlatformRuntime({
    target: 'android',
    storageNamespace: 'pharmaflow.android.',
    printCommand: 'android_print_receipt',
    shareFileCommand: 'android_share_export_file',
    defaultLanUrl: 'http://10.0.2.2:8080',
  });
}
