import { PlatformRuntime } from '../../contracts';
import { WebFileExportAdapter } from './webFileExport';
import { WebNetworkResolver } from './webNetworkResolver';
import { WebPrinterAdapter } from './webPrinter';
import { WebStorageAdapter } from './webStorage';

export function createWebPlatformRuntime(): PlatformRuntime {
  const storageNamespace = 'pharmaflow.web.';
  const storage = new WebStorageAdapter(storageNamespace);
  return {
    descriptor: {
      target: 'web',
      formFactor: 'web',
      isNativeRuntime: false,
      supportsDirectThermal: false,
      storageNamespace,
    },
    storage,
    printer: new WebPrinterAdapter(),
    fileExport: new WebFileExportAdapter(),
    networkResolver: new WebNetworkResolver(storage),
  };
}
