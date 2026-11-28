import { PrintOptions, PrinterAdapter } from '../../contracts';

const PAGE_CSS_BY_PAPER: Record<string, string> = {
  '80MM': '@page { size: 80mm auto; margin: 0mm; }',
  '58MM': '@page { size: 58mm auto; margin: 0mm; }',
  A4: '@page { size: A4 portrait; margin: 8mm; }',
};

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

    const styleEl = document.createElement('style');
    styleEl.id = 'pharmaflow-dynamic-page-css';
    styleEl.media = 'print';
    styleEl.textContent = PAGE_CSS_BY_PAPER[options.paperSize] ?? PAGE_CSS_BY_PAPER.A4;
    document.head.appendChild(styleEl);

    try {
      window.print();
    } finally {
      styleEl.remove();
      document.title = previousTitle;
      document.documentElement.removeAttribute('data-print-paper');
    }
  }
}
