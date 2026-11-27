import { PrintOptions, PrinterAdapter } from '../../contracts';

export class WebPrinterAdapter implements PrinterAdapter {
  supportsDirectThermal(): boolean {
    return false;
  }

  async printActiveReceipt(options: PrintOptions): Promise<void> {
    const previousTitle = document.title;
    document.documentElement.setAttribute('data-print-paper', options.paperSize);
    if (options.documentTitle) {
      document.title = options.documentTitle;
    }
    try {
      window.print();
    } finally {
      document.title = previousTitle;
      document.documentElement.removeAttribute('data-print-paper');
    }
  }
}
