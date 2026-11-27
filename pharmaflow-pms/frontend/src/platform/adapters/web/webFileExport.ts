import { FileExportAdapter } from '../../contracts';

export class WebFileExportAdapter implements FileExportAdapter {
  async saveBlob(blob: Blob, filename: string): Promise<void> {
    const blobUrl = URL.createObjectURL(blob);
    try {
      const anchor = document.createElement('a');
      anchor.href = blobUrl;
      anchor.download = filename;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
    } finally {
      URL.revokeObjectURL(blobUrl);
    }
  }
}
