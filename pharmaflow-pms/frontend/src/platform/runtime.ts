import { PlatformRuntime, PlatformTarget } from './contracts';
import { HttpApiClient } from './httpClient';
import { isTauriRuntime } from './tauriBridge';
import { createWebPlatformRuntime } from './adapters/web/webPlatform';
import { createMacosPlatformRuntime } from './adapters/desktop/macosPlatform';
import { createWindowsPlatformRuntime } from './adapters/desktop/windowsPlatform';
import { createLinuxPlatformRuntime } from './adapters/desktop/linuxPlatform';
import { createAndroidPlatformRuntime } from './adapters/mobile/androidPlatform';
import { createIosPlatformRuntime } from './adapters/mobile/iosPlatform';

export function detectPlatformTarget(): PlatformTarget {
  if (typeof navigator === 'undefined') {
    return 'web';
  }
  const ua = navigator.userAgent.toLowerCase();
  const isAndroid = ua.includes('android');
  const isIos = /iphone|ipad|ipod/.test(ua);

  if (isAndroid) return 'android';
  if (isIos) return 'ios';

  if (isTauriRuntime()) {
    if (ua.includes('mac') || ua.includes('darwin')) return 'macos';
    if (ua.includes('win')) return 'windows';
    if (ua.includes('linux') || ua.includes('x11')) return 'linux';
  }

  return 'web';
}

export function buildPlatformRuntime(target: PlatformTarget = detectPlatformTarget()): PlatformRuntime {
  switch (target) {
    case 'macos':
      return createMacosPlatformRuntime();
    case 'windows':
      return createWindowsPlatformRuntime();
    case 'linux':
      return createLinuxPlatformRuntime();
    case 'android':
      return createAndroidPlatformRuntime();
    case 'ios':
      return createIosPlatformRuntime();
    case 'web':
    default:
      return createWebPlatformRuntime();
  }
}

export const platformRuntime: PlatformRuntime = buildPlatformRuntime();
export const platformDescriptor = platformRuntime.descriptor;
export const storageAdapter = platformRuntime.storage;
export const printerAdapter = platformRuntime.printer;
export const fileExportAdapter = platformRuntime.fileExport;
export const apiClient = new HttpApiClient(
  platformRuntime.networkResolver,
  platformRuntime.storage,
  platformRuntime.fileExport
);
